package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.event.PerfCycleStageEmitter;
import org.springframework.stereotype.Service;

/**
 * P8-2 周期阶段推进收口器：把"条件 UPDATE + 成功才发 EXECUTION_ENTER 事件"集中一处，
 * 杜绝 2→3 五个入口各自接发射点导致的重复/遗漏。
 *
 * <p>唯一发射判据是推进 SQL 的原子返值：返 1=本调用真实推进了周期状态，发事件；
 * 返 0=周期已被并发/前置路径推进（幂等），静默不发。无活动事务（force/scan 场景）时
 * 事件走总线直接入队，有事务时 afterCommit 入队，两路径都在 UPDATE 成功之后，无幻事件。
 *
 * <p>依赖方向只有 dao/mapper + 阶段发射器，不反向依赖 Confirm/Scan/Sheet/Cycle 业务 Service，
 * 不引入循环依赖；Scan"编译期断掉 force 误用"的纪律不受影响（本类只暴露安全语句与受控强制语句）。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfCycleStageAdvancer {

    private final PerfCycleMapper perfCycleMapper;
    private final PerfCycleDao perfCycleDao;
    private final PerfCycleStageEmitter stageEmitter;

    public PerfCycleStageAdvancer(PerfCycleMapper perfCycleMapper,
                                  PerfCycleDao perfCycleDao,
                                  PerfCycleStageEmitter stageEmitter) {
        this.perfCycleMapper = perfCycleMapper;
        this.perfCycleDao = perfCycleDao;
        this.stageEmitter = stageEmitter;
    }

    /**
     * 安全推进路径（签字齐自动、扫描器兜底、特殊处理回流/移除自愈共用）：
     * NOT EXISTS 原子语句，尚有未确认表返 0（幂等静默），全签齐返 1 才发 EXECUTION_ENTER。
     *
     * @return 推进行数 0/1，原样回传供调用方保持既有判断
     */
    public int tryEnterExecutionByAllConfirmed(String cycleId, String now) {
        int moved = perfCycleMapper.advanceCycleIfAllConfirmed(cycleId, now);
        if (moved == 1) {
            emitExecutionEnter(cycleId);
        }
        return moved;
    }

    /**
     * 管理员强制推进路径：仅 CSTATE='2' 可推，返 0=周期不在确认态（调用方按既有语义报错），
     * 返 1 发 EXECUTION_ENTER。
     *
     * @return 推进行数 0/1，原样回传
     */
    public int forceEnterExecution(String cycleId, String now, String editor) {
        int moved = perfCycleMapper.forceAdvanceCycle(cycleId, now, editor);
        if (moved == 1) {
            emitExecutionEnter(cycleId);
        }
        return moved;
    }

    private void emitExecutionEnter(String cycleId) {
        try {
            PerfCycle cycle = perfCycleDao.findById(cycleId);
            if (cycle != null) {
                stageEmitter.emitExecutionEnter(cycle);
            }
        } catch (Exception e) {
            //推进已成功落库，事件失败只记日志不回滚业务（发射器内部也有 try/catch，双保险）
            log.error("EXECUTION_ENTER 阶段事件收口失败 cycle={}", cycleId, e);
        }
    }
}
