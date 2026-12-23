package org.farm2.flow.engine;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 节点表单的服务端重校验（M4.2）：不信任任何前端提交。
 *
 * <p>规则：必填、类型（数字/日期/字典单选/字典多选）、长度（VALIDLEN）、
 * 正则（VALIDREG）；明细分组逐行校验；静态文本(8)无值不校验。
 *
 * @author SPL
 */
@Component
public class FlowFormValidator {

    private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER =
            new com.fasterxml.jackson.databind.ObjectMapper();

    private final DicEntityServiceInter dicEntityService;
    private final DicTypeServiceInter dicTypeService;
    private final ResourceFileServiceInter resourceFileService;
    private final org.farm2.base.parameter.FarmParameterInter farmParameter;
    private final org.farm2.luser.dao.LocalOrgDao localOrgDao;
    private final org.farm2.luser.service.LocalUserServiceInter localUserService;

    @Autowired
    public FlowFormValidator(DicEntityServiceInter dicEntityService,
                             DicTypeServiceInter dicTypeService,
                             ResourceFileServiceInter resourceFileService,
                             org.farm2.base.parameter.FarmParameterInter farmParameter,
                             org.farm2.luser.dao.LocalOrgDao localOrgDao,
                             org.farm2.luser.service.LocalUserServiceInter localUserService) {
        this.dicEntityService = dicEntityService;
        this.dicTypeService = dicTypeService;
        this.resourceFileService = resourceFileService;
        this.farmParameter = farmParameter;
        this.localOrgDao = localOrgDao;
        this.localUserService = localUserService;
    }

    /**
     * 校验整树。
     *
     * @param editableOnly true=仅校验可编辑字段（办理提交：字段/组只读一律跳过，防篡改覆盖）；
     *                     false=发起提交，校验全部非静态字段
     * @return 错误信息列表（空列表=通过）
     */
    public List<String> validate(FormTreeDto tree, Map<String, Object> data, boolean editableOnly) {
        List<String> errors = new ArrayList<>();
        if (tree == null || tree.getGroups() == null) {
            errors.add("表单定义不存在");
            return errors;
        }
        //同一表单内字典按 dicid 缓存合法项
        Map<String, Set<String>> dictCache = new HashMap<>();
        for (FormGroupNodeDto group : tree.getGroups()) {
            boolean detail = "2".equals(group.getGtype());
            boolean groupReadonly = "1".equals(group.getGreadonly());
            if (detail) {
                validateDetail(group, data, editableOnly, groupReadonly, dictCache, errors);
            } else {
                for (FormFieldNodeDto field : fieldsOf(group)) {
                    if (skipField(field, editableOnly, groupReadonly)) {
                        continue;
                    }
                    checkField(field, data.get(field.getFieldkey()), errors, dictCache, null);
                }
            }
        }
        return errors;
    }

    /** 明细：值须为行数组，逐行校验；必填（至少一行）按明细字段必填口径处理组必填 */
    @SuppressWarnings("unchecked")
    private void validateDetail(FormGroupNodeDto group, Map<String, Object> data,
                                boolean editableOnly, boolean groupReadonly,
                                Map<String, Set<String>> dictCache, List<String> errors) {
        Object value = data.get(group.getGroupkey());
        if (value == null) {
            return;
        }
        if (!(value instanceof List<?>)) {
            errors.add("「" + group.getName() + "」数据格式不合法");
            return;
        }
        List<?> rows = (List<?>) value;
        int rowIndex = 1;
        for (Object rowObj : rows) {
            if (!(rowObj instanceof Map)) {
                errors.add("「" + group.getName() + "」第 " + rowIndex + " 行数据不合法");
                rowIndex++;
                continue;
            }
            Map<String, Object> row = (Map<String, Object>) rowObj;
            for (FormFieldNodeDto field : fieldsOf(group)) {
                if (skipField(field, editableOnly, groupReadonly)) {
                    continue;
                }
                checkField(field, row.get(field.getFieldkey()),
                        errors, dictCache, "「" + group.getName() + "」第 " + rowIndex + " 行：");
            }
            rowIndex++;
        }
    }

