package org.farm2.perf.analysis.dto;

import lombok.Data;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;

import java.util.ArrayList;
import java.util.List;

/**
 * 人员历次考核结果视图（GET /api/perfanal/person/history，用户详情「绩效考核」tab）。
 *
 * <p>按考核方案（PERF_PROJECT）分组：同项目下历次周期归为一组，组内 points 按考核期间升序，
 * gradeScale 取该组最新周期冻结字典作统一等次标尺。点结构与本人结果窗同源，前端直接复用双轴图。
 * 权限口径：本人零门槛；查他人须持 perfAnalysis.view（服务层硬闸，前端 tab 同尺显隐）。
 *
 * @author farm2-perf
 */
@Data
public class PerfPersonHistoryView {

    /** 被查人姓名（取首条考核表快照名） */
    private String targetName;

    /** 方案分组（按人员首次参与该方案的时间先后排列） */
    private List<ProjectGroup> groups = new ArrayList<>();

    /** 单个考核方案（项目）下的历次结果 */
    @Data
    public static class ProjectGroup {
        private String projectId;
        private String projectName;
        /** 组内周期结果点（考核期间升序，含已归档周期） */
        private List<PerfMineHistoryPoint> points = new ArrayList<>();
        /** 组内统一等次标尺（最新周期字典，空表=不定档，前端只画分数线） */
        private List<PerfMineHistoryView.GradeScaleItem> gradeScale = new ArrayList<>();
    }
}
