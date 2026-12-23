package org.farm2.perf.service;

import java.util.Map;

/**
 * 编辑现场测试·运算（P3-F6a，详设 §2.3）：读测试表→SchemeSnapshotLoader/TicketNormalizer/
 * TdataRuntimeDataProvider→引擎，纯内存零落库零事件——每次运算即预演一次 P4 真实装载。
 *
 * @author farm2-perf
 */
public interface PerfTryCalcServiceInter {

    /**
     * 组级运算（评价组=本组票；聚合组/根组=子树叶子数据按人汇总）。
     *
     * @param projectId 项目（防跨项目套/组）
     * @param tdataId   测试数据套（锁定卡内当前显示套）
     * @param groupId   目标组
     * @param force     true=跳过聚合完整性预检（预演缺值场景，结果逐人 pending）
     * @return 详见 P3-详设 §2.3（persons/driftWarnings/coverage，字段名对齐 EngineOutput）
     */
    Map<String, Object> trycalc(String projectId, String tdataId, String groupId, boolean force);
}
