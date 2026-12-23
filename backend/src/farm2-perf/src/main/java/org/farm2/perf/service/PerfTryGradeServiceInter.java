package org.farm2.perf.service;

import java.util.Map;

/**
 * 编辑现场测试·等次试算（P3-F4，详设 §2.3/§11）：全员算分→按 distScope 分段冻结 R0→
 * PerfGradeEngine 递归定档，纯内存零落库零事件。
 *
 * @author farm2-perf
 */
public interface PerfTryGradeServiceInter {

    /**
     * @param projectId     项目（防跨项目套）
     * @param tdataId       测试数据套
     * @param gradeOverride 临编覆盖信封（null=用已保存 GRADEJSON；非空先过保存闸）
     * @param force         true=跳过叶子完整性预检（预演缺值场景）
     */
    Map<String, Object> trygrade(String projectId, String tdataId, String gradeOverride, boolean force);
}
