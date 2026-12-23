package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ActiveCyclePageView;
import org.farm2.perf.dto.cycle.ActiveCycleQuery;
import org.farm2.perf.dto.cycle.ActiveCycleRowView;
import org.farm2.perf.dto.cycle.PortalPublishedCyclePoint;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：下属/全员绩效一览（perf_subordinates），P7-3 D5/D8/D10。
 *
 * <p>视野：147=全员；主管=汇报线下属+本人；其余=本人。PORTAL_PERF 不解锁全员个人明细。
 * 数据走 searchSheet 批量花名册 + 内存求交（禁用 personHistory/viewBySheetId 逐人重算）。
 *
 * <p>安全：cycleId 非空是查询硬前置（防 searchSheet 无 CYCLEID 退化为全表）；
 * 输出走字段白名单而非整行删列；仅 CSTATE 6/7、周期有效且非归档才输出分数/等次/排名，
 * 其余状态只给参与状态与确认状态；EXEMPTTYPE 只概括为"特殊处理"，不翻译敏感原因。
 */
public class PerfSubordinatesTool implements AiAgentTool {

    private final PerfAgentPermissionService permissionService;
    private final PerfCycleDao cycleDao;
    private final PerfSheetServiceInter sheetService;
    private final PerfPortalStatsServiceInter portalStatsService;
    private final PerfCycleServiceInter cycleService;
    private final ConfSnapshotParser snapshotParser;

    public PerfSubordinatesTool(PerfAgentPermissionService permissionService,
                                PerfCycleDao cycleDao,
                                PerfSheetServiceInter sheetService,
                                PerfPortalStatsServiceInter portalStatsService,
                                PerfCycleServiceInter cycleService,
                                ConfSnapshotParser snapshotParser) {
        this.permissionService = permissionService;
        this.cycleDao = cycleDao;
        this.sheetService = sheetService;
        this.portalStatsService = portalStatsService;
        this.cycleService = cycleService;
        this.snapshotParser = snapshotParser;
    }

    @Override
    public String name() {
        return "perf_subordinates";
    }

    @Override
    public String displayName() {
        return "下属绩效一览";
    }

    @Override
    public String description() {
        return "按考核周期查询主管汇报线下属（持 147 分析查看权时为全员）的绩效状态与已发布结果："
                + "姓名、机构/岗位、考核状态、目标确认状态；周期公示/发布后才有总分、等次与段内排名。"
                + "当用户问\"我下属绩效怎么样、张三这次考核如何、团队谁还没确认/没评价\"时使用。"
                + "口径：默认取最新已发布周期；问当前进行中/公示中状态时传 activeOnly=true；"
                + "directOnly=true 仅直接下属；非公示/发布阶段不输出分数，不输出评价人票行与特殊处理具体原因。"
                + "查本人结果请用 perf_my_result。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"cycleId\":{\"type\":\"string\",\"description\":\"考核周期ID；不传则自动选最新周期\"},"
                + "\"directOnly\":{\"type\":\"boolean\",\"description\":\"true=仅直接下属；false/缺省=全部层级下属\"},"
                + "\"activeOnly\":{\"type\":\"boolean\",\"description\":\"true=取当前进行中周期看状态；"
                + "false/缺省=取最新已发布周期看结果\"}"
                + "}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return PerfAgentToolSupport.NEED_LOGIN;
        }
        PerfAgentPermissionService.PerfScope scope = permissionService.resolveCached(ctx);
        boolean directOnly = Boolean.TRUE.equals(PerfAgentToolSupport.argBoolean(argsJson, "directOnly"));
        boolean activeOnly = Boolean.TRUE.equals(PerfAgentToolSupport.argBoolean(argsJson, "activeOnly"));
        String cycleId = PerfAgentToolSupport.argString(argsJson, "cycleId");

