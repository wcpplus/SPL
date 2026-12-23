package org.farm2.perf.dto.interview;

import lombok.Data;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;

/**
 * P7-2 点评人视角的考核结果聚合视图（GET /api/perfinterview/participants/{id}/result）。
 *
 * <p>记录级授权：仅本条点评面谈记录的点评人可获取（服务层硬校 INTERVIEWERKEY），
 * 不需要 perfAnalysis.view（147）大权。result 与 147 通道同算法同白名单，
 * 但<b>逐票评价行（scoreRows/sharedRows）与附件元数据已剥离</b>——点评人只看
 * 「结果是什么」（总分/等次/排名/组级算分/本人动态指标），看不到每张票谁打的；
 * dynRows（本人动态指标正式行）保留。history 为同方案历次走势（含已归档周期）。
 *
 * @author farm2-perf
 */
@Data
public class PerfInterviewResultView {

    /** 本场完整结果（票行已剥离的白名单视图） */
    private PerfMineResultView result;

    /** 同方案历次考核走势（points＋gradeScale，空序列时 points 为空表） */
    private PerfMineHistoryView history;
}
