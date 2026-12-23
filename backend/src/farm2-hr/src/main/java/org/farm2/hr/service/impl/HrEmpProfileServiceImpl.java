package org.farm2.hr.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.enums.FormAnchorKeyEnum;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.domain.HrEmpProfileValue;
import org.farm2.hr.dto.profile.ProfileFieldViewDto;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;
import org.farm2.hr.dto.profile.ProfileFileNodeDto;
import org.farm2.hr.dto.profile.ProfileGroupViewDto;
import org.farm2.hr.dto.profile.ProfileValueNodeDto;
import org.farm2.hr.dto.profile.ProfileValueSaveDto;
import org.farm2.hr.dto.profile.ProfileViewDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 员工档案：整表读取/保存；附件注册随值行迁移。
 *
 * @author SPL
 */
@Service
public class HrEmpProfileServiceImpl implements HrEmpProfileServiceInter {

    /** 员工档案绑定的表单锚点 KEY（注册于 farm2-form FormAnchorKeyEnum，种子数据预置） */
    private static final String PROFILE_FORM_KEY = FormAnchorKeyEnum.HR_EMP_PROFILE.name();
    /** 明细分组值序列化（JSON 数组文本存 VALUE 列） */
    private static final ObjectMapper MAPPER = new ObjectMapper();
    //STRICT 模式必须用 uuuu（无纪元年）：yyyy 是 year-of-era，无 G 纪元标记时任何日期都会解析失败
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    /** 时间字段（14）格式 HHmmss，STRICT 拒绝越界时分秒 */
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HHmmss").withResolverStyle(ResolverStyle.STRICT);

    @Autowired
    private FormDefineServiceInter formDefineServiceImpl;
    @Autowired
    private FormVersionServiceInter formVersionServiceImpl;
    @Autowired
    private FormGroupDao formGroupDao;
    @Autowired
    private FormFieldDao formFieldDao;
    @Autowired
    private HrEmpProfileValueDao hrEmpProfileValueDao;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private ResourceFileRegisteDao resourceFileRegisteDao;
    @Autowired
    private DicTypeServiceInter dicTypeServiceImpl;
    @Autowired
    private DicEntityServiceInter dicEntityServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private org.farm2.luser.dao.LocalUserDao localUserDao;
    @Autowired
    private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    /** 联系方式（IAM 域独立子表；档案窗内嵌区块与档案字段同事务对账） */
    @Autowired
    private org.farm2.luser.service.LocalContactsServiceInter localContactsServiceImpl;

