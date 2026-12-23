package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.EventReceipt;
import org.farm2.perf.archive.PerfCycleArchiveGuard;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfRrunDao;
import org.farm2.perf.dao.PerfRrunMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRrun;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.event.PerfResultEventEmitter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 结果规则事件派发服务（P5-R4c，详设 §8.4）。
 *
 * <p>状态机：rrun RSTATE 0待发射 →（认领）1发射中 → 2已发射 / 3待人工；3 仅手工重试可回 1。
 * 多实例并发靠条件 UPDATE 的期望态谓词互斥，无 ShedLock。
 *
 * <p><b>三段事务纪律（审查 L2）</b>：{@link #dispatchOne} 与 {@link #retry} 本身不加事务，
 * 认领（段1）与回写（段3）各自独立 {@link Transactional} 方法经 self 代理提交，中间发射（段2）
 * 在无活动事务上下文调用 {@link PerfResultEventEmitter}（emitWithReceipt 断言保航），
 * 严禁合成一个事务。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfRrunDispatchService {

    /** 巡检单类候选上限，与发布扫描器批 50 同口径 */
    private static final int SCAN_LIMIT = 50;

    private final PerfRrunDao rrunDao;
    private final PerfRrunMapper rrunMapper;
    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfResultEventEmitter emitter;

    /** 待发射宽限毫秒（默认 5 分钟），超时未认领转人工 */
    @Value("${perf.rrun.gracePendingMs:300000}")
    private long gracePendingMs;
    /** 发射中宽限毫秒（默认 15 分钟），超时未回写（典型认领后崩溃）转人工 */
    @Value("${perf.rrun.graceClaimedMs:900000}")
    private long graceClaimedMs;

    /** 自注入代理：保证段1/段3 的 @Transactional 经 Spring 代理生效（同类自调不走代理） */
    @Autowired
    @Lazy
    private PerfRrunDispatchService self;

    public PerfRrunDispatchService(PerfRrunDao rrunDao, PerfRrunMapper rrunMapper, PerfSheetDao sheetDao,
                                   PerfCycleDao cycleDao, PerfResultEventEmitter emitter) {
        this.rrunDao = rrunDao;
        this.rrunMapper = rrunMapper;
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.emitter = emitter;
    }

    /*--------------------------------- 发布后自动派发（afterCommit 调用，无活动事务） ---------------------------------*/

    /**
     * 派发某周期全部待发射记录。发布事务提交后的 afterCommit 回调调用；
     * 单条失败不影响其余，残留记录由 {@link #scanStale()} 巡检兜底。
     * 返本轮成功发射条数。
     */
    public int dispatchCyclePending(String cycleId) {
        List<PerfRrun> pending = rrunMapper.listPendingByCycle(cycleId);
        int emitted = 0;
        for (PerfRrun run : pending) {
            try {
                if (dispatchOne(run)) {
                    emitted++;
                }
            } catch (Exception e) {
                //afterCommit 里异常不能影响已提交的发布事务，记日志后靠巡检转人工
                log.error("R4c 周期派发异常 execKey={}，留待巡检兜底: {}", run.getExeckey(), e.getMessage());
            }
        }
        return emitted;
    }

    /**
     * 单条派发（无事务方法，内部三段）。返 true=成功发射；false=未抢赢认领（他实例在处理）。
     */
    public boolean dispatchOne(PerfRrun run) {
        String now = FarmTimeTool.getTimeDate14();
        //段1：条件认领 0→1（独立事务，提交后连接释放）
        if (!self.claimPending(run.getId(), now)) {
            return false;
        }
        //段2：无事务发射（emitWithReceipt 内部断言当前无活动事务）
        PerfSheet sheet = sheetDao.findById(run.getSheetid());
        PerfCycle cycle = cycleDao.findById(run.getCycleid());
        Map<String, String> runtime = buildRuntimeParams(run, sheet, cycle);
        EventReceipt receipt = emitter.emit(run, sheet == null ? null : sheet.getObjkey(), runtime);
        //段3：独立事务回写终态
        if (receipt.isAccepted()) {
            self.markEmitted(run.getId(), FarmTimeTool.getTimeDate14());
            return true;
        }
        self.markManual(run.getId(), FarmTimeTool.getTimeDate14(), receipt.reason());
        return false;
    }

    /*--------------------------------- 手工重试（点码 135，仅待人工记录） ---------------------------------*/

    /**
     * 手工重试：仅 RSTATE=3 可重试，同 EXECKEY 幂等，ATTEMPTS 累加。
     * 段1 认领（3→1）→段2 发射→段3 回写；返最终是否成功发射。
     */
    public boolean retry(String runId) {
        PerfRrun run = rrunDao.findById(runId);
        if (run == null || !"1".equals(run.getState())) {
            throw new RuntimeException("执行记录不存在");
        }
        if (!PerfR4Constants.RSTATE_MANUAL.equals(run.getRstate())) {
            throw new RuntimeException("仅待人工核对（RSTATE=3）的记录可以手工重试，当前状态 " + run.getRstate());
        }
        String now = FarmTimeTool.getTimeDate14();
        //段1：3→1 条件认领，返 0=状态已被他处改变
        if (!self.claimForRetry(runId, now)) {
            throw new RuntimeException("记录状态已变化，请刷新后重试");
        }
        //段2：无事务发射
        PerfSheet sheet = sheetDao.findById(run.getSheetid());
        PerfCycle cycle = cycleDao.findById(run.getCycleid());
        Map<String, String> runtime = buildRuntimeParams(run, sheet, cycle);
        EventReceipt receipt = emitter.emit(run, sheet == null ? null : sheet.getObjkey(), runtime);
        //段3：回写
        if (receipt.isAccepted()) {
            self.markEmitted(runId, FarmTimeTool.getTimeDate14());
            return true;
        }
        self.markManual(runId, FarmTimeTool.getTimeDate14(), receipt.reason());
        return false;
    }

    /*--------------------------------- 巡检：只转人工，不自动重发 ---------------------------------*/

    /**
     * 扫描卡住的记录转人工（D-R4 纪律：巡检不自动重发）。
     * 0 态超 {@code gracePendingMs} 未认领、1 态超 {@code graceClaimedMs} 未回写各扫一批。
     * 返转人工条数。
     */
    public int scanStale() {
        String now14 = FarmTimeTool.getTimeDate14();
        int turned = 0;
        String pendingCutoff = cutoff14(gracePendingMs);
        for (PerfRrun run : rrunMapper.listStalePending(pendingCutoff, SCAN_LIMIT)) {
            self.markManual(run.getId(), now14, "待发射超宽限期仍未认领，巡检转人工");
            turned++;
        }
        String claimedCutoff = cutoff14(graceClaimedMs);
        for (PerfRrun run : rrunMapper.listStaleClaimed(claimedCutoff, SCAN_LIMIT)) {
            self.markManual(run.getId(), now14, "发射中超宽限期未回写（疑似认领后崩溃），巡检转人工");
            turned++;
        }
        return turned;
    }

    /*--------------------------------- 三段事务的独立事务方法（经 self 代理） ---------------------------------*/

    @Transactional(rollbackFor = Exception.class)
    public boolean claimPending(String id, String now) {
        lockCycleOfRun(id);
        return rrunMapper.claimPending(id, now) == 1;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean claimForRetry(String id, String now) {
        lockCycleOfRun(id);
        return rrunMapper.claimForRetry(id, now) == 1;
    }

    @Transactional(rollbackFor = Exception.class)
    public void markEmitted(String id, String now) {
        lockCycleOfRun(id);
        rrunMapper.markEmitted(id, now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void markManual(String id, String now, String error) {
        lockCycleOfRun(id);
        rrunMapper.markManual(id, now, error);
    }

    /** 与归档统一先锁周期；归档等待时本事务先完成，归档提交后本事务拒绝写入。 */
    private void lockCycleOfRun(String id) {
        PerfRrun current = rrunDao.findById(id);
        if (current == null) {
            throw new RuntimeException("执行记录不存在或已清理");
        }
        PerfCycleArchiveGuard.lockAndRequireNotArchived(cycleDao, current.getCycleid());
    }

    /*--------------------------------- 运行期参数装配（11 个公共参数，值统一字符串） ---------------------------------*/

    private Map<String, String> buildRuntimeParams(PerfRrun run, PerfSheet sheet, PerfCycle cycle) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("exec_key", run.getExeckey());
        params.put("cycle_id", run.getCycleid());
        params.put("sheet_id", run.getSheetid());
        if (cycle != null) {
            params.put("cycle_name", cycle.getName());
            params.put("project_key", cycle.getProjectid());
            params.put("publish_time", cycle.getPublishtime());
        }
        if (sheet != null) {
            params.put("grade", sheet.getGrade());
            params.put("origrade", sheet.getOrigrade());
            params.put("exempt_type", sheet.getExempttype());
            if (sheet.getTotalscore() != null) {
                params.put("score", sheet.getTotalscore().toPlainString());
            }
            if (sheet.getCoef() != null) {
                params.put("coef", sheet.getCoef().toPlainString());
            }
        }
        //去掉 null 值，避免 emitter 侧 NPE 与无效注入
        params.values().removeIf(v -> v == null || v.isEmpty());
        return params;
    }

    /** 当前时刻往前推 graceMs 的 14 位截止时间戳（字典序可与 CTIME/CLAIMTIME 比较）。 */
    private String cutoff14(long graceMs) {
        Date cutoff = new Date(System.currentTimeMillis() - graceMs);
        return FarmTimeTool.getTimeDate14(cutoff);
    }
}
