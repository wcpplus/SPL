package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：按档案字段查人（hr_emp_profile_query）。
 *
 * <p><b>类型分派</b>（方案 §4.2 硬约束）：
 * 枚举型（内禀 18/19/21、选项 11/12、字典 5/6）等值全员可用（值归一化：中文 label 反查 code）；
 * 文本型（1/2/16/17）LIKE 查询<b>仅 PORTAL_HR</b>（防逐位收缩探测预言机）；
 * 日期型（4/20）支持等值与区间（value_to）；数字型（3）<b>区间禁用</b>
 * （findUserKeysByProfileRange 是字符串比较，非定长数字会 "100"&lt;"20" 静默出错）；
 * 未列出类型（7/8/9/10/13/14/15）一律拒绝。计数与名单都经三档视野过滤。
 */
public class HrEmpProfileQueryTool implements AiAgentTool {

    /** 文本型（仅 PORTAL_HR 可 LIKE 查询） */
    private static final Set<String> TEXT_TYPES = Set.of(
            FormFieldType.TEXT, FormFieldType.TEXTAREA, FormFieldType.LOGIN_NAME, FormFieldType.ID_CARD);
    /** 枚举型（等值，label→code 归一化） */
    private static final Set<String> ENUM_TYPES = Set.of(
            FormFieldType.DIC_SINGLE, FormFieldType.DIC_MULTI,
            FormFieldType.OPTION_SINGLE, FormFieldType.OPTION_MULTI,
            FormFieldType.GENDER, FormFieldType.EDUCATION, FormFieldType.NATIVE_PLACE);

    private final HrEmpRosterServiceInter rosterService;
    private final HrEmpProfileValueDao profileValueDao;
    private final LocalUserServiceInter localUserService;
    private final HrAgentPermissionService permissionService;

    public HrEmpProfileQueryTool(HrEmpRosterServiceInter rosterService,
                                 HrEmpProfileValueDao profileValueDao,
                                 LocalUserServiceInter localUserService,
                                 HrAgentPermissionService permissionService) {
        this.rosterService = rosterService;
        this.profileValueDao = profileValueDao;
        this.localUserService = localUserService;
        this.permissionService = permissionService;
    }

    @Override
    public String name() {
        return "hr_emp_profile_query";
    }

    @Override
    public String displayName() {
        return "档案条件查询";
    }