    @Override
    public ProfileViewDto getProfile(String userkey) {
        ProfileViewDto view = new ProfileViewDto();
        view.setGroups(new ArrayList<>());
        //联系方式不依赖档案模板：模板未发布时档案区为空，联系方式仍正常返回
        view.setContacts(localContactsServiceImpl.listByLoginname(userkey));
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            return view;
        }
        view.setTemplateid(template.getId());
        view.setVersion(template.getVersion());
        //用户有效值行按 fieldkey 分桶
        Map<String, List<HrEmpProfileValue>> valueMap = new HashMap<>();
        for (HrEmpProfileValue value : hrEmpProfileValueDao.findActiveByUserkey(userkey)) {
            valueMap.computeIfAbsent(value.getFieldkey(), k -> new ArrayList<>()).add(value);
        }
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            ProfileGroupViewDto groupDto = new ProfileGroupViewDto();
            groupDto.setId(group.getId());
            groupDto.setName(group.getName());
            groupDto.setGtype(group.getGtype());
            groupDto.setGroupkey(group.getGroupkey());
            groupDto.setGreadonly(group.getGreadonly());
            List<ProfileFieldViewDto> fieldDtos = new ArrayList<>();
            //明细分组：行数据=FIELDKEY=GROUPKEY 的档案值行（JSON 数组文本）；列定义照常下发但无标量值
            if (isDetailGroup(group)) {
                List<HrEmpProfileValue> detailRows =
                        valueMap.getOrDefault(group.getGroupkey(), new ArrayList<>());
                groupDto.setDetailJson(detailRows.isEmpty() ? null : detailRows.get(0).getValue());
                for (FormField field : formFieldDao.findByVersionid(template.getId())) {
                    if (!field.getGroupid().equals(group.getId())) {
                        continue;
                    }
                    ProfileFieldViewDto fieldDto = toFieldDefinition(field);
                    fieldDto.setValues(new ArrayList<>());
                    fieldDto.setFiles(new ArrayList<>());
                    fieldDtos.add(fieldDto);
                }
                groupDto.setFields(fieldDtos);
                view.getGroups().add(groupDto);
                continue;
            }
            for (FormField field : formFieldDao.findByVersionid(template.getId())) {
                if (!field.getGroupid().equals(group.getId())) {
                    continue;
                }
                ProfileFieldViewDto fieldDto = toFieldDefinition(field);
                List<HrEmpProfileValue> rows =
                        valueMap.getOrDefault(field.getFieldkey(), new ArrayList<>());
                if (FormFieldType.FILE.equals(field.getFieldtype())) {
                    fieldDto.setFiles(resolveFiles(rows));
                    fieldDto.setValues(new ArrayList<>());
                } else {
                    List<ProfileValueNodeDto> valueNodes = new ArrayList<>();
                    for (HrEmpProfileValue row : rows) {
                        ProfileValueNodeDto node = new ProfileValueNodeDto();
                        node.setSeq(row.getSeq());
                        node.setValue(row.getValue());
                        node.setNumval(row.getNumval());
                        valueNodes.add(node);
                    }
                    fieldDto.setValues(valueNodes);
                    fieldDto.setFiles(new ArrayList<>());
                }
                fieldDtos.add(fieldDto);
            }
            groupDto.setFields(fieldDtos);
            view.getGroups().add(groupDto);
        }
        return view;
    }

    @Transactional
    @Override
    public void saveProfile(ProfileValueSaveDto dto) {
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            throw new RuntimeException("尚未发布档案模板，不能保存档案");
        }
        if (localUserServiceImpl.getLocalUserByLoginName(dto.getUserkey()) == null) {
            throw new RuntimeException("员工不存在:" + dto.getUserkey());
        }
        //行锁（FOR UPDATE）：与流程 merge 写入及其他保存按员工串行，防失效/插入互相覆盖
        localUserDao.lockByLoginname(dto.getUserkey());
        Map<String, FormField> fieldMap = new HashMap<>();
        for (FormField field : formFieldDao.findByVersionid(template.getId())) {
            fieldMap.put(field.getFieldkey(), field);
        }
        //明细分组（GTYPE=2）识别：整组存一行 JSON 数组值（FIELDKEY=GROUPKEY），组内列字段不走标量循环
        Map<String, FormGroup> detailGroupByKey = new HashMap<>();
        Map<String, FormGroup> groupById = new HashMap<>();
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            groupById.put(group.getId(), group);
            if (isDetailGroup(group)) {
                detailGroupByKey.put(group.getGroupkey(), group);
            }
        }
        //旧有效值行（含附件值行，注册移动用）
        List<HrEmpProfileValue> oldRows = hrEmpProfileValueDao.findActiveByUserkey(dto.getUserkey());
        Set<String> oldFileValueIds = new HashSet<>();
        for (HrEmpProfileValue old : oldRows) {
            FormField of = fieldMap.get(old.getFieldkey());
            if (of != null && FormFieldType.FILE.equals(of.getFieldtype())) {
                oldFileValueIds.add(old.getId());
            }
        }
        //旧值行全部置 9（一条 SQL）——必须先失效旧值再插新值，顺序颠倒会把新插入的行一并置 9
        hrEmpProfileValueDao.invalidateByUserkey(dto.getUserkey(),
                org.farm2.tools.time.FarmTimeTool.getTimeDate14(),
                FarmUserContextLoader.getCurrentUser().getLoginname());
        //附件注册移动：旧值行全部注册先注销（保留文件的旧注册同样注销，防悬空累积；
        //文件仍有其他业务归属时保持 active），新值行插入后统一重新 submit
        for (String oldId : oldFileValueIds) {
            resourceFileServiceImpl.cancelByApp(Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE, oldId);
        }
        //明细分组存值（在 invalidate 之后）：逐行×逐列校验后整组序列化为 JSON 一行
        for (Map.Entry<String, FormGroup> entry : detailGroupByKey.entrySet()) {
            Object raw = dto.getValues() == null ? null : dto.getValues().get(entry.getKey());
            String json = normalizeDetailGroup(entry.getValue(), fieldMap.values(), raw);
            if (json == null) {
                continue;
            }
            HrEmpProfileValue valueRow = new HrEmpProfileValue();
            valueRow.setUserkey(dto.getUserkey());
            valueRow.setTemplateid(template.getId());
            valueRow.setFieldkey(entry.getKey());
            valueRow.setSeq(1);
            valueRow.setValue(json);
            valueRow.setState("1");
            FarmDbFields.initInsertBean(valueRow, FarmUserContextLoader.getCurrentUser());
            hrEmpProfileValueDao.insert(valueRow);
        }
        //逐字段校验并插入新值行（明细分组的列字段跳过——其值已随组 JSON 存储）
        for (FormField field : fieldMap.values()) {
            FormGroup owner = groupById.get(field.getGroupid());
            if (owner != null && isDetailGroup(owner)) {
                continue;
            }
            //静态文本无值不产生档案行
            if (FormFieldType.STATIC_TEXT.equals(field.getFieldtype())) {
                continue;
            }
            Object raw = dto.getValues() == null ? null : dto.getValues().get(field.getFieldkey());
            List<String> normalized = normalizeAndValidate(field, raw);
            int seq = 1;
            for (String value : normalized) {
                HrEmpProfileValue valueRow = new HrEmpProfileValue();
                valueRow.setUserkey(dto.getUserkey());
                valueRow.setTemplateid(template.getId());
                valueRow.setFieldkey(field.getFieldkey());
                valueRow.setSeq(seq++);
                valueRow.setValue(value);
                if (FormFieldType.NUMBER.equals(field.getFieldtype())) {
                    valueRow.setNumval(new BigDecimal(value));
                }
                valueRow.setState("1");
                FarmDbFields.initInsertBean(valueRow, FarmUserContextLoader.getCurrentUser());
                hrEmpProfileValueDao.insert(valueRow);
                if (FormFieldType.FILE.equals(field.getFieldtype())) {
                    resourceFileServiceImpl.submit(value, Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE, valueRow.getId());
                }
            }
        }
        //联系方式全量对账（null=不触碰：流程档案保存动作/Excel 导入不传此载荷，行为不变）；
        //同事务 + 已持用户行锁，档案字段与联系方式要么一起成功要么一起回滚
        localContactsServiceImpl.applyByUser(dto.getUserkey(), dto.getContacts());
        Farm2Events.builder(F2EObjectT.USER, dto.getUserkey(), F2EActionT.PROFILE_EDIT)
                .content("档案维护").emit();
    }

    @Override
    public void validateImportValues(Map<String, Object> values) {
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            throw new RuntimeException("尚未发布档案模板，不能导入档案");
        }
        Map<String, FormGroup> groupById = new HashMap<>();
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            groupById.put(group.getId(), group);
        }
        for (FormField field : formFieldDao.findByVersionid(template.getId())) {
            FormGroup owner = groupById.get(field.getGroupid());
            //口径与导入模板可填列一致：跳过明细组列、静态文本，以及 Excel 无法表达的
            //附件(7)/人员(9)/岗位(10)/用户详情(13)/时间(14)——否则模板里必填的此类字段会整批阻断导入
            String type = field.getFieldtype();
            if ((owner != null && isDetailGroup(owner)) || FormFieldType.STATIC_TEXT.equals(type)
                    || FormFieldType.FILE.equals(type) || FormFieldType.USER_PICK.equals(type)
                    || FormFieldType.POSITION_PICK.equals(type) || FormFieldType.USER_DETAIL.equals(type)
                    || FormFieldType.TIME.equals(type)) {
                continue;
            }
            normalizeAndValidate(field, values == null ? null : values.get(field.getFieldkey()));
        }
    }

    @Override
    @Transactional
    public void saveImportProfile(String userkey, Map<String, Object> imported, boolean newUser) {
        Map<String, Object> merged;
        if (newUser) {
            merged = imported == null ? new LinkedHashMap<>() : new LinkedHashMap<>(imported);
        } else {
            //先取员工行锁再读现值底图（saveProfile 内会再锁一次，同事务内重复 FOR UPDATE 无害）：
            //锁前读取存在毫秒级丢更新窗口——并发写者在"读完之后、锁拿到前"提交的改动会被全量替换覆盖
            localUserDao.lockByLoginname(userkey);
            merged = loadExistingProfileValues(userkey);
            if (imported != null) {
                merged.putAll(imported);
            }
        }
        ProfileValueSaveDto dto = new ProfileValueSaveDto();
        dto.setUserkey(userkey);
        dto.setValues(merged);
        saveProfile(dto);
    }

    /**
     * 读员工当前全部有效档案值，构造 saveProfile 同形态的入参底图：
     * 标量字段按 SEQ 收单值/List；明细组把 JSON 文本解析回行数组（防止全量替换语义清空明细）。
     */
    @Override
    public Map<String, Object> loadExistingProfileValues(String userkey) {
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            throw new RuntimeException("尚未发布档案模板，不能保存档案");
        }
        Map<String, FormField> fieldMap = new HashMap<>();
        for (FormField field : formFieldDao.findByVersionid(template.getId())) {
            fieldMap.put(field.getFieldkey(), field);
        }
        Map<String, FormGroup> detailGroupByKey = new HashMap<>();
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            if (isDetailGroup(group)) {
                detailGroupByKey.put(group.getGroupkey(), group);
            }
        }
        Map<String, Object> merged = new LinkedHashMap<>();
        for (HrEmpProfileValue row : hrEmpProfileValueDao.findActiveByUserkey(userkey)) {
            String fieldkey = row.getFieldkey();
            if (detailGroupByKey.containsKey(fieldkey)) {
                try {
                    merged.put(fieldkey, MAPPER.readValue(row.getValue(), Object.class));
                } catch (Exception e) {
                    throw new RuntimeException("既有明细档案解析失败，为避免覆盖已中止:" + fieldkey);
                }
                continue;
            }
            if (!fieldMap.containsKey(fieldkey)) {
                continue;
            }
            Object existing = merged.get(fieldkey);
            if (existing == null) {
                merged.put(fieldkey, row.getValue());
            } else if (existing instanceof List) {
                @SuppressWarnings("unchecked")
                List<Object> list = (List<Object>) existing;
                list.add(row.getValue());
            } else {
                List<Object> list = new ArrayList<>();
                list.add(existing);
                list.add(row.getValue());
                merged.put(fieldkey, list);
            }
        }
        return merged;
    }

    @Override
    public ProfileMergeResultDto getCompletion(String userkey) {
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            //档案体系未启用时完成度无意义（区别于"无必填项=100"的既有语义），消费方按 null 显"—"
            return null;
        }
        return buildCompletion(userkey, template);
    }

    @Override
    public ProfileMergeResultDto mergeProfileFields(String userkey,
                                                    List<org.farm2.flow.node.FlowDynamicArg> args,
                                                    String sourceNote) {
        //1.员工存在即取行锁（FOR UPDATE）：merge 与人工保存、并行支路多写者按员工串行
        if (localUserDao.lockByLoginname(userkey) == null) {
            throw new RuntimeException("员工不存在:" + userkey);
        }
        FormVersion template = getPublishedTemplate();
        if (template == null) {
            throw new RuntimeException("尚未发布档案模板，不能写入档案");
        }
        if (args == null || args.isEmpty()) {
            return buildCompletion(userkey, template);
        }
        Map<String, FormField> fieldMap = new HashMap<>();
        for (FormField field : formFieldDao.findByVersionid(template.getId())) {
            fieldMap.put(field.getFieldkey(), field);
        }
        Map<String, FormGroup> groupById = new HashMap<>();
        for (FormGroup group : formGroupDao.findByVersionid(template.getId())) {
            groupById.put(group.getId(), group);
        }
        //旧有效值行按 fieldkey 分桶
        Map<String, List<HrEmpProfileValue>> oldByField = new LinkedHashMap<>();
        for (HrEmpProfileValue old : hrEmpProfileValueDao.findActiveByUserkey(userkey)) {
            oldByField.computeIfAbsent(old.getFieldkey(), k -> new ArrayList<>()).add(old);
        }
        //2.逐字段校验归一；APPEND=旧值并集（全多值类型按值去重）
        Map<String, List<String>> newValuesByField = new LinkedHashMap<>();
        for (org.farm2.flow.node.FlowDynamicArg arg : args) {
            String target = arg.getTarget();
            FormField field = fieldMap.get(target);
            if (field == null) {
                //引擎已按当前表单校验；防御性抛错不静默
                throw new RuntimeException("目标字段已不存在（档案表单可能已改版）：" + target);
            }
            FormGroup owner = groupById.get(field.getGroupid());
            if (owner != null && isDetailGroup(owner)) {
                throw new RuntimeException("明细组列字段不支持流程映射，请在档案中直接维护：" + field.getName());
            }
            List<String> incoming = normalizeAndValidate(field, arg.getValue());
            List<String> finalValues = new ArrayList<>();
            if ("APPEND".equals(arg.getMode())) {
                for (HrEmpProfileValue row : oldByField.getOrDefault(target, List.of())) {
                    if (row.getValue() != null && !row.getValue().isBlank()) {
                        finalValues.add(row.getValue());
                    }
                }
                for (String v : incoming) {
                    if (!finalValues.contains(v)) {
                        finalValues.add(v);
                    }
                }
            } else {
                finalValues.addAll(incoming);
            }
            newValuesByField.put(target, finalValues);
        }
        String now = FarmTimeTool.getTimeDate14();
        String operator = FarmUserContextLoader.getCurrentUser().getLoginname();
        //3.附件旧值行注册全部注销（移动语义：保留文件的旧注册同样注销，防悬空累积；
        //  文件仍有 FLOW_INSTANCE 等其他归属时保持 active）
        for (String target : newValuesByField.keySet()) {
            if (!FormFieldType.FILE.equals(fieldMap.get(target).getFieldtype())) {
                continue;
            }
            for (HrEmpProfileValue old : oldByField.getOrDefault(target, List.of())) {
                resourceFileServiceImpl.cancelByApp(Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE,
                        old.getId());
            }
        }
        //4.字段级失效（仅涉及字段；未映射字段一行不动）→ 插新值行 → 附件注册
        hrEmpProfileValueDao.invalidateByUserkeyAndFieldkeys(userkey,
                new ArrayList<>(newValuesByField.keySet()), now, operator);
        for (Map.Entry<String, List<String>> entry : newValuesByField.entrySet()) {
            FormField field = fieldMap.get(entry.getKey());
            int seq = 1;
            for (String value : entry.getValue()) {
                HrEmpProfileValue valueRow = new HrEmpProfileValue();
                valueRow.setUserkey(userkey);
                valueRow.setTemplateid(template.getId());
                valueRow.setFieldkey(entry.getKey());
                valueRow.setSeq(seq++);
                valueRow.setValue(value);
                if (FormFieldType.NUMBER.equals(field.getFieldtype())) {
                    valueRow.setNumval(new BigDecimal(value));
                }
                valueRow.setState("1");
                FarmDbFields.initInsertBean(valueRow, FarmUserContextLoader.getCurrentUser());
                hrEmpProfileValueDao.insert(valueRow);
                if (FormFieldType.FILE.equals(field.getFieldtype())) {
                    resourceFileServiceImpl.submit(value,
                            Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE, valueRow.getId());
                }
            }
        }
        Farm2Events.builder(F2EObjectT.USER, userkey, F2EActionT.PROFILE_EDIT)
                .content("档案流程写入" + (sourceNote == null ? "" : "：" + sourceNote)).emit();
        return buildCompletion(userkey, template);
    }

    /**
     * 完成度计算（写入后同事务读取最新值）：
     * 项口径=普通字段（排除静态文本8/用户详情13/只读字段/明细列）+ 明细分组本身 1 项；
     * 明细组任一列必填即必填项，有非空行算填。
     */
    private ProfileMergeResultDto buildCompletion(String userkey, FormVersion template) {
        List<HrEmpProfileValue> rows = hrEmpProfileValueDao.findActiveByUserkey(userkey);
        Map<String, List<HrEmpProfileValue>> byKey = new HashMap<>();
        for (HrEmpProfileValue row : rows) {
            byKey.computeIfAbsent(row.getFieldkey(), k -> new ArrayList<>()).add(row);
        }
        List<FormField> allFields = formFieldDao.findByVersionid(template.getId());
        List<FormGroup> groups = formGroupDao.findByVersionid(template.getId());
        Map<String, FormField> fieldById = new HashMap<>();
        for (FormField f : allFields) {
            fieldById.put(f.getId(), f);
        }
        int total = 0;
        int requiredTotal = 0;
        int filled = 0;
        int requiredFilled = 0;
        //明细分组项
        for (FormGroup group : groups) {
            if (!isDetailGroup(group)) {
                continue;
            }
            total++;
            boolean required = false;
            for (FormField f : allFields) {
                if (group.getId().equals(f.getGroupid()) && "1".equals(f.getIsrequired())) {
                    required = true;
                    break;
                }
            }
            if (required) {
                requiredTotal++;
            }
            if (isDetailFilled(byKey.get(group.getGroupkey()))) {
                filled++;
                if (required) {
                    requiredFilled++;
                }
            }
        }
        //普通字段项（排除静态文本/用户详情/只读/明细列）
        for (FormField field : allFields) {
            FormGroup owner = null;
            for (FormGroup g : groups) {
                if (g.getId().equals(field.getGroupid())) {
                    owner = g;
                    break;
                }
            }
            if (owner != null && isDetailGroup(owner)) {
                continue;
            }
            if (FormFieldType.STATIC_TEXT.equals(field.getFieldtype())
                    || FormFieldType.USER_DETAIL.equals(field.getFieldtype())
                    || "1".equals(field.getReadonly())) {
                continue;
            }
            total++;
            boolean required = "1".equals(field.getIsrequired());
            if (required) {
                requiredTotal++;
            }
            if (isScalarFilled(byKey.get(field.getFieldkey()))) {
                filled++;
                if (required) {
                    requiredFilled++;
                }
            }
        }
        int percent = requiredTotal == 0 ? 100 : requiredFilled * 100 / requiredTotal;
        int percentAll = total == 0 ? 100 : filled * 100 / total;
        return new ProfileMergeResultDto(percent, percentAll);
    }

    /** 标量字段有有效值行（值非空）算填 */
    private boolean isScalarFilled(List<HrEmpProfileValue> rows) {
        if (rows == null) {
            return false;
        }
        for (HrEmpProfileValue row : rows) {
            if (row.getValue() != null && !row.getValue().isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** 明细组值行 JSON 可解析为非空行数组算填 */
    private boolean isDetailFilled(List<HrEmpProfileValue> rows) {
        if (rows == null || rows.isEmpty()) {
            return false;
        }
        for (HrEmpProfileValue row : rows) {
            String json = row.getValue();
            if (json == null || json.isBlank()) {
                continue;
            }
            try {
                com.fasterxml.jackson.databind.JsonNode array = MAPPER.readTree(json);
                if (array.isArray() && !array.isEmpty()) {
                    return true;
                }
            } catch (Exception ignore) {
                //非法 JSON 不算填
            }
        }
        return false;
    }

    /** 明细分组判定（GTYPE=2 且有 GROUPKEY） */
    private boolean isDetailGroup(FormGroup group) {
        return "2".equals(group.getGtype())
                && group.getGroupkey() != null && !group.getGroupkey().isEmpty();
    }

    /** 明细整组 JSON 存储上限（UTF-8 字节）：VALUE 列 TEXT 上限 65535，留余量拦截 */
    private static final int DETAIL_JSON_MAX_BYTES = 60000;

    /**
     * 明细分组值归一：raw 为行对象数组（{列fieldkey:单元格值}），逐行×逐列校验，序列化为 JSON 文本
     * （空数组/非数组入参返回 null 不产生值行）。校验与标量字段同口径：
     * 全空行剔除（先于必填校验）、必填、数字可解析、日期/时间真实日历、字典/选项合法项
     * （按列缓存一次，杜绝逐格查库）、文本长度/正则；静态文本(8)列为展示配置不入库；
     * 多值单元格（字典多选/选项多选）保持数组形态、数字保持原类型，前端控件直读不转换。
     * 存储上限按 UTF-8 字节计（VALUE 列 TEXT）。
     */
    private String normalizeDetailGroup(FormGroup group, java.util.Collection<FormField> allFields, Object raw) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof List)) {
            throw new RuntimeException("明细「" + group.getName() + "」数据格式非法（应为行数组）");
        }
        List<?> rows = (List<?>) raw;
        if (rows.isEmpty()) {
            return null;
        }
        List<FormField> columns = new ArrayList<>();
        for (FormField field : allFields) {
            if (group.getId().equals(field.getGroupid())
                    && !FormFieldType.STATIC_TEXT.equals(field.getFieldtype())) {
                columns.add(field);
            }
        }
        //列级缓存：字典/选项合法项一次加载（多行共用，避免逐格查库）
        Map<String, Set<String>> dicKeysByDicid = new HashMap<>();
        Map<String, Set<String>> optionKeysByField = new HashMap<>();
        List<Map<String, Object>> sanitized = new ArrayList<>();
        int rowNo = 0;
        for (Object rowObj : rows) {
            rowNo++;
            if (!(rowObj instanceof Map)) {
                throw new RuntimeException("明细「" + group.getName() + "」第 " + rowNo + " 行数据格式非法");
            }
            Map<?, ?> row = (Map<?, ?>) rowObj;
            //全空行剔除（先于必填校验：用户点"添加一行"未填的尾部空行不落库也不再报必填）
            boolean allEmpty = true;
            for (FormField column : columns) {
                if (!isCellEmpty(row.get(column.getFieldkey()))) {
                    allEmpty = false;
                    break;
                }
            }
            if (allEmpty) {
                continue;
            }
            Map<String, Object> cells = new LinkedHashMap<>();
            for (FormField column : columns) {
                Object cell = row.get(column.getFieldkey());
                if (isCellEmpty(cell)) {
                    if ("1".equals(column.getIsrequired())) {
                        throw new RuntimeException("明细「" + group.getName() + "」第 " + rowNo
                                + " 行请填写「" + column.getName() + "」");
                    }
                    continue;
                }
                validateDetailCell(group, column, rowNo, cell, dicKeysByDicid, optionKeysByField);
                //标量字符串单元格入库前归一 trim（与标量路径同口径，防" MALE "校验通过但原值入库
                //导致富化/等值查询失配）；身份证末位 x 统一大写 X。多值(6/12)为数组不在此处理
                if (cell instanceof String s) {
                    String normalized = s.trim();
                    if (FormFieldType.ID_CARD.equals(column.getFieldtype())
                            && normalized.length() == 18 && normalized.charAt(17) == 'x') {
                        normalized = normalized.substring(0, 17) + 'X';
                    }
                    cell = normalized;
                }
                cells.put(column.getFieldkey(), cell);
            }
            sanitized.add(cells);
        }
        if (sanitized.isEmpty()) {
            //全部为空行：等价于清空该明细组
            return null;
        }
        String json;
        try {
            json = MAPPER.writeValueAsString(sanitized);
        } catch (Exception e) {
            throw new RuntimeException("明细「" + group.getName() + "」序列化失败:" + e.getMessage());
        }
        int bytes = json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        if (bytes > DETAIL_JSON_MAX_BYTES) {
            throw new RuntimeException("明细「" + group.getName()
                    + "」内容过长（存储上限约 " + DETAIL_JSON_MAX_BYTES + " 字节，当前 " + bytes
                    + "），请精简行数或单元格内容");
        }
        return json;
    }

    /** 明细单元格判空：null / 空白字符串 / 空数组 */
    private boolean isCellEmpty(Object cell) {
        return cell == null
                || (cell instanceof String && ((String) cell).trim().isEmpty())
                || (cell instanceof List && ((List<?>) cell).isEmpty());
    }

    /** 单元格按列类型校验（错误提示带行号与列名；字典/选项合法项走列级缓存） */
    private void validateDetailCell(FormGroup group, FormField column, int rowNo, Object cell,
                                    Map<String, Set<String>> dicKeysByDicid,
                                    Map<String, Set<String>> optionKeysByField) {
        String where = "明细「" + group.getName() + "」第 " + rowNo + " 行「" + column.getName() + "」";
        String type = column.getFieldtype();
        try {
            if (FormFieldType.NUMBER.equals(type)) {
                new BigDecimal(String.valueOf(cell));
            } else if (FormFieldType.isDateLike(type)) {
                validateDate(String.valueOf(cell).trim());
            } else if (FormFieldType.TIME.equals(type)) {
                validateTime(String.valueOf(cell).trim());
            } else if (FormFieldType.DIC_SINGLE.equals(type)) {
                Set<String> keys = dicKeysByDicid.computeIfAbsent(column.getDicid(), this::getDicItemKeys);
                if (!keys.contains(String.valueOf(cell).trim())) {
                    throw new RuntimeException("字典项不合法:" + cell);
                }
            } else if (FormFieldType.DIC_MULTI.equals(type)) {
                Set<String> keys = dicKeysByDicid.computeIfAbsent(column.getDicid(), this::getDicItemKeys);
                for (Object item : (List<?>) cell) {
                    if (!keys.contains(String.valueOf(item).trim())) {
                        throw new RuntimeException("字典项不合法:" + item);
                    }
                }
            } else if (FormFieldType.OPTION_SINGLE.equals(type)) {
                if (!optionKeysByField.computeIfAbsent(column.getId(), k -> optionKeys(column)).contains(String.valueOf(cell).trim())) {
                    throw new RuntimeException("选项不合法:" + cell);
                }
            } else if (FormFieldType.OPTION_MULTI.equals(type)) {
                Set<String> keys = optionKeysByField.computeIfAbsent(column.getId(), k -> optionKeys(column));
                for (Object item : (List<?>) cell) {
                    if (!keys.contains(String.valueOf(item).trim())) {
                        throw new RuntimeException("选项不合法:" + item);
                    }
                }
            } else if (FormFieldType.ID_CARD.equals(type)) {
                if (!org.farm2.form.service.impl.FormIdCardRule.isValid(String.valueOf(cell).trim())) {
                    throw new RuntimeException("身份证号不合法（须为18位且校验位正确）");
                }
            } else if (FormFieldType.isBuiltinOptionType(type)) {
                if (!org.farm2.form.service.impl.FormBuiltinOptions.isValidCode(type, String.valueOf(cell).trim())) {
                    throw new RuntimeException("选项不合法:" + cell);
                }
            } else {
                //文本/多行文本：长度与正则（VALIDLEN/VALIDREG 与标量字段同口径）
                String value = String.valueOf(cell).trim();
                if (column.getValidlen() != null && value.length() > column.getValidlen()) {
                    throw new RuntimeException("内容超过最大长度 " + column.getValidlen());
                }
                if (column.getValidreg() != null && !column.getValidreg().isEmpty()
                        && !Pattern.matches(column.getValidreg(), value)) {
                    throw new RuntimeException("内容不符合校验规则");
                }
            }
        } catch (RuntimeException e) {
            throw new RuntimeException(where + "：" + e.getMessage());
        }
    }

    /**
     * 按字段定义校验并归一化为待入库字符串列表（多值多项）
     */
    private List<String> normalizeAndValidate(FormField field, Object raw) {
        List<String> result = new ArrayList<>();
        String type = field.getFieldtype();
        if (FormFieldType.FILE.equals(type)) {
            List<String> fileids = toStringList(raw);
            for (String fileid : fileids) {
                ResourceFile file = resourceFileServiceImpl.getResourceFileById(fileid, false);
                if (file == null) {
                    throw new RuntimeException("附件不存在:" + fileid);
                }
                result.add(fileid);
            }
        } else if (FormFieldType.DIC_MULTI.equals(type)) {
            Set<String> validKeys = getDicItemKeys(field.getDicid());
            for (String item : toStringList(raw)) {
                if (!validKeys.contains(item)) {
                    throw new RuntimeException("字典项不合法:" + item);
                }
                result.add(item);
            }
        } else if (FormFieldType.DIC_SINGLE.equals(type)) {
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                Set<String> validKeys = getDicItemKeys(field.getDicid());
                if (!validKeys.contains(value)) {
                    throw new RuntimeException("字典项不合法:" + value);
                }
                result.add(value);
            }
        } else if (FormFieldType.OPTION_SINGLE.equals(type)) {
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                if (!optionKeys(field).contains(value)) {
                    throw new RuntimeException("选项不合法:" + value);
                }
                result.add(value);
            }
        } else if (FormFieldType.OPTION_MULTI.equals(type)) {
            for (String item : toStringList(raw)) {
                if (!optionKeys(field).contains(item)) {
                    throw new RuntimeException("选项不合法:" + item);
                }
                result.add(item);
            }
        } else if (FormFieldType.ORG_PICK.equals(type)) {
            //机构选择：单选，值=机构 ID，校验存在且有效
            List<String> orgIds = toStringList(raw);
            String orgid = orgIds.isEmpty() ? "" : orgIds.get(0);
            if (!orgid.isEmpty()) {
                org.farm2.luser.domain.LocalOrg org = localOrgDao.findById(orgid);
                if (org == null || !"1".equals(org.getState())) {
                    throw new RuntimeException("组织机构不存在或已停用:" + orgid);
                }
                result.add(orgid);
            }
        } else if (FormFieldType.NUMBER.equals(type)) {
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                try {
                    result.add(new BigDecimal(value).toPlainString());
                } catch (NumberFormatException e) {
                    throw new RuntimeException("不是合法数字:" + value);
                }
            }
        } else if (FormFieldType.isDateLike(type)) {
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                validateDate(value);
                result.add(value);
            }
        } else if (FormFieldType.TIME.equals(type)) {
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                validateTime(value);
                result.add(value);
            }
        } else if (FormFieldType.ID_CARD.equals(type)) {
            //身份证号：18 位 GB 11643 校验位+真实出生日期；末位 x 统一归一大写 X
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                if (!org.farm2.form.service.impl.FormIdCardRule.isValid(value)) {
                    throw new RuntimeException("「" + field.getName() + "」身份证号不合法（须为18位且校验位正确）");
                }
                if (value.charAt(17) == 'x') {
                    value = value.substring(0, 17) + 'X';
                }
                result.add(value);
            }
        } else if (FormFieldType.isBuiltinOptionType(type)) {
            //性别/学历：内禀固定选项 code
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                if (!org.farm2.form.service.impl.FormBuiltinOptions.isValidCode(type, value)) {
                    throw new RuntimeException("「" + field.getName() + "」选项不合法:" + value);
                }
                result.add(value);
            }
        } else {
            //文本/多行文本
            String value = raw == null ? "" : String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                if (field.getValidlen() != null && value.length() > field.getValidlen()) {
                    throw new RuntimeException("内容超过最大长度 " + field.getValidlen() + ":" + field.getName());
                }
                if (field.getValidreg() != null && !field.getValidreg().isEmpty()
                        && !Pattern.matches(field.getValidreg(), value)) {
                    throw new RuntimeException("内容不符合校验规则:" + field.getName());
                }
                result.add(value);
            }
        }
        //必填校验
        if ("1".equals(field.getIsrequired()) && result.isEmpty()) {
            throw new RuntimeException("必填项不能为空:" + field.getName());
        }
        return result;
    }

    /** 日期：8 位且为真实日历日 */
    private void validateDate(String value) {
        try {
            LocalDate.parse(value, DATE_FMT);
        } catch (Exception e) {
            throw new RuntimeException("不是合法日期(yyyyMMdd):" + value);
        }
    }

    /** 时间（14）校验：LocalTime STRICT 解析 HHmmss（拒绝 249999 等越界） */
    private void validateTime(String value) {
        try {
            java.time.LocalTime.parse(value, TIME_FMT);
        } catch (Exception e) {
            throw new RuntimeException("不是合法时间(HHmmss):" + value);
        }
    }

    /** 内置选项合法项 value 集合（字段 OPTIONS JSON；空配置使任何值不合法） */
    private Set<String> optionKeys(FormField field) {
        String raw = field.getOptions();
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        try {
            List<Map<String, Object>> options = MAPPER.readValue(raw, MAPPER.getTypeFactory()
                    .constructCollectionType(List.class, Map.class));
            Set<String> keys = new HashSet<>();
            for (Map<String, Object> option : options) {
                Object value = option.get("value");
                if (value != null) {
                    keys.add(String.valueOf(value));
                }
            }
            return keys;
        } catch (Exception e) {
            return Set.of();
        }
    }

    /** 字典合法项 KEYID 集合（先按 dicid=字典实体 KEYID 找实体，再取其字典项） */
    private Set<String> getDicItemKeys(String dicid) {
        DicEntity entity = dicEntityServiceImpl.getDicEntityByKeyId(dicid);
        if (entity == null) {
            throw new RuntimeException("字典不存在:" + dicid);
        }
        Set<String> keys = new HashSet<>();
        for (DicType item : dicTypeServiceImpl.getDicTypes(DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                .setCount(false).setPageSizeAll())) {
            keys.add(item.getKeyid());
        }
        return keys;
    }

    /** 附件字段：按值行查注册行再取文件元数据 */
    private List<ProfileFileNodeDto> resolveFiles(List<HrEmpProfileValue> rows) {
        List<ProfileFileNodeDto> files = new ArrayList<>();
        if (rows.isEmpty()) {
            return files;
        }
        Set<String> valueIds = new HashSet<>();
        for (HrEmpProfileValue row : rows) {
            valueIds.add(row.getId());
        }
        List<ResourceFileRegiste> registeRows = resourceFileRegisteDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("TYPE", Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE.name(), "="))
                        .addRule(new WhereInRule("APPID", valueIds))
                        .setCount(false).setPageSizeAll())
                .getData(ResourceFileRegiste.class);
        for (ResourceFileRegiste registe : registeRows) {
            ResourceFile file = resourceFileServiceImpl.getResourceFileById(registe.getFileid(), false);
            if (file != null && "1".equals(file.getState())) {
                ProfileFileNodeDto node = new ProfileFileNodeDto();
                node.setId(file.getId());
                node.setTitle(file.getTitle());
                node.setFilename(file.getFilename());
                node.setExname(file.getExname());
                node.setFilesize(file.getFilesize());
                files.add(node);
            }
        }
        return files;
    }

    /** raw 转字符串列表（数组/集合展开；标量包一层），空值返回空列表 */
    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object raw) {
        List<String> list = new ArrayList<>();
        if (raw == null) {
            return list;
        }
        Iterable<Object> iterable = raw.getClass().isArray()
                ? List.of((Object[]) raw)
                : (raw instanceof Iterable ? (Iterable<Object>) raw : null);
        if (iterable != null) {
            for (Object item : iterable) {
                String value = String.valueOf(item).trim();
                if (!value.isEmpty()) {
                    list.add(value);
                }
            }
        } else {
            String value = String.valueOf(raw).trim();
            if (!value.isEmpty()) {
                list.add(value);
            }
        }
        return list;
    }

    /** 取员工档案绑定表单（HR_EMP_PROFILE）的当前发布版本行 */
    private FormVersion getPublishedTemplate() {
        FormDefine define = formDefineServiceImpl.getByKey(PROFILE_FORM_KEY);
        if (define == null) {
            return null;
        }
        return formVersionServiceImpl.getPublishedRow(define.getId());
    }

    private ProfileFieldViewDto toFieldDefinition(FormField field) {
        ProfileFieldViewDto dto = new ProfileFieldViewDto();
        dto.setFieldkey(field.getFieldkey());
        dto.setName(field.getName());
        dto.setFieldtype(field.getFieldtype());
        dto.setIsrequired(field.getIsrequired());
        dto.setReadonly(field.getReadonly());
        dto.setContent(field.getContent());
        dto.setSpan(field.getSpan());
        dto.setSortcode(field.getSortcode());
        dto.setDicid(field.getDicid());
        dto.setValidreg(field.getValidreg());
        dto.setValidlen(field.getValidlen());
        dto.setOptions(field.getOptions());
        dto.setExnames(field.getExnames());
        return dto;
    }
}
