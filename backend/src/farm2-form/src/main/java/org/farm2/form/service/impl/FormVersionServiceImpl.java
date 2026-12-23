package org.farm2.form.service.impl;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.dao.FormVersionDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormPublishResultDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 表单版本维护：草稿整树保存 + 发布整树复制（defineid 维度）。
 * 由 farm2-hr 档案模板服务提取通用化：FIELDKEY 唯一性/f### 序号/版本号均收窄为定义内。
 *
 * @author SPL
 */
@Service
public class FormVersionServiceImpl implements FormVersionServiceInter {

    private static final String STATE_DRAFT = "0";
    private static final String STATE_PUBLISHED = "1";
    private static final String STATE_HISTORY = "9";
    private static final Pattern NEW_KEY_PATTERN = Pattern.compile("^f(\\d{3})$");
    private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER =
            new com.fasterxml.jackson.databind.ObjectMapper();

    @Autowired
    private FormVersionDao formVersionDao;
    @Autowired
    private FormGroupDao formGroupDao;
    @Autowired
    private FormFieldDao formFieldDao;
    @Autowired
    private FormDefineDao formDefineDao;
    @Autowired
    private DicEntityServiceInter dicEntityServiceImpl;
    @Autowired
    private org.farm2.base.parameter.FarmParameterInter farmParameter;

    @Override
    public FormTreeDto getDraft(String defineid) {
        FormVersion draft = getDraftRow(defineid, false);
        if (draft != null) {
            return buildTree(draft);
        }
        //无草稿：从当前发布复制为草稿
        FormVersion published = getPublishedRow(defineid);
        if (published != null) {
            draft = copyVersionRow(published, STATE_DRAFT, 0, null);
            copyChildren(published.getId(), draft.getId());
            return buildTree(draft);
        }
        //无任何版本：空树
        FormTreeDto empty = new FormTreeDto();
        empty.setGroups(new ArrayList<>());
        return empty;
    }

    @Override
    public FormTreeDto getDraftReadonly(String defineid) {
        //底本口径与 getDraft 一致（草稿优先、无草稿取当前发布），但只读不建行
        FormVersion draft = getDraftRow(defineid, false);
        if (draft != null) {
            return buildTree(draft);
        }
        FormVersion published = getPublishedRow(defineid);
        if (published != null) {
            return buildTree(published);
        }
        FormTreeDto empty = new FormTreeDto();
        empty.setGroups(new ArrayList<>());
        return empty;
    }

    @Transactional
    @Override
    public FormTreeDto saveDraft(String defineid, FormTreeDto tree) {
        FormVersion draft = getDraftRow(defineid, true);
        persistTree(draft, tree);
        return buildTree(draft);
    }

    @Transactional
    @Override
    public FormPublishResultDto publish(String defineid, FormTreeDto tree) {
        //发布专属校验：明细分组至少 1 个字段（草稿中间态允许空组，发布不放行空明细表）
        for (FormGroupNodeDto group : tree.getGroups() == null ? new ArrayList<FormGroupNodeDto>() : tree.getGroups()) {
            if (GROUP_TYPE_DETAIL.equals(group.getGtype())
                    && (group.getFields() == null || group.getFields().isEmpty())) {
                throw new RuntimeException("明细分组「" + group.getName() + "」无任何字段，请先添加字段再发布");
            }
        }
        FormVersion draft = getDraftRow(defineid, true);
        persistTree(draft, tree);
        //新版本号=该定义下最大版本+1
        int newVersion = 1;
        for (FormVersion row : formVersionDao.findByDefineid(defineid)) {
            if (row.getVersion() != null && row.getVersion() >= newVersion) {
                newVersion = row.getVersion() + 1;
            }
        }
        String publishTime = FarmTimeTool.getTimeDate14();
        FormVersion newPublished = copyVersionRow(draft, STATE_PUBLISHED, newVersion, publishTime);
        copyChildren(draft.getId(), newPublished.getId());
        //旧发布行全部置历史（遍历同定义所有发布行排除新行；
        //不能用「取第一行」方式——新行已先行插入，查到自身会跳过导致旧行遗留双发布态）
        for (FormVersion row : formVersionDao.findByDefineidAndState(defineid, STATE_PUBLISHED)) {
            if (!row.getId().equals(newPublished.getId())) {
                row.setState(STATE_HISTORY);
                FarmDbFields.initUpdateBean(row, FarmUserContextLoader.getCurrentUser());
                formVersionDao.update(row);
            }
        }
        Farm2Events.builder(F2EObjectT.FORM_VERSION, newPublished.getId(), F2EActionT.PROFILE_PUBLISH)
                .content("v" + newVersion).emit();
        return new FormPublishResultDto(newPublished.getId(), newVersion);
    }