    private void checkField(FormFieldNodeDto field, Object value, List<String> errors,
                            Map<String, Set<String>> dictCache, String prefix) {
        String name = prefix == null ? "「" + field.getName() + "」" : prefix + "「" + field.getName() + "」";
        boolean empty = isEmpty(value);

        if ("1".equals(field.getIsrequired()) && empty) {
            errors.add(name + "不能为空");
            return;//空值不再做后续校验
        }
        if (empty) {
            return;
        }

        switch (field.getFieldtype()) {
            case "3" -> {
                if (!(value instanceof Number) && !isNumber(value.toString())) {
                    errors.add(name + "必须为数字");
                }
            }
            case "4", "20" -> {
                //日期/生日：yyyyMMdd 真实日历日
                if (!isDate(value.toString())) {
                    errors.add(name + "日期格式不合法（YYYYMMDD）");
                }
            }
            case "14" -> {
                if (!isTime6(value.toString())) {
                    errors.add(name + "时间格式不合法（HHmmss）");
                }
            }
            case "5" -> {
                if (!(value instanceof String)
                        || !dictKeys(field, dictCache).contains(value)) {
                    errors.add(name + "选项不合法");
                }
            }
            case "6" -> {
                if (!(value instanceof List<?> list)
                        || !dictKeys(field, dictCache).containsAll(
                                list.stream().map(Object::toString).toList())) {
                    errors.add(name + "包含不合法选项");
                }
            }
            case "15" -> {
                //机构选择：值=机构 ID，复核机构存在且有效（防绕过页面）
                if (!(value instanceof String orgid) || !isValidOrg(orgid)) {
                    errors.add(name + "选择的组织机构不存在或已停用");
                }
            }
            case "16" -> {
                //登录名：提交前同步验重。farm2_local_user 命中即占用（不分 STATE，禁用预建号也算）；
                //体验层预检，并发同名最终由 HR_USER_CREATE 动作 + LOGINNAME 唯一索引兜底
                if (!(value instanceof String loginName)) {
                    errors.add(name + "登录名数据不合法");
                } else if (localUserService.getLocalUserByLoginName(loginName.trim()) != null) {
                    errors.add(name + "已被占用");
                }
            }
            case "17" -> {
                //身份证号：18 位 GB 11643 校验位 + 出生日期真实日历
                if (!(value instanceof String idCard)
                        || !org.farm2.form.service.impl.FormIdCardRule.isValid(idCard.trim())) {
                    errors.add(name + "身份证号不合法（须为18位且校验位正确）");
                }
            }
            case "18", "19", "21" -> {
                //性别/学历/籍贯：内禀固定选项 code（防绕过页面提交非清单值）
                if (!(value instanceof String code)
                        || !org.farm2.form.service.impl.FormBuiltinOptions.isValidCode(field.getFieldtype(), code.trim())) {
                    errors.add(name + "选项不合法");
                }
            }
            case "11" -> {
                if (!(value instanceof String)
                        || !optionKeys(field).contains(value)) {
                    errors.add(name + "选项不合法");
                }
            }
            case "12" -> {
                if (!(value instanceof List<?> list)
                        || !optionKeys(field).containsAll(
                                list.stream().map(Object::toString).toList())) {
                    errors.add(name + "包含不合法选项");
                }
            }
            case "7" -> {
                //附件：值=文件 id 列表；逐文件复核存在性与字段扩展名白名单（防绕过页面）
                if (!(value instanceof List<?> files)) {
                    errors.add(name + "附件数据不合法");
                } else {
                    Set<String> allowed = allowedExnames(field);
                    for (Object fid : files) {
                        if (fid == null || fid.toString().isBlank()) {
                            continue;
                        }
                        ResourceFile rf = resourceFileService
                                .getResourceFileById(fid.toString(), true);
                        String exname = rf == null || rf.getExname() == null
                                ? "" : rf.getExname().toLowerCase();
                        if (rf == null) {
                            errors.add(name + "包含不存在的附件：" + fid);
                        } else if (!allowed.contains(exname)) {
                            errors.add(name + "包含不允许的附件类型（." + exname
                                    + "）：" + rf.getTitle());
                        }
                    }
                }
            }
            default -> {
                //文本类走长度/正则
            }
        }

        String text = value instanceof String s ? s : String.valueOf(value);
        if (field.getValidlen() != null && text.length() > field.getValidlen()) {
            errors.add(name + "长度不能超过 " + field.getValidlen());
        }
        if (field.getValidreg() != null && !field.getValidreg().isBlank()) {
            try {
                if (!Pattern.compile(field.getValidreg()).matcher(text).matches()) {
                    errors.add(name + "格式不正确");
                }
            } catch (Exception e) {
                errors.add(name + "校验规则配置错误");
            }
        }
    }