        PerfCycle cycle = resolveCycle(cycleId, activeOnly);
        if (cycle == null) {
            return "未找到可查询的考核周期（可提供有效 cycleId，或先用 perf_my_cycles / perf_cockpit 查看周期）；"
                    + "在定位到具体周期前不会查询人员花名册。";
        }
        if (!"1".equals(cycle.getState())) {
            return "该考核周期不存在或已失效。";
        }
        if ("1".equals(cycle.getArchstate())) {
            return "周期「" + cycle.getName() + "」已归档，本工具不提供归档人员明细；"
                    + "个人历史结果可由本人用 perf_my_result_history 查询，全员数据请走已发布分析报表。";
        }

        DataQuery query = new DataQuery()
                .setPage(1)
                .setPageSizeAll()
                .setCount(false)
                .addRule(new DBRule("A.CYCLEID", cycle.getId(), "="))
                .addRule(new DBRule("A.STATE", "1", "="));
        DataResult dataResult = sheetService.searchSheet(query);
        List<Map<String, Object>> rows = dataResult == null || dataResult.getData() == null
                ? List.of() : dataResult.getData();

        Set<String> subordinateKeys = scope.analysisAll()
                ? Set.of()
                : permissionService.subordinateKeys(ctx, login, directOnly);
        List<Map<String, Object>> visible = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String objkey = PerfAgentToolSupport.str(row.get("OBJKEY"));
            if (StringUtils.isBlank(objkey)) {
                continue;
            }
            if (!scope.analysisAll() && !objkey.equals(login) && !subordinateKeys.contains(objkey)) {
                continue;
            }
            visible.add(row);
        }
        visible.sort(Comparator.comparing(
                (Map<String, Object> r) -> StringUtils.defaultString(PerfAgentToolSupport.str(r.get("OBJNAME"))))
                .thenComparing(r -> StringUtils.defaultString(PerfAgentToolSupport.str(r.get("OBJKEY")))));

        boolean scoreVisible = "6".equals(cycle.getCstate()) || "7".equals(cycle.getCstate());
        Map<String, String> gradeNames = loadGradeNames(cycle, scoreVisible);

        StringBuilder sb = new StringBuilder();
        sb.append("周期「").append(StringUtils.defaultIfBlank(cycle.getName(), "—")).append("」（")
                .append(PerfAgentToolSupport.d8(cycle.getBegindate())).append(" 至 ")
                .append(PerfAgentToolSupport.d8(cycle.getEnddate())).append("，")
                .append(PerfAgentToolSupport.cstateName(cycle.getCstate())).append("）。");
        boolean subordinateDegraded = permissionService.isSubordinateQueryDegraded(ctx);
        sb.append(scopeLabel(scope, subordinateKeys, directOnly, subordinateDegraded)).append('\n');
        if (visible.isEmpty()) {
            sb.append("该周期没有您可见的考核对象。");
            return sb.toString();
        }
        sb.append("本周期您可见 ").append(visible.size()).append(" 人");
        if (visible.size() > PerfAgentToolSupport.LIST_LIMIT) {
            sb.append("，以下仅列前 ").append(PerfAgentToolSupport.LIST_LIMIT).append(" 人");
        }
        sb.append("：\n");
        visible.stream().limit(PerfAgentToolSupport.LIST_LIMIT).forEach(row -> appendPerson(sb, row, cycle, scoreVisible, gradeNames));
        if (!scoreVisible) {
            sb.append("（当前周期未到公示/发布阶段，按保密口径不输出总分、等次与排名。）\n");
        }
        sb.append("（口径：仅考核表汇总状态；不含评价人票行、备注、上级登录名及特殊处理具体原因。）");
        return sb.toString();
    }

    /** cycleId 优先；缺省时 activeOnly 取活跃周期中结束日最晚者，否则取最近已发布周期。 */
    private PerfCycle resolveCycle(String cycleId, boolean activeOnly) {
        String resolvedId = cycleId;
        if (StringUtils.isBlank(resolvedId)) {
            if (activeOnly) {
                ActiveCycleQuery query = new ActiveCycleQuery();
                query.setPage(1);
                query.setPageSize(100);
                ActiveCyclePageView page = cycleService.pageActivePortalCycles(query);
                List<ActiveCycleRowView> data = page == null ? null : page.getData();
                if (data != null && !data.isEmpty()) {
                    resolvedId = data.stream().max(Comparator
                            .comparing((ActiveCycleRowView r) -> StringUtils.defaultString(r.getEnddate()))
                            .thenComparing(r -> StringUtils.defaultString(r.getBegindate())))
                            .map(ActiveCycleRowView::getId).orElse(null);
                }
            } else {
                List<PortalPublishedCyclePoint> published = portalStatsService.loadPublishedCycles(1);
                if (published != null && !published.isEmpty()) {
                    resolvedId = published.get(0).getCycleId();
                }
            }
        }
        if (StringUtils.isBlank(resolvedId)) {
            return null;
        }
        return cycleDao.findById(resolvedId.trim());
    }

    private Map<String, String> loadGradeNames(PerfCycle cycle, boolean scoreVisible) {
        if (!scoreVisible) {
            return Map.of();
        }
        try {
            Map<String, String> map = PerfGradeOptionUtils.gradeNameMap(snapshotParser.parse(cycle));
            return map == null ? Map.of() : map;
        } catch (Exception e) {
            // 快照损坏时回落原始等次 key，不影响其他字段
            return Map.of();
        }
    }

    private static void appendPerson(StringBuilder sb, Map<String, Object> row, PerfCycle cycle,
                                     boolean scoreVisible, Map<String, String> gradeNames) {
        String name = StringUtils.defaultIfBlank(PerfAgentToolSupport.str(row.get("OBJNAME")),
                PerfAgentToolSupport.str(row.get("OBJKEY")));
        sb.append("- ").append(name);
        String org = PerfAgentToolSupport.str(row.get("ORGNAME"));
        String post = PerfAgentToolSupport.str(row.get("POSTNAME"));
        if (StringUtils.isNotBlank(org)) {
            sb.append("（").append(org);
            if (StringUtils.isNotBlank(post)) {
                sb.append("/").append(post);
            }
            sb.append("）");
        }
        sb.append("：").append(PerfAgentToolSupport.sstateName(PerfAgentToolSupport.str(row.get("SSTATE"))));
        String exempttype = PerfAgentToolSupport.str(row.get("EXEMPTTYPE"));
        if (PerfAgentToolSupport.isExempt(exempttype)) {
            sb.append("，特殊处理");
        }
        if ("2".equals(cycle.getCstate())) {
            appendConfirmFlags(sb, row);
        }
        if (scoreVisible) {
            String score = PerfAgentToolSupport.str(row.get("TOTALSCORE"));
            if (StringUtils.isNotBlank(score)) {
                sb.append("，总分 ").append(score);
            }
            String grade = PerfAgentToolSupport.str(row.get("GRADE"));
            if (StringUtils.isNotBlank(grade)) {
                sb.append("，等次 ").append(gradeNames.getOrDefault(grade, grade));
            }
            String rank = PerfAgentToolSupport.str(row.get("RANKNO"));
            if (StringUtils.isNotBlank(rank)) {
                sb.append("，段内排名 ").append(rank).append("（分母未返回）");
            }
        }
        sb.append('\n');
    }

    private static void appendConfirmFlags(StringBuilder sb, Map<String, Object> row) {
        String self = PerfAgentToolSupport.str(row.get("SELFCONFIRM"));
        String mgr = PerfAgentToolSupport.str(row.get("MGRCONFIRM"));
        sb.append("，本人确认").append("0".equals(self) ? "未签" : "1".equals(self) ? "已签" : "无需");
        sb.append("，上级复核").append("0".equals(mgr) ? "未完成" : "1".equals(mgr) ? "已完成" : "无需");
    }

    private static String scopeLabel(PerfAgentPermissionService.PerfScope scope,
                                     Set<String> subordinateKeys, boolean directOnly, boolean degraded) {
        if (scope.analysisAll()) {
            return "视野：147 分析查看权（全员）。";
        }
        if (degraded) {
            return "视野：汇报线数据暂时查询失败，以下仅显示本人，不能据此判断没有下属。";
        }
        if (!subordinateKeys.isEmpty()) {
            return "视野：您的汇报线" + (directOnly ? "直接下属" : "全层级下属") + "及本人。";
        }
        return "视野：仅本人（未查到您的汇报线下属）。";
    }
}
