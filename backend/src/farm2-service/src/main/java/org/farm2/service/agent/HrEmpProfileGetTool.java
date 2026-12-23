package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.dto.profile.ProfileFieldViewDto;
import org.farm2.hr.dto.profile.ProfileGroupViewDto;
import org.farm2.hr.dto.profile.ProfileValueNodeDto;
import org.farm2.hr.dto.profile.ProfileViewDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：员工档案详情（hr_emp_profile_get）。
 *
 * <p><b>唯一返回敏感字段的工具</b>：fieldtype 17 身份证经 {@link HrAgentMasking} 打码、
 * contacts 联系方式整段不进返回集（脱敏拍板单点）；明细组（gtype=2）本期不支持
 * （值按 GROUPKEY 整组存 JSON，直出撞截断护栏——如实告知，登记为偏差项）。
 * person 姓名/登录名 → userkey 必须先过视野校验；重名返回全部可见同名者让模型请用户明确。
 */
public class HrEmpProfileGetTool implements AiAgentTool {

    private final HrEmpProfileServiceInter profileService;
    private final HrEmpRosterServiceInter rosterService;
    private final LocalUserServiceInter localUserService;
    private final HrAgentPermissionService permissionService;

    public HrEmpProfileGetTool(HrEmpProfileServiceInter profileService,
                               HrEmpRosterServiceInter rosterService,
                               LocalUserServiceInter localUserService,
                               HrAgentPermissionService permissionService) {
        this.profileService = profileService;
        this.rosterService = rosterService;
        this.localUserService = localUserService;
        this.permissionService = permissionService;
    }

    @Override
    public String name() {
        return "hr_emp_profile_get";
    }

    @Override
    public String displayName() {
        return "员工档案详情";
    }

    @Override
    public String description() {
        return "查看某位员工的档案详情（按当前档案模板的全部标量字段，或指定字段）。"
                + "当用户询问某人的档案信息（如学历、籍贯、生日、入职相关信息）时使用。"
                + "参数 person：员工姓名或登录名（必填）；fields：只看指定字段名，逗号分隔（可选）。"
                + "身份证号已打码、联系方式不提供、明细分组（如教育经历多行表）暂不支持；"
                + "只能查看您可见范围内的人员。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"person\":{\"type\":\"string\",\"description\":\"员工姓名或登录名\"},"
                + "\"fields\":{\"type\":\"string\",\"description\":\"只看指定字段名，逗号分隔（可选）\"}"
                + "},\"required\":[\"person\"]}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        String person = HrAgentToolSupport.argString(argsJson, "person");
        if (StringUtils.isBlank(person)) {
            return "请提供要查询的员工姓名或登录名（参数 person）。";
        }
        Set<String> fieldsFilter = parseFieldsFilter(HrAgentToolSupport.argString(argsJson, "fields"));
        // 人→userkey：登录名精确 + 姓名精确
        Map<String, String> candidates = findCandidates(person);
        if (candidates.isEmpty()) {
            return "未找到名为「" + person + "」的员工。";
        }
        Set<String> visible = permissionService.filterVisibleUserkeys(scope, candidates.keySet());
        if (visible.isEmpty()) {
            return "未找到名为「" + person + "」的员工，或该员工超出您的可见范围。";
        }
        if (visible.size() > 1) {
            List<String> lines = new ArrayList<>();
            for (String key : visible) {
                lines.add(candidates.get(key) + "（登录名 " + key + "）");
            }
            return "找到 " + visible.size() + " 位名为「" + person + "」的可见员工："
                    + String.join("；", lines) + "。请改用登录名或补充说明后重试。";
        }
        String userkey = visible.iterator().next();
        ProfileViewDto profile = profileService.getProfile(userkey);
        Map<String, Map<String, String>> labelMaps = buildLabelMaps(rosterService.getProfileFields());
        return render(candidates.get(userkey), profile, labelMaps, fieldsFilter, scope);
    }