    @Override
    public String description() {
        return "按档案字段条件查人：某字段等于某值（或在某区间）的员工有多少、是谁。"
                + "当用户询问硕士学历有多少人、籍贯山东的有哪些人、生日在某月的人时使用。"
                + "参数 field：字段名称（如 学历/籍贯/生日，可用 hr_profile_fields_list 查字段清单）；"
                + "value：匹配值，枚举字段可填中文选项名（如 硕士研究生）；"
                + "value_to：区间右端（可选，仅日期字段支持）。"
                + "结果按调用方职务范围过滤；文本类字段模糊查询仅 HR 可用。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"field\":{\"type\":\"string\",\"description\":\"字段名称或标识\"},"
                + "\"value\":{\"type\":\"string\",\"description\":\"匹配值（枚举字段可填中文选项名；日期填 yyyyMMdd 或 YYYY-MM-DD）\"},"
                + "\"value_to\":{\"type\":\"string\",\"description\":\"区间右端（可选，仅日期字段支持）\"}"
                + "},\"required\":[\"field\",\"value\"]}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        String fieldName = HrAgentToolSupport.argString(argsJson, "field");
        String value = HrAgentToolSupport.argString(argsJson, "value");
        String valueTo = HrAgentToolSupport.argString(argsJson, "value_to");
        if (StringUtils.isBlank(fieldName)) {
            return "请提供要查询的字段名称（参数 field）。可用 hr_profile_fields_list 查看档案模板字段清单。";
        }
        List<RosterProfileFieldsDto.Item> candidates =
                findFieldCandidates(rosterService.getProfileFields(), fieldName);
        if (candidates.isEmpty()) {
            return "档案模板中没有名为「" + fieldName + "」的字段。"
                    + "可用 hr_profile_fields_list 查看字段清单后重试。";
        }
        if (candidates.size() > 1) {
            List<String> names = new ArrayList<>();
            for (RosterProfileFieldsDto.Item c : candidates) {
                names.add(c.getName() + "（标识 " + c.getFieldkey() + "）");
            }
            return "字段名「" + fieldName + "」匹配到多个字段：" + String.join("、", names)
                    + "。请用完整字段名称或标识重试。";
        }
        RosterProfileFieldsDto.Item item = candidates.get(0);
        if (StringUtils.isBlank(value)) {
            return "请提供字段「" + item.getName() + "」的匹配值（参数 value）。";
        }
        String type = item.getFieldtype();
        List<String> keys;
        if (ENUM_TYPES.contains(type)) {
            String code = normalizeEnumValue(item, value);
            if (code == null) {
                return "值「" + value + "」不是字段「" + item.getName() + "」的合法选项，可选："
                        + enumLabels(item) + "。";
            }
            keys = profileValueDao.findUserKeysByProfileValues(item.getFieldkey(), List.of(code));
        } else if (TEXT_TYPES.contains(type)) {
            if (!scope.portalHr()) {
                return "字段「" + item.getName() + "」是文本类字段，模糊查询仅 HR 可用"
                        + "（防逐字收缩探测）；请换用枚举型字段条件，或由 HR 查询。";
            }
            keys = profileValueDao.findUserKeysByProfileText(item.getFieldkey(), value);
        } else if (FormFieldType.NUMBER.equals(type)) {
            if (StringUtils.isNotBlank(valueTo)) {
                return "数字字段「" + item.getName() + "」不支持区间查询"
                        + "（值按字符串存储，区间比较不可靠），请改用等值。";
            }
            keys = profileValueDao.findUserKeysByProfileValues(item.getFieldkey(), List.of(value));
        } else if (FormFieldType.isDateLike(type)) {
            // 生日（20）对非 PORTAL_HR 禁用精确/区间查询（审查 M2：yyyyMMdd 定长串的等值/区间
            // 是精确预言机——配合打码身份证（前3+后4）二分约 15 次即可还原完整生日，剩 3 位可爆破，
            // "生日只出 M月d日"约束被侧信道破功；PORTAL_HR 在员工管理 UI 本就可看全量档案，不受此限）
            if (FormFieldType.BIRTHDAY.equals(type) && !scope.portalHr()) {
                return "生日字段不支持精确或区间查询。可改用 hr_birthday_upcoming "
                        + "查询近期生日名单（仅显示月日）。";
            }
            String from = normalizeDate(value);
            String to = normalizeDate(valueTo);
            if (from == null || (StringUtils.isNotBlank(valueTo) && to == null)) {
                return "日期字段「" + item.getName() + "」的值需为 yyyyMMdd 或 YYYY-MM-DD 格式（收到："
                        + value + (valueTo == null ? "" : " ~ " + valueTo) + "）。";
            }
            keys = to == null
                    ? profileValueDao.findUserKeysByProfileValues(item.getFieldkey(), List.of(from))
                    : profileValueDao.findUserKeysByProfileRange(item.getFieldkey(), from, to);
        } else {
            return "字段「" + item.getName() + "」的类型（" + HrAgentToolSupport.typeName(type)
                    + "）不支持查询。可查询：文本（仅HR）、数字、日期、字典、选项、性别、学历、籍贯、生日。";
        }
        return render(item.getName(), keys == null ? List.of() : keys, scope);
    }

