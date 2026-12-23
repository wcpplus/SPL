package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.service.HrEmpStatusClassifier;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：合同到期名单（hr_contract_expiring）。
 *
 * <p>与合同到期提醒扫描器共享主查询（已按 CTEND 升序）；PORTAL_HR 口径 ∩ 在职集
 * （与门户合同徽章 countExpiringUsers30d(activeSet) 一致——离职未解除合同的人不进名单）；
 * 非 PORTAL_HR 经三档视野过滤（超取 LIST_LIMIT×3 后过滤，防视野外占满名单残缺）。
 */
public class HrContractExpiringTool implements AiAgentTool {

    private final HrContractDao hrContractDao;
    private final HrEmpStatusClassifier classifier;
    private final HrAgentPermissionService permissionService;

    public HrContractExpiringTool(HrContractDao hrContractDao, HrEmpStatusClassifier classifier,
                                  HrAgentPermissionService permissionService) {
        this.hrContractDao = hrContractDao;
        this.classifier = classifier;
        this.permissionService = permissionService;
    }

    @Override
    public String name() {
        return "hr_contract_expiring";
    }

    @Override
    public String displayName() {
        return "合同到期提醒";
    }

    @Override
    public String description() {
        return "查询未来 N 天内劳动合同将到期的员工名单（姓名+到期日+合同号+剩余天数）。"
                + "当用户询问谁的合同快到期、近期合同到期情况时使用。"
                + "参数 days：天数窗口（默认 30，最大 90）。"
                + "口径：有效且未解除、到期日落在明天至 N 天内的合同；PORTAL_HR 视野额外要求员工在职；"
                + "结果按调用方职务范围过滤。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"days\":{\"type\":\"integer\",\"description\":\"未来天数窗口（默认30，最大90）\"}"
                + "}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        int days = clampDays(HrAgentToolSupport.argString(argsJson, "days"));
        LocalDate today = LocalDate.now();
        // 共享 SQL 窗口右端即 day60 形参；超取 3 倍防视野外人员占满名单
        List<Map<String, Object>> candidates = hrContractDao.findExpiringCandidates(
                HrAgentToolSupport.yyyyMmDd(today),
                HrAgentToolSupport.yyyyMmDd(today.plusDays(days)),
                HrAgentToolSupport.LIST_LIMIT * 3);
        Set<String> candidateKeys = new LinkedHashSet<>();
        for (Map<String, Object> row : candidates) {
            candidateKeys.add(String.valueOf(row.get("USERKEY")));
        }
        Set<String> visible;
        int suppressed = 0;
        if (scope.portalHr()) {
            // PORTAL_HR 口径 ∩ 在职集（与门户合同徽章一致：离职未解除合同不进名单）
            visible = HrAgentToolSupport.activeSet(HrAgentToolSupport.loadSnapshot(ctx, classifier));
        } else {
            HrAgentPermissionService.FilterResult fr =
                    permissionService.filterWithSuppressed(scope, candidateKeys);
            visible = fr.visibleUserkeys();
            suppressed = fr.suppressedCount();
        }
        return render(candidates, visible, suppressed, scope, days, today);
    }

    static int clampDays(String raw) {
        if (raw == null) {
            return 30;
        }
        try {
            return Math.max(1, Math.min(90, Integer.parseInt(raw.trim())));
        } catch (NumberFormatException e) {
            return 30;
        }
    }

    static String render(List<Map<String, Object>> candidates, Set<String> visible,
                         int suppressed, HrAgentPermissionService.AgentHrScope scope,
                         int days, LocalDate today) {
        Set<String> counted = new LinkedHashSet<>();
        List<String> lines = new java.util.ArrayList<>();
        for (Map<String, Object> row : candidates) {
            String userkey = String.valueOf(row.get("USERKEY"));
            if (!visible.contains(userkey)) {
                continue;
            }
            counted.add(userkey);
            if (lines.size() >= HrAgentToolSupport.LIST_LIMIT) {
                continue; // 超上限仍计入总数，不再列名单
            }
            String ctEnd = String.valueOf(row.get("CTEND"));
            long left = ChronoUnit.DAYS.between(today,
                    LocalDate.parse(ctEnd, HrAgentToolSupport.DATE_FMT));
            lines.add(row.get("EMPNAME") + "（合同号 " + row.get("CTNO") + "，"
                    + HrAgentToolSupport.isoDate(ctEnd) + " 到期，剩 " + left + " 天）");
        }
        StringBuilder sb = new StringBuilder();
        if (counted.isEmpty()) {
            // L5：被挡者恰是到期者时，"没有到期员工+另有N人被挡"两屏自相矛盾——改视野口径表述
            if (suppressed > 0 && !scope.portalHr()) {
                sb.append("未来 ").append(days).append(" 天内，您的可见范围内没有合同到期的员工。");
            } else {
                sb.append("未来 ").append(days).append(" 天内没有合同到期的员工。");
            }
        } else {
            sb.append("未来 ").append(days).append(" 天内有 ").append(counted.size())
                    .append(" 名员工的合同到期（按到期日升序");
            if (counted.size() > lines.size()) {
                sb.append("，仅列前 ").append(lines.size()).append(" 人");
            }
            sb.append("）：").append(String.join("；", lines)).append("。");
        }
        // M3：候选达 LIMIT 截断时计数只是"最早 60 份"口径，文案如实标注（防把截断数当全量事实转述）
        if (candidates.size() >= HrAgentToolSupport.LIST_LIMIT * 3) {
            sb.append("注意：窗口内到期合同超过统计上限，以上仅按最早 ")
                    .append(candidates.size()).append(" 份统计，实际人数更多。");
        }
        sb.append(HrAgentToolSupport.suppressedNote(scope, suppressed))
                .append("（口径：有效且未解除合同的到期日窗口统计；视野：")
                .append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }
}