    /** fields 参数解析：逗号分隔字段名/标识，空白→null（=全部字段） */
    static Set<String> parseFieldsFilter(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        Set<String> filter = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            if (StringUtils.isNotBlank(part)) {
                filter.add(part.trim());
            }
        }
        return filter.isEmpty() ? null : filter;
    }

    /** 候选员工（userkey→姓名）：登录名精确优先，否则姓名精确匹配 */
    private Map<String, String> findCandidates(String person) {
        Map<String, String> candidates = new LinkedHashMap<>();
        LocalUser byLoginname = localUserService.getLocalUserByLoginName(person, true);
        if (byLoginname != null) {
            candidates.put(byLoginname.getLoginname(), displayName(byLoginname));
            return candidates;
        }
        // LocalUserDao.queryData 带机构表 join（B 表同有 NAME 列）：字段必须带 A. 前缀防列名歧义
        //（联调实踩：裸 NAME 触发 MySQL 1052 ambiguous → DataIntegrityViolationException）
        List<LocalUser> byName = localUserService.getLocalUsers(DataQuery.getInstance()
                .addRule(new DBRule("A.NAME", person, "=")).setCount(false).setPageSizeAll());
        for (LocalUser user : byName) {
            candidates.put(user.getLoginname(), displayName(user));
        }
        return candidates;
    }

    private static String displayName(LocalUser user) {
        return StringUtils.isBlank(user.getName()) ? user.getLoginname() : user.getName();
    }

    /** fieldkey → (code/keyid → label) 翻译表（内禀选项/OPTIONS/字典三路同源 getProfileFields 装配） */
    static Map<String, Map<String, String>> buildLabelMaps(RosterProfileFieldsDto fieldsDto) {
        Map<String, Map<String, String>> maps = new HashMap<>();
        if (fieldsDto == null || fieldsDto.getFields() == null) {
            return maps;
        }
        for (RosterProfileFieldsDto.Item item : fieldsDto.getFields()) {
            Map<String, String> labels = new HashMap<>();
            if (item.getOptions() != null) {
                for (RosterProfileFieldsDto.Option o : item.getOptions()) {
                    labels.put(o.getValue(), o.getLabel());
                }
            }
            if (item.getDicItems() != null) {
                for (RosterProfileFieldsDto.DicItem d : item.getDicItems()) {
                    labels.put(d.getKeyid(), d.getName());
                }
            }
            if (!labels.isEmpty()) {
                maps.put(item.getFieldkey(), labels);
            }
        }
        return maps;
    }

    /**
     * 单字段展示值：多值合并 → code 翻译 label → 身份证打码。
     * 多选（12/6）值=逗号串，逐段翻译。
     */
    static String valueDisplay(ProfileFieldViewDto field, Map<String, String> labels) {
        List<String> parts = new ArrayList<>();
        if (field.getValues() != null) {
            for (ProfileValueNodeDto node : field.getValues()) {
                if (node.getValue() == null || node.getValue().isBlank()) {
                    continue;
                }
                String raw = node.getValue();
                if (labels != null) {
                    List<String> translated = new ArrayList<>();
                    for (String part : raw.split(",")) {
                        String code = part.trim();
                        translated.add(labels.getOrDefault(code, code));
                    }
                    raw = String.join("、", translated);
                }
                parts.add(raw);
            }
        }
        String display = String.join("、", parts);
        if (FormFieldType.ID_CARD.equals(field.getFieldtype()) && !display.isEmpty()) {
            display = HrAgentMasking.maskIdCard(display);
        } else if (FormFieldType.BIRTHDAY.equals(field.getFieldtype()) && display.matches("^\\d{8}$")) {
            // 生日与打码身份证同屏时，完整 8 位生日会把打码变成可爆破（18-3-4-8=剩 3 位）——
            // 与生日工具同规：只出 M月d日（联调实证补充，方案 §2.1 打码规则的延伸）
            display = HrBirthdayUpcomingTool.toMonthDay(display);
        }
        return display;
    }

    private static String render(String empName, ProfileViewDto profile,
                                 Map<String, Map<String, String>> labelMaps,
                                 Set<String> fieldsFilter,
                                 HrAgentPermissionService.AgentHrScope scope) {
        StringBuilder sb = new StringBuilder();
        sb.append("员工「").append(empName).append("」的档案");
        if (profile == null || profile.getGroups() == null) {
            sb.append("：当前无发布中的档案模板。");
            return sb.toString();
        }
        List<String> sections = new ArrayList<>();
        List<String> matchedFilterNames = new java.util.ArrayList<>();
        for (ProfileGroupViewDto group : profile.getGroups()) {
            if ("2".equals(group.getGtype())) {
                sections.add("【" + group.getName() + "】明细分组暂不支持查看（如需要请到员工管理页面查看）");
                continue;
            }
            List<String> lines = new ArrayList<>();
            for (ProfileFieldViewDto field : group.getFields()) {
                if (fieldsFilter != null && !fieldsFilter.contains(field.getName())
                        && !fieldsFilter.contains(field.getFieldkey())) {
                    continue;
                }
                if (FormFieldType.STATIC_TEXT.equals(field.getFieldtype())
                        || FormFieldType.USER_DETAIL.equals(field.getFieldtype())) {
                    continue; // 静态文本/详情按钮无档案值（不计入 fields 命中，提示才准确）
                }
                matchedFilterNames.add(field.getName());
                if (FormFieldType.FILE.equals(field.getFieldtype())) {
                    lines.add(field.getName() + "：（附件字段，内容不提供）");
                    continue;
                }
                String display = valueDisplay(field, labelMaps.get(field.getFieldkey()));
                if (!display.isEmpty()) {
                    lines.add(field.getName() + "：" + display);
                }
            }
            if (!lines.isEmpty()) {
                sections.add("【" + group.getName() + "】" + String.join("；", lines));
            }
        }
        if (fieldsFilter != null && matchedFilterNames.isEmpty()) {
            sb.append("：未找到名为 ").append(String.join("/", fieldsFilter))
                    .append(" 的字段。可用 hr_profile_fields_list 查看档案模板字段清单。");
            return sb.toString();
        }
        if (sections.isEmpty()) {
            sb.append("：档案各字段均未填写。");
        } else {
            sb.append("：\n").append(String.join("\n", sections));
        }
        sb.append("\n（口径：身份证号已打码、联系方式不提供；视野：")
                .append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }
}