    /** 字段定位（单值兼容出口）：唯一候选返回该项，零候选/多候选歧义返回 null */
    static RosterProfileFieldsDto.Item findField(RosterProfileFieldsDto dto, String name) {
        List<RosterProfileFieldsDto.Item> candidates = findFieldCandidates(dto, name);
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    /**
     * 字段候选定位：名称精确或 fieldkey 精确（忽略大小写）短路返回单候选；
     * 否则按"名称包含"模糊兜底（联调实踩：模型会把类型名"学历"当字段名传——
     * 唯一命中放行，多候选由调用方报歧义清单，不放行防错配）。
     */
    static List<RosterProfileFieldsDto.Item> findFieldCandidates(RosterProfileFieldsDto dto, String name) {
        List<RosterProfileFieldsDto.Item> result = new ArrayList<>();
        if (dto == null || dto.getFields() == null || name == null) {
            return result;
        }
        for (RosterProfileFieldsDto.Item item : dto.getFields()) {
            if (name.equals(item.getName()) || name.equalsIgnoreCase(item.getFieldkey())) {
                result.add(item);
                return result;
            }
        }
        for (RosterProfileFieldsDto.Item item : dto.getFields()) {
            if (item.getName() != null && item.getName().contains(name)) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 值归一化（枚举型）：中文 label → code/keyid 反查（选项 OPTIONS/内禀/字典三路）；
     * 直接给的 code/keyid 原样放行；皆不命中返回 null。
     */
    static String normalizeEnumValue(RosterProfileFieldsDto.Item item, String value) {
        if (item.getOptions() != null) {
            for (RosterProfileFieldsDto.Option o : item.getOptions()) {
                if (value.equals(o.getValue()) || value.equals(o.getLabel())) {
                    return o.getValue();
                }
            }
        }
        if (item.getDicItems() != null) {
            for (RosterProfileFieldsDto.DicItem d : item.getDicItems()) {
                if (value.equals(d.getKeyid()) || value.equals(d.getName())) {
                    return d.getKeyid();
                }
            }
        }
        return null;
    }

    /** 可选 label 清单（指引文案用，超 10 项截断） */
    private static String enumLabels(RosterProfileFieldsDto.Item item) {
        List<String> labels = new ArrayList<>();
        if (item.getOptions() != null) {
            item.getOptions().forEach(o -> labels.add(o.getLabel()));
        }
        if (item.getDicItems() != null) {
            item.getDicItems().forEach(d -> labels.add(d.getName()));
        }
        if (labels.size() > 10) {
            return String.join("、", labels.subList(0, 10)) + " 等 " + labels.size() + " 项";
        }
        return String.join("、", labels);
    }

    /** 日期归一：YYYY-MM-DD / yyyy/M/d / yyyyMMdd → yyyyMMdd；非法返回 null */
    static String normalizeDate(String raw) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        return digits.matches("^\\d{8}$") ? digits : null;
    }

    private String render(String fieldLabel, List<String> keys,
                          HrAgentPermissionService.AgentHrScope scope) {
        HrAgentPermissionService.FilterResult fr = permissionService.filterWithSuppressed(scope, keys);
        Set<String> visible = fr.visibleUserkeys();
        StringBuilder sb = new StringBuilder();
        sb.append("档案字段「").append(fieldLabel).append("」条件命中 ").append(visible.size()).append(" 人");
        if (!visible.isEmpty()) {
            List<String> names = new ArrayList<>();
            int shown = 0;
            for (String key : visible) {
                if (shown >= HrAgentToolSupport.LIST_LIMIT) {
                    break;
                }
                names.add(empName(key));
                shown++;
            }
            sb.append("：").append(String.join("、", names));
            if (visible.size() > shown) {
                sb.append(" 等（仅列前 ").append(shown).append(" 人）");
            }
        }
        sb.append("。").append(HrAgentToolSupport.suppressedNote(scope, fr.suppressedCount()))
                .append("（视野：").append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }

    private String empName(String userkey) {
        LocalUser user = localUserService.getLocalUserByLoginName(userkey, true);
        return user == null || user.getName() == null || user.getName().isBlank()
                ? userkey : user.getName();
    }
}
