package org.farm2.perf.dto.result;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 本人历次考核结果视图（GET /api/perfresult/history）。
 *
 * <p>points 为跨周期成绩序列（含已归档，考核期间升序）；gradeScale 是统一等次标尺，
 * 取序列中最新一个周期冻结的等次字典——各周期方案档位可能不同，折线图等次线只统计
 * grade key 落在该标尺内的历史点，对不上的周期断档不连线。
 * 最新周期为不定档项目或快照损坏时 gradeScale 为空表，前端只画分数线。
 *
 * @author farm2-perf
 */
@Data
public class PerfMineHistoryView {

    /** 历次结果点（考核期间升序；只含已落库总分的考核表） */
    private List<PerfMineHistoryPoint> points = new ArrayList<>();

    /** 最新周期等次字典（统一标尺，按 sort 升序，sort=1 为最高档） */
    private List<GradeScaleItem> gradeScale = new ArrayList<>();

    /** 等次标尺单项（源自最新周期 GRADEJSON.grades） */
    @Data
    public static class GradeScaleItem {
        private String key;
        private String name;
        /** 展示色 #rrggbb，可空 */
        private String color;
        private Integer sort;
    }
}
