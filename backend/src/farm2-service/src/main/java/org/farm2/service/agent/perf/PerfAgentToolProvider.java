package org.farm2.service.agent.perf;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolProvider;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfPortalStatsServiceInter;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.service.PerfSheetServiceInter;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.PerfInterviewAiMaterialBuilder;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.service.portal.service.PortalMeService;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 绩效域 Agent 工具提供方（P7-3，farm2-service 注册，farm2-ai 经 SPI 跨模块收集）。
 *
 * <p>首批 9 个：本人结果/历史/待办/周期/目标确认（5）+ 下属绩效（1）+
 * 周期分析/驾驶舱/菜单（3）。工具名统一 perf_ 前缀；权限矩阵见 P7-3 详设 §4.1。
 */
@Component
public class PerfAgentToolProvider implements AiAgentToolProvider {

    private final PerfResultServiceInter resultService;
    private final PerfInterviewAiMaterialBuilder materialBuilder;
    private final PortalMeService portalMeService;
    private final PerfAgentPermissionService permissionService;
    private final PerfCycleDao cycleDao;
    private final PerfSheetServiceInter sheetService;
    private final PerfPortalStatsServiceInter portalStatsService;
    private final PerfCycleServiceInter cycleService;
    private final ConfSnapshotParser snapshotParser;
    private final PerfAnalysisServiceInter analysisService;
    private final FarmUserServiceInter userService;

    public PerfAgentToolProvider(PerfResultServiceInter resultService,
                                 PerfInterviewAiMaterialBuilder materialBuilder,
                                 PortalMeService portalMeService,
                                 PerfAgentPermissionService permissionService,
                                 PerfCycleDao cycleDao,
                                 PerfSheetServiceInter sheetService,
                                 PerfPortalStatsServiceInter portalStatsService,
                                 PerfCycleServiceInter cycleService,
                                 ConfSnapshotParser snapshotParser,
                                 PerfAnalysisServiceInter analysisService,
                                 FarmUserServiceInter userService) {
        this.resultService = resultService;
        this.materialBuilder = materialBuilder;
        this.portalMeService = portalMeService;
        this.permissionService = permissionService;
        this.cycleDao = cycleDao;
        this.sheetService = sheetService;
        this.portalStatsService = portalStatsService;
        this.cycleService = cycleService;
        this.snapshotParser = snapshotParser;
        this.analysisService = analysisService;
        this.userService = userService;
    }

    @Override
    public List<AiAgentTool> tools() {
        return List.of(
                new PerfMyResultTool(resultService, materialBuilder),
                new PerfMyResultHistoryTool(resultService),
                new PerfMyTodosTool(portalMeService),
                new PerfMyCyclesTool(portalMeService),
                new PerfTargetConfirmTool(portalMeService),
                new PerfSubordinatesTool(permissionService, cycleDao, sheetService,
                        portalStatsService, cycleService, snapshotParser),
                new PerfAnalysisOverviewTool(analysisService, portalStatsService),
                new PerfCockpitTool(portalStatsService, cycleService),
                new PerfUserMenusTool(userService));
    }
}
