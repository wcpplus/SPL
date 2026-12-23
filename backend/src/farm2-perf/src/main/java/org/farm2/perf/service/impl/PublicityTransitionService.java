package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicStartView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.resolve.PerfAppealHandlerResolver;
import org.farm2.perf.utils.PerfPublicityDeadlineTool;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 公示状态机推进组件（P5-R2）。
 * 封装「冻结双期限 + 周期 5→6 + 普通考核表批量 5→6 + 审计」的同一套逻辑，
 * 供两个入口共用：①管理端手动开始公示（/api/perfpublic/admin/{id}/start）；
 * ②完成校准同事务自动进入公示（PerfCalibrationServiceImpl.complete）。
 *
 * <p>本组件不做全场完整性硬闸（assertResultComplete），由调用方按各自入口语义先执行；
 * 只负责快照/天数/状态等自身前置与原子推进，避免与校准服务形成构造器循环依赖。
 *
 * @author farm2-perf
 */
@Service
public class PublicityTransitionService {

    private static final int MIN_DAYS = 0;
    private static final int MAX_DAYS = 365;

    private final PerfCycleDao cycleDao;
    private final PerfCycleMapper cycleMapper;
    private final PerfSheetMapper sheetMapper;
    private final ConfSnapshotParser snapshotParser;
    private final PerfAuditServiceInter auditService;
    /**
     * R3a 零处理人硬闸：开始公示前必须存在启用且持有 perfAppeal.handle 的账号，
     * 否则公示整笔回滚、周期留 5 态（详设 §20.4 第 5 条）。
     */
    private final PerfAppealHandlerResolver handlerResolver;

    /**
     * P8-2 进入公示阶段广播（兼申诉窗口开放通知）。字段注入避免扩构造器，无循环依赖；
     * 本服务被 Calibration 依赖，StageEmitter 只依赖 PerfSheetDao，不形成环。
     */
    @org.springframework.beans.factory.annotation.Autowired
    private org.farm2.perf.event.PerfCycleStageEmitter stageEmitter;

    public PublicityTransitionService(PerfCycleDao cycleDao, PerfCycleMapper cycleMapper,
                                      PerfSheetMapper sheetMapper, ConfSnapshotParser snapshotParser,
                                      PerfAuditServiceInter auditService,
                                      PerfAppealHandlerResolver handlerResolver) {
        this.cycleDao = cycleDao;
        this.cycleMapper = cycleMapper;
        this.sheetMapper = sheetMapper;
        this.snapshotParser = snapshotParser;
        this.auditService = auditService;
        this.handlerResolver = handlerResolver;
    }

    /**
     * 开始公示：调用方须先持周期行锁思路（本方法内再锁一次，同事务可重入）并完成完整性硬闸。
     * 任一前置不满足或并发 CAS 返 0 均抛异常，随调用方事务整体回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public PerfPublicStartView start(String cycleId) {
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!"5".equals(cycle.getCstate())) {
            throw new RuntimeException("仅校准中的周期可以开始公示");
        }
        if (cycle.getCalibtime() == null || cycle.getCalibtime().isBlank()) {
            throw new RuntimeException("请先完成校准再开始公示");
        }
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        if (snapshot.getVersion() != 4) {
            throw new RuntimeException("周期结构快照版本过旧，请重建周期后再开始公示");
        }
        ConfSnapshot.Project project = snapshot.getProject();
        Integer publishDays = project == null ? null : project.getPublishDays();
        Integer appealDays = project == null ? null : project.getAppealDays();
        if (publishDays == null || appealDays == null) {
            throw new RuntimeException("周期快照缺少公示/申诉工作日配置，请重建周期后再开始公示");
        }
        if (publishDays < MIN_DAYS || publishDays > MAX_DAYS
                || appealDays < MIN_DAYS || appealDays > MAX_DAYS) {
            throw new RuntimeException("周期快照的公示/申诉工作日超出 0~365 合法范围，请重建周期后再开始公示");
        }
        //R3a 零处理人硬闸（§20.4-5）：公示即开申诉窗口，无启用持权处理人时整笔回滚留 5 态。
        //发布本身不把"有处理人"列条件——零未办结单时零处理人仍可合法发布，但公示入口必须先守住。
        if (!handlerResolver.hasHandler(PerfAppealConstants.ACTION_HANDLE)) {
            throw new RuntimeException("系统中没有启用且持有「申诉处理」权限的账号，无法开始公示；"
                    + "请先在角色管理中授予申诉处理权限（perfAppeal.handle）");
        }

        String now = FarmTimeTool.getTimeDate14();
        String publishBegin = now;
        String publishEnd = PerfPublicityDeadlineTool.endOfDayAfterWorkdays(now, publishDays);
        String appealEnd = PerfPublicityDeadlineTool.endOfDayAfterWorkdays(now, appealDays);
        String editor = currentEditor();

        //窄 CAS 一条语句写三个期限列并翻周期态；返 0=并发已推进，整笔回滚
        if (cycleMapper.startPublicity(cycleId, publishBegin, publishEnd, appealEnd, now, editor) != 1) {
            throw new RuntimeException("周期状态已变化，开始公示失败，请刷新后重试");
        }
        //普通表（含冻结离职正常表）5→6，特殊处理 9 态表由 SQL WHERE 自然排除；0 行合法
        int migrated = sheetMapper.advanceToPublicity(cycleId, now, editor);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("cstate", "6");
        after.put("publishBegin", publishBegin);
        after.put("publishEnd", publishEnd);
        after.put("appealEnd", appealEnd);
        after.put("publishDays", publishDays);
        after.put("appealDays", appealDays);
        after.put("migratedCount", migrated);
        auditService.append("CYCLE", cycleId, "PUBLICITY_START",
                Map.of("cstate", "5"), after, "开始公示并冻结公示/申诉双期限");
        //P8-2：进入公示（5→6）广播，兼申诉窗口开放；两入口（手动/校准自动）均收口在本方法，天然单次
        stageEmitter.emitPublicityEnter(cycle, publishEnd, appealEnd);

        PerfPublicStartView view = new PerfPublicStartView();
        view.setCycleId(cycleId);
        view.setCstate("6");
        view.setPublishBegin(publishBegin);
        view.setPublishEnd(publishEnd);
        view.setAppealEnd(appealEnd);
        view.setPublishDays(publishDays);
        view.setAppealDays(appealDays);
        view.setMigratedCount(migrated);
        return view;
    }

    private String currentEditor() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || user.getLoginname() == null || user.getLoginname().isBlank()) {
            return "NONE";
        }
        return user.getLoginname();
    }
}