    /**
     * 字典合法项（按字段 DICID=字典实体 KEYID）：先按 KEYID 定位字典实体，再取其下字典项 KEYID 集合。
     * 口径与 HR 档案校验（HrEmpProfileServiceImpl#getDicItemKeys）、前端字典下拉（/api/dictype/dicTypes）
     * 一致；字典项不带 STATE 过滤——与下拉可见项严格对齐，避免"看得到、选了却判非法"。
     * 实体缺失/无字典项使任何值不合法。
     */
    private Set<String> dictKeys(FormFieldNodeDto field, Map<String, Set<String>> cache) {
        return cache.computeIfAbsent(field.getDicid(), dicid -> {
            if (dicid == null || dicid.isBlank()) {
                return Set.of();
            }
            DicEntity entity = dicEntityService.getDicEntityByKeyId(dicid);
            if (entity == null) {
                return Set.of();
            }
            return dicTypeService.getDicTypes(org.farm2.tools.db.DataQuery.getInstance()
                            .addRule(new org.farm2.tools.db.commons.DBRule("ENTITYID", entity.getId(), "="))
                            .setCount(false).setPageSizeAll())
                    .stream()
                    .map(DicType::getKeyid)
                    .collect(Collectors.toSet());
        });
    }

    /** 附件字段允许的扩展名集合：字段 EXNAMES 非空用字段白名单，空则沿用全局白名单 */
    private Set<String> allowedExnames(FormFieldNodeDto field) {
        Set<String> allowed = new java.util.HashSet<>();
        String raw = field.getExnames();
        if (raw != null && !raw.isBlank()) {
            for (String s : raw.split(",")) {
                if (!s.isBlank()) {
                    allowed.add(s.trim().toLowerCase());
                }
            }
            return allowed;
        }
        //全局参数元素统一小写（与上传校验、文件实际扩展名牌径对齐，防参数含大写项误拦）
        allowed.addAll(farmParameter.getStringListParameter("farm2.config.file.exnames").stream()
                .map(s -> s.trim().toLowerCase()).toList());
        return allowed;
    }

    /** 内置选项合法项（字段 OPTIONS JSON 的value 集合；空配置使任何值不合法） */
    private Set<String> optionKeys(FormFieldNodeDto field) {
        String raw = field.getOptions();
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        try {
            List<Map<String, Object>> options = MAPPER.readValue(raw, MAPPER.getTypeFactory()
                    .constructCollectionType(List.class, Map.class));
            return options.stream()
                    .map(m -> String.valueOf(m.get("value")))
                    .collect(Collectors.toSet());
        } catch (Exception e) {
            return Set.of();
        }
    }

    /** 静态文本跳过；editableOnly 时字段只读或组只读也跳过 */
    private boolean skipField(FormFieldNodeDto field, boolean editableOnly, boolean groupReadonly) {
        if ("8".equals(field.getFieldtype()) || "13".equals(field.getFieldtype())) {
            return true;
        }
        return editableOnly && ("1".equals(field.getReadonly()) || groupReadonly);
    }

    private List<FormFieldNodeDto> fieldsOf(FormGroupNodeDto group) {
        return group.getFields() == null ? List.of() : group.getFields();
    }

    private boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String s) {
            return s.isBlank();
        }
        if (value instanceof List<?> list) {
            return list.isEmpty();
        }
        return false;
    }

    private boolean isNumber(String text) {
        try {
            Double.parseDouble(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** 机构 ID 有效：存在且 STATE=1 */
    private boolean isValidOrg(String orgid) {
        if (orgid == null || orgid.isBlank()) {
            return false;
        }
        org.farm2.luser.domain.LocalOrg org = localOrgDao.findById(orgid.trim());
        return org != null && "1".equals(org.getState());
    }

    /** 6 位数字 HHmmss，时分秒各自有效（严格，拒绝 236060 等） */
    private boolean isTime6(String text) {
        if (!text.matches("^\\d{6}$")) {
            return false;
        }
        int hour = Integer.parseInt(text.substring(0, 2));
        int minute = Integer.parseInt(text.substring(2, 4));
        int second = Integer.parseInt(text.substring(4, 6));
        return hour <= 23 && minute <= 59 && second <= 59;
    }

    /** 8 位数字 + 真实日历日期（严格，拒绝 20260231） */
    private boolean isDate(String text) {
        if (!text.matches("^\\d{8}$")) {
            return false;
        }
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
            sdf.setLenient(false);
            sdf.parse(text);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
