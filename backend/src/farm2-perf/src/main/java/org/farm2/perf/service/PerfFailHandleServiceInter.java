package org.farm2.perf.service;

import org.farm2.perf.dto.cycle.PerfFailHandleResult;

import java.util.List;

/**
 * 失败台账人工处置服务（F2a-3）：指派/人工跳过/恢复，均限开窗中评价组。
 *
 * @author farm2-perf
 */
public interface PerfFailHandleServiceInter {

    /**
     * 指派评价人（FSTATE 1/2→2）：逐人建评价任务，支持多人与追加；
     * 停用/离职/接口账号硬拒，撞 TSTATE=4 关闭任务走重新开启，已存在任务幂等。
     */
    PerfFailHandleResult assign(String failId, List<String> raterKeys);

    /**
     * 人工跳过（FSTATE 1/2→3）：撤未交真人任务并补 NONE 占位，已交任务硬拦。
     */
    PerfFailHandleResult skip(String failId);

    /**
     * 人工跳过恢复（FSTATE 3→1）：撤 NONE 占位回待处理；SYSTEM 自动行硬拒。
     */
    PerfFailHandleResult revive(String failId);
}