    @Override
    public FormTreeDto getPublished(String defineid) {
        FormVersion published = getPublishedRow(defineid);
        return published == null ? null : buildTree(published);
    }

    @Override
    public FormVersion getPublishedRow(String defineid) {
        List<FormVersion> rows = formVersionDao.findByDefineidAndState(defineid, STATE_PUBLISHED);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public FormTreeDto getPublishedByKey(String definekey) {
        FormDefine define = formDefineDao.findByKey(definekey);
        if (define == null) {
            return null;
        }
        return getPublished(define.getId());
    }

    @Transactional
    @Override
    public void copyTreeToDefine(String sourceDefineid, String targetDefineid) {
        //底本口径与 getDraft 一致：草稿优先、无草稿取当前发布（只读，不在源定义下建行）
        FormVersion source = getDraftRow(sourceDefineid, false);
        if (source == null) {
            source = getPublishedRow(sourceDefineid);
        }
        if (source == null) {
            return;//源表单从未设计：目标保持空表单（首次打开设计器自动建草稿）
        }
        FormVersion draft = new FormVersion();
        draft.setDefineid(targetDefineid);
        draft.setState(STATE_DRAFT);
        draft.setVersion(0);
        draft.setNote(source.getNote());
        FarmDbFields.initInsertBean(draft, FarmUserContextLoader.getCurrentUser());
        draft.setState(STATE_DRAFT);//覆盖默认 STATE='1'
        formVersionDao.insert(draft);
        copyChildren(source.getId(), draft.getId());
    }

    //---------------- 内部实现 ----------------

    /** 取草稿行；create=true 时不存在则创建（归属 defineid） */
    private FormVersion getDraftRow(String defineid, boolean create) {
        List<FormVersion> rows = formVersionDao.findByDefineidAndState(defineid, STATE_DRAFT);
        if (!rows.isEmpty()) {
            return rows.get(0);
        }
        if (!create) {
            return null;
        }
        FormVersion draft = new FormVersion();
        draft.setDefineid(defineid);
        draft.setState(STATE_DRAFT);
        draft.setVersion(0);
        FarmDbFields.initInsertBean(draft, FarmUserContextLoader.getCurrentUser());
        draft.setState(STATE_DRAFT);//覆盖默认 STATE='1'
        formVersionDao.insert(draft);
        return draft;
    }

    /** 定义下全部版本行 ID 集（定义内查询的公共条件） */
    private Set<String> versionIdsOf(String defineid) {
        Set<String> ids = new HashSet<>();
        for (FormVersion row : formVersionDao.findByDefineid(defineid)) {
            ids.add(row.getId());
        }
        return ids;
    }

    /**
     * 草稿整树落库：物理删现有组/字段行，按请求重建（FIELDKEY 空则定义内分配 f###）
     */
    private void persistTree(FormVersion draft, FormTreeDto tree) {
        //删除前留存草稿原有字段标识：编辑同一字段改类型属正常演进，validateCustomKey 据此豁免跨版本类型冲突
        Set<String> draftExistingKeys = new HashSet<>();
        for (FormField oldField : formFieldDao.findByVersionid(draft.getId())) {
            if (oldField.getFieldkey() != null && !oldField.getFieldkey().isEmpty()) {
                draftExistingKeys.add(oldField.getFieldkey());
            }
        }
        formFieldDao.deleteByVersionid(draft.getId());
        formGroupDao.deleteByVersionid(draft.getId());
        List<FormGroupNodeDto> groupNodes = tree.getGroups() == null ? new ArrayList<>() : tree.getGroups();
        //FIELDKEY 定义内分配：扫描本定义全部版本字段行取最大 f### 序号
        Set<String> defineVersionIds = versionIdsOf(draft.getDefineid());
        int newKeySeq = maxNewKeySeq(defineVersionIds);
        //同次提交 key 去重（Set：含预收集的显式 key）；processedKeys=主循环实际处理记录
        Set<String> keysInTree = new HashSet<>();
        Set<String> processedKeys = new HashSet<>();
        List<String> groupKeysInTree = new ArrayList<>();
        //预收集：本树全部显式 key（复制分组/表单带入的 f### 此刻未落库，须先占位，自动编号才能避开）
        for (FormGroupNodeDto gn : groupNodes) {
            if (gn.getFields() == null) {
                continue;
            }
            for (FormFieldNodeDto fn : gn.getFields()) {
                String fk = fn.getFieldkey();
                if (fk != null && !fk.isEmpty()) {
                    keysInTree.add(fk);
                }
            }
        }
        int groupSort = 1;
        for (FormGroupNodeDto groupNode : groupNodes) {
            String gtype = validateGroup(groupNode, groupKeysInTree);
            FormGroup group = new FormGroup();
            group.setVersionid(draft.getId());
            group.setName(groupNode.getName());
            group.setGtype(gtype);
            group.setGroupkey(GROUP_TYPE_DETAIL.equals(gtype) ? groupNode.getGroupkey().trim() : null);
            group.setGreadonly("1".equals(groupNode.getGreadonly()) ? "1" : "0");
            group.setSortcode(groupNode.getSortcode() != null ? groupNode.getSortcode() : groupSort);
            group.setState("1");
            FarmDbFields.initInsertBean(group, FarmUserContextLoader.getCurrentUser());
            group.setState("1");
            formGroupDao.insert(group);
            List<FormFieldNodeDto> fieldNodes = groupNode.getFields() == null ? new ArrayList<>() : groupNode.getFields();
            int fieldSort = 1;
            for (FormFieldNodeDto fieldNode : fieldNodes) {
                FormField field = new FormField();
                field.setVersionid(draft.getId());
                field.setGroupid(group.getId());
                String fieldkey = fieldNode.getFieldkey();
                if (fieldkey == null || fieldkey.isEmpty()) {
                    //编号只增；跳过本树已显式占用（复制带入）的号
                    do {
                        fieldkey = String.format("f%03d", ++newKeySeq);
                    } while (!keysInTree.add(fieldkey));
                } else {
                    validateCustomKey(defineVersionIds, fieldkey, fieldNode.getFieldtype(),
                            draftExistingKeys.contains(fieldkey));
                }
                //重复（两个显式同 key）在此拦截
                if (!processedKeys.add(fieldkey)) {
                    throw new RuntimeException("同一次保存中字段标识重复:" + fieldkey);
                }
                validateField(fieldNode);
                field.setFieldkey(fieldkey);
                field.setName(fieldNode.getName());
                field.setFieldtype(fieldNode.getFieldtype());
                field.setIsrequired("1".equals(fieldNode.getIsrequired()) ? "1" : "0");
                field.setReadonly("1".equals(fieldNode.getReadonly()) ? "1" : "0");
                field.setSpan(fieldNode.getSpan() != null && fieldNode.getSpan() == 2 ? 2 : 1);
                field.setSortcode(fieldNode.getSortcode() != null ? fieldNode.getSortcode() : fieldSort);
                String fieldtype = fieldNode.getFieldtype();
                //按类型清洗不相关配置列：防止类型切换后残留（如文本字段的长度/正则带到性别/学历，
                //导致 UI/flow 按旧规则拦截而 API/导入放行的跨渠道口径分裂）
                field.setDicid(FormFieldType.DIC_SINGLE.equals(fieldtype)
                        || FormFieldType.DIC_MULTI.equals(fieldtype) ? fieldNode.getDicid() : null);
                boolean allowsRegex = FormFieldType.TEXT.equals(fieldtype)
                        || FormFieldType.TEXTAREA.equals(fieldtype)
                        || FormFieldType.LOGIN_NAME.equals(fieldtype);
                field.setValidreg(allowsRegex ? fieldNode.getValidreg() : null);
                field.setValidlen(allowsRegex ? fieldNode.getValidlen() : null);
                field.setContent(FormFieldType.STATIC_TEXT.equals(fieldtype) ? fieldNode.getContent() : null);
                field.setOptions(FormFieldType.isOptionType(fieldtype)
                        ? fieldNode.getOptions() : null);
                field.setExnames(FormFieldType.FILE.equals(fieldtype)
                        ? normalizeExnames(fieldNode.getExnames()) : null);
                field.setState("1");
                FarmDbFields.initInsertBean(field, FarmUserContextLoader.getCurrentUser());
                field.setState("1");
                formFieldDao.insert(field);
                fieldSort++;
            }
            groupSort++;
        }
        //明细分组标识与字段标识同树撞名会串值（HR 档案/工作流上下文均按 key 取值），保存期拦截
        for (String groupKey : groupKeysInTree) {
            if (keysInTree.contains(groupKey)) {
                throw new RuntimeException("明细分组标识与字段标识重复:" + groupKey);
            }
        }
        draft.setNote(tree.getNote());
        FarmDbFields.initUpdateBean(draft, FarmUserContextLoader.getCurrentUser());
        formVersionDao.update(draft);
    }

    /**
     * 自定义字段标识校验（新建字段允许指定语义化 key，供工作流等外部集成对接）：
     * 格式为小写字母开头的标识符；与本定义历史字段撞 key 时仅允许同类型（视为延续/恢复，改名自由），
     * 类型不同则拒绝——防止无意继承不兼容的历史值。
     * 例外：该标识本就存在于当前草稿（编辑同一字段），类型允许演进（如选项单选改字典单选），
     * 仅保留格式校验；跨版本类型冲突拦截只针对"新填的标识撞上别的历史字段"。
     */
    private void validateCustomKey(Set<String> defineVersionIds, String fieldkey, String fieldtype,
                                   boolean existedInDraft) {
        if (!fieldkey.matches("^[a-z][a-z0-9_]{0,31}$")) {
            throw new RuntimeException("字段标识须为小写字母开头的字母/数字/下划线(≤32位):" + fieldkey);
        }
        if (existedInDraft) {
            return;
        }
        for (FormField existing : formFieldDao.findByDefineidAndFieldkey(defineVersionIds, fieldkey)) {
            if (!existing.getFieldtype().equals(fieldtype)) {
                throw new RuntimeException("字段标识 " + fieldkey + " 已被字段「" + existing.getName()
                        + "」使用且类型不同，请更换标识");
            }
        }
    }

    /** 分组类型常量：1普通分组、2明细分组 */
    private static final String GROUP_TYPE_NORMAL = "1";
    private static final String GROUP_TYPE_DETAIL = "2";

    /**
     * 分组校验并归一类型：缺省按普通分组；明细分组 GROUPKEY 必填（小写标识符，同 FIELDKEY 口径）、
     * 同树唯一、组内禁止附件字段（行内文件元数据无法按 fieldkey 索引）。
     * 返回归一后的 GTYPE。
     */
    private String validateGroup(FormGroupNodeDto node, List<String> groupKeysInTree) {
        String gtype = GROUP_TYPE_DETAIL.equals(node.getGtype()) ? GROUP_TYPE_DETAIL : GROUP_TYPE_NORMAL;
        if (GROUP_TYPE_NORMAL.equals(gtype)) {
            return gtype;
        }
        String groupkey = node.getGroupkey() == null ? "" : node.getGroupkey().trim();
        if (!groupkey.matches("^[a-z][a-z0-9_]{0,31}$")) {
            throw new RuntimeException("明细分组「" + node.getName() + "」的分组标识须为小写字母开头的字母/数字/下划线(≤32位):"
                    + groupkey);
        }
        if (groupKeysInTree.contains(groupkey)) {
            throw new RuntimeException("同一次保存中分组标识重复:" + groupkey);
        }
        groupKeysInTree.add(groupkey);
        for (FormFieldNodeDto field : node.getFields() == null ? new ArrayList<FormFieldNodeDto>() : node.getFields()) {
            String fieldtype = field.getFieldtype();
            if (FormFieldType.FILE.equals(fieldtype)
                    || FormFieldType.USER_PICK.equals(fieldtype)
                    || FormFieldType.POSITION_PICK.equals(fieldtype)
                    || FormFieldType.ORG_PICK.equals(fieldtype)
                    || FormFieldType.USER_DETAIL.equals(fieldtype)
                    || FormFieldType.LOGIN_NAME.equals(fieldtype)) {
                throw new RuntimeException("明细分组「" + node.getName()
                        + "」不支持附件/人员/岗位/机构选择/用户详情/登录名字段:" + field.getName());
            }
        }
        return gtype;
    }

    /** 字段属性校验：类型/跨度/必填合法；字典型必须绑定存在的字典实体；选项类必须配置合法选项 */
    private void validateField(FormFieldNodeDto node) {
        String type = node.getFieldtype();
        List<String> types = List.of(FormFieldType.TEXT, FormFieldType.TEXTAREA, FormFieldType.NUMBER,
                FormFieldType.DATE, FormFieldType.DIC_SINGLE, FormFieldType.DIC_MULTI,
                FormFieldType.FILE, FormFieldType.STATIC_TEXT,
                FormFieldType.USER_PICK, FormFieldType.POSITION_PICK,
                FormFieldType.OPTION_SINGLE, FormFieldType.OPTION_MULTI,
                FormFieldType.USER_DETAIL, FormFieldType.TIME,
                FormFieldType.ORG_PICK, FormFieldType.LOGIN_NAME,
                FormFieldType.ID_CARD, FormFieldType.GENDER, FormFieldType.EDUCATION,
                FormFieldType.BIRTHDAY, FormFieldType.NATIVE_PLACE);
        if (type == null || !types.contains(type)) {
            throw new RuntimeException("字段类型非法:" + type);
        }
        if (FormFieldType.DIC_SINGLE.equals(type) || FormFieldType.DIC_MULTI.equals(type)) {
            if (node.getDicid() == null || node.getDicid().isEmpty()) {
                throw new RuntimeException("字典字段必须绑定字典:" + node.getName());
            }
            if (dicEntityServiceImpl.getDicEntityByKeyId(node.getDicid()) == null) {
                throw new RuntimeException("绑定的字典不存在:" + node.getDicid());
            }
        }
        if (FormFieldType.isOptionType(type)) {
            validateOptions(node);
        }
        if (FormFieldType.STATIC_TEXT.equals(type)) {
            if (node.getContent() == null || node.getContent().trim().isEmpty()) {
                throw new RuntimeException("静态文本「" + node.getName() + "」内容不能为空");
            }
            if (node.getContent().length() > 1024) {
                throw new RuntimeException("静态文本「" + node.getName() + "」内容超长（上限 1024 字符）");
            }
        }
        if (node.getValidlen() != null && node.getValidlen() < 0) {
            throw new RuntimeException("值长度不能为负:" + node.getName());
        }
    }

    /**
     * 内置选项校验：合法 JSON 数组、≥1 项、每项 label/value 非空、value 不重复、长度上限。
     */
    private void validateOptions(FormFieldNodeDto node) {
        String raw = node.getOptions();
        if (raw == null || raw.isBlank()) {
            throw new RuntimeException("选项字段「" + node.getName() + "」未配置选项");
        }
        if (raw.length() > 2048) {
            throw new RuntimeException("选项字段「" + node.getName() + "」选项过多（存储上限 2048 字符）");
        }
        List<Map<String, String>> options = parseOptions(raw);
        if (options.isEmpty()) {
            throw new RuntimeException("选项字段「" + node.getName() + "」至少需要一个选项");
        }
        java.util.Set<String> values = new java.util.HashSet<>();
        for (Map<String, String> option : options) {
            String label = option.get("label");
            String value = option.get("value");
            if (label == null || label.isBlank() || value == null || value.isBlank()) {
                throw new RuntimeException("选项字段「" + node.getName() + "」存在 label/value 为空的选项");
            }
            if (!values.add(value)) {
                throw new RuntimeException("选项字段「" + node.getName() + "」选项值重复:" + value);
            }
        }
    }

    /**
     * 附件字段扩展名白名单规范化：小写/去空/去重，逗号拼接。
     * 空值返回 null（沿用全局白名单 farm2.config.file.exnames）；
     * 非空时每项必须是全局白名单成员（子集语义），否则报错（防前端勾选项与参数漂移）。
     */
    private String normalizeExnames(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        java.util.LinkedHashSet<String> picked = new java.util.LinkedHashSet<>();
        for (String s : raw.split(",")) {
            String ex = s.trim().toLowerCase();
            if (!ex.isEmpty()) {
                picked.add(ex);
            }
        }
        if (picked.isEmpty()) {
            return null;
        }
        //全局白名单元素统一小写（与文件实际扩展名/上传校验口径对齐）
        java.util.Set<String> global = new java.util.HashSet<>(
                farmParameter.getStringListParameter("farm2.config.file.exnames").stream()
                        .map(s -> s.trim().toLowerCase()).toList());
        for (String ex : picked) {
            if (!global.contains(ex)) {
                throw new RuntimeException("附件扩展名「" + ex
                        + "」不在全局白名单 farm2.config.file.exnames 内，不允许作为字段白名单");
            }
        }
        return String.join(",", picked);
    }

    /** 解析选项 JSON（[{label,value}]；格式错返回空列表由调用方拦截） */
    private List<Map<String, String>> parseOptions(String raw) {
        try {
            return MAPPER.readValue(raw == null ? "[]" : raw,
                    MAPPER.getTypeFactory().constructCollectionType(List.class, Map.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    /** 定义内扫描 f### 最大序号 */
    private int maxNewKeySeq(Set<String> defineVersionIds) {
        int max = 0;
        for (FormField row : formFieldDao.findByVersionids(defineVersionIds)) {
            Matcher m = NEW_KEY_PATTERN.matcher(row.getFieldkey() == null ? "" : row.getFieldkey());
            if (m.matches()) {
                int seq = Integer.parseInt(m.group(1));
                if (seq > max) {
                    max = seq;
                }
            }
        }
        return max;
    }

    /** 复制版本行（DEFINEID 延续；组/字段另行复制） */
    private FormVersion copyVersionRow(FormVersion source, String state, int version, String publishTime) {
        FormVersion target = new FormVersion();
        target.setDefineid(source.getDefineid());
        target.setState(state);
        target.setVersion(version);
        target.setPublishtime(publishTime);
        target.setNote(source.getNote());
        FarmDbFields.initInsertBean(target, FarmUserContextLoader.getCurrentUser());
        target.setState(state);
        formVersionDao.insert(target);
        return target;
    }

    /** 把源版本的组/字段整树复制到目标版本，FIELDKEY 不变 */
    private void copyChildren(String sourceVersionid, String targetVersionid) {
        Map<String, String> groupIdMap = new HashMap<>();
        List<FormGroup> groups = formGroupDao.findByVersionid(sourceVersionid);
        for (FormGroup sourceGroup : groups) {
            FormGroup group = new FormGroup();
            group.setVersionid(targetVersionid);
            group.setName(sourceGroup.getName());
            group.setGtype(sourceGroup.getGtype());
            group.setGroupkey(sourceGroup.getGroupkey());
            group.setGreadonly(sourceGroup.getGreadonly());
            group.setSortcode(sourceGroup.getSortcode());
            group.setState("1");
            FarmDbFields.initInsertBean(group, FarmUserContextLoader.getCurrentUser());
            group.setState("1");
            formGroupDao.insert(group);
            groupIdMap.put(sourceGroup.getId(), group.getId());
        }
        List<FormField> fields = formFieldDao.findByVersionid(sourceVersionid);
        for (FormField sourceField : fields) {
            FormField field = new FormField();
            field.setVersionid(targetVersionid);
            field.setGroupid(groupIdMap.get(sourceField.getGroupid()));
            field.setFieldkey(sourceField.getFieldkey());
            field.setName(sourceField.getName());
            field.setFieldtype(sourceField.getFieldtype());
            field.setIsrequired(sourceField.getIsrequired());
            field.setReadonly(sourceField.getReadonly());
            field.setSpan(sourceField.getSpan());
            field.setSortcode(sourceField.getSortcode());
            field.setDicid(sourceField.getDicid());
            field.setValidreg(sourceField.getValidreg());
            field.setValidlen(sourceField.getValidlen());
            field.setContent(sourceField.getContent());
            field.setOptions(sourceField.getOptions());
            field.setExnames(sourceField.getExnames());
            field.setState("1");
            FarmDbFields.initInsertBean(field, FarmUserContextLoader.getCurrentUser());
            field.setState("1");
            formFieldDao.insert(field);
        }
    }

    /** 组装版本树响应 */
    private FormTreeDto buildTree(FormVersion version) {
        FormTreeDto tree = new FormTreeDto();
        tree.setId(version.getId());
        tree.setVersion(version.getVersion());
        tree.setNote(version.getNote());
        List<FormGroupNodeDto> groupDtos = new ArrayList<>();
        List<FormField> allFields = formFieldDao.findByVersionid(version.getId());
        for (FormGroup group : formGroupDao.findByVersionid(version.getId())) {
            FormGroupNodeDto groupDto = new FormGroupNodeDto();
            groupDto.setId(group.getId());
            groupDto.setName(group.getName());
            groupDto.setGtype(group.getGtype());
            groupDto.setGroupkey(group.getGroupkey());
            groupDto.setGreadonly(group.getGreadonly());
            groupDto.setSortcode(group.getSortcode());
            List<FormFieldNodeDto> fieldDtos = new ArrayList<>();
            for (FormField field : allFields) {
                if (!field.getGroupid().equals(group.getId())) {
                    continue;
                }
                fieldDtos.add(toFieldDto(field));
            }
            groupDto.setFields(fieldDtos);
            groupDtos.add(groupDto);
        }
        tree.setGroups(groupDtos);
        return tree;
    }

    private FormFieldNodeDto toFieldDto(FormField field) {
        FormFieldNodeDto dto = new FormFieldNodeDto();
        dto.setId(field.getId());
        dto.setFieldkey(field.getFieldkey());
        dto.setName(field.getName());
        dto.setFieldtype(field.getFieldtype());
        dto.setIsrequired(field.getIsrequired());
        dto.setReadonly(field.getReadonly());
        dto.setSpan(field.getSpan());
        dto.setSortcode(field.getSortcode());
        dto.setDicid(field.getDicid());
        dto.setValidreg(field.getValidreg());
        dto.setValidlen(field.getValidlen());
        dto.setContent(field.getContent());
        dto.setOptions(field.getOptions());
        dto.setExnames(field.getExnames());
        return dto;
    }
}
