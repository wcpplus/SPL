package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.service.impl.HrEmpBirthdaySource;
import org.farm2.hr.timer.HrEmpBirthdayCalendar;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：近期生日名单（hr_birthday_upcoming）。
 *
 * <p>生日来源与提醒扫描器同一共享件 {@link HrEmpBirthdaySource}（20 生日字段优先、
 * 17 身份证派生回退、明细组排除）；执行顺序=取全量值行 → 视野过滤 → 逐人算
 * daysToNextBirthday 排序输出。<b>生日只输出 M月d日</b>（不输出完整 yyyyMMdd——
 * 身份证打码前 3+后 4 若再配完整生日 8 位，18 位已知 15 位剩 3 位可爆破，打码形同虚设）。
 */
public class HrBirthdayUpcomingTool implements AiAgentTool {

    /** 一名员工的近期生日命中（排序/渲染用） */
    record Entry(String userkey, String monthDay, long days) {
    }

    private final HrEmpBirthdaySource birthdaySource;
    private final HrEmpProfileValueDao profileValueDao;
    private final LocalUserServiceInter localUserService;
    private final HrAgentPermissionService permissionService;

    public HrBirthdayUpcomingTool(HrEmpBirthdaySource birthdaySource,
                                  HrEmpProfileValueDao profileValueDao,
                                  LocalUserServiceInter localUserService,
                                  HrAgentPermissionService permissionService) {
        this.birthdaySource = birthdaySource;
        this.profileValueDao = profileValueDao;
        this.localUserService = localUserService;
        this.permissionService = permissionService;
    }

    @Override
    public String name() {
        return "hr_birthday_upcoming";
    }

    @Override
    public String displayName() {
        return "近期生日名单";
    }

    @Override
    public String description() {
        return "查询未来 N 天内过生日的员工名单（姓名+生日月日+几天后）。"
                + "当用户询问近期谁过生日、本月生日名单时使用。"
                + "参数 days：天数窗口（默认 30，最大 365）。"
                + "口径：生日取档案生日字段，无该字段时从身份证号派生；仅显示月日；"
                + "结果按调用方职务范围过滤。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"days\":{\"type\":\"integer\",\"description\":\"未来天数窗口（默认30，最大365）\"}"
                + "}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        HrEmpBirthdaySource.Source source = birthdaySource.resolve();
        if (source == null) {
            return "员工档案模板未配置生日字段或身份证字段，无法查询生日信息。";
        }
        int days = clampDays(HrAgentToolSupport.argString(argsJson, "days"));
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> rows = profileValueDao.findActiveValuesByFieldkey(source.fieldkey());
        // 候选=有值行的员工（每人取首个非空值行，与扫描器/分布统计同口径）
        Map<String, String> valueByUser = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object rawValue = row.get("VALUE");
            if (rawValue == null || String.valueOf(rawValue).isBlank()) {
                continue;
            }
            valueByUser.putIfAbsent(String.valueOf(row.get("USERKEY")), String.valueOf(rawValue).trim());
        }
        HrAgentPermissionService.FilterResult fr =
                permissionService.filterWithSuppressed(scope, valueByUser.keySet());
        List<Entry> upcoming = collectUpcoming(valueByUser, source, fr.visibleUserkeys(), today, days);
        return render(upcoming, fr.suppressedCount(), scope, days);
    }

    static int clampDays(String raw) {
        if (raw == null) {
            return 30;
        }
        try {
            return Math.max(1, Math.min(365, Integer.parseInt(raw.trim())));
        } catch (NumberFormatException e) {
            return 30;
        }
    }

    /** 逐人算下一个生日并收进窗口（非法生日串静默跳过，与扫描器同口径）；按剩余天数升序 */
    static List<Entry> collectUpcoming(Map<String, String> valueByUser,
                                       HrEmpBirthdaySource.Source source,
                                       Set<String> visible, LocalDate today, int days) {
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<String, String> e : valueByUser.entrySet()) {
            if (!visible.contains(e.getKey())) {
                continue;
            }
            String birthday = HrEmpBirthdaySource.birthdayOf(source, e.getValue());
            Long left = HrEmpBirthdayCalendar.daysToNextBirthday(birthday, today);
            if (left == null || left > days) {
                continue;
            }
            entries.add(new Entry(e.getKey(), toMonthDay(birthday), left));
        }
        entries.sort((a, b) -> Long.compare(a.days(), b.days()));
        return entries;
    }

    /** yyyyMMdd → M月d日（不输出年份，防身份证打码被生日反推爆破） */
    static String toMonthDay(String yyyyMmDd) {
        int month = Integer.parseInt(yyyyMmDd.substring(4, 6));
        int day = Integer.parseInt(yyyyMmDd.substring(6, 8));
        return month + "月" + day + "日";
    }

    private String render(List<Entry> upcoming, int suppressed,
                          HrAgentPermissionService.AgentHrScope scope, int days) {
        StringBuilder sb = new StringBuilder();
        if (upcoming.isEmpty()) {
            sb.append("未来 ").append(days).append(" 天内没有员工过生日。");
        } else {
            sb.append("未来 ").append(days).append(" 天内有 ").append(upcoming.size())
                    .append(" 名员工过生日");
            int shown = Math.min(upcoming.size(), HrAgentToolSupport.LIST_LIMIT);
            if (upcoming.size() > shown) {
                sb.append("（仅列前 ").append(shown).append(" 人）");
            }
            sb.append("：");
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < shown; i++) {
                Entry e = upcoming.get(i);
                String when = e.days() == 0 ? "今天" : e.days() + " 天后";
                lines.add(empName(e.userkey()) + "（" + e.monthDay() + "，" + when + "）");
            }
            sb.append(String.join("；", lines)).append("。");
        }
        sb.append(HrAgentToolSupport.suppressedNote(scope, suppressed))
                .append("（口径：生日取档案字段或身份证派生，仅显示月日；视野：")
                .append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }

    /** 员工姓名（缓存查询；查不到回退登录名） */
    private String empName(String userkey) {
        LocalUser user = localUserService.getLocalUserByLoginName(userkey, true);
        return user == null || user.getName() == null || user.getName().isBlank()
                ? userkey : user.getName();
    }
}
