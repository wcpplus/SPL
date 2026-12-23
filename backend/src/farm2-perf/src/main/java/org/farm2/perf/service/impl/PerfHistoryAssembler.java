package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.PerfGradeItem;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 历次考核结果装配器：本人结果窗（/api/perfresult/history）与用户详情绩效 tab
 * （/api/perfanal/person/history）两条只读通道共用同一套行→图点、快照→标尺逻辑，
 * 避免分组/翻译/断档规则两处漂移。不重算、不写库，成绩全部取 PERF_SHEET 发布落库值。
 *
 * @author farm2-perf
 */
@Component
public class PerfHistoryAssembler {

    private final PerfCycleDao cycleDao;
    private final ConfSnapshotParser snapshotParser;

    public PerfHistoryAssembler(PerfCycleDao cycleDao, ConfSnapshotParser snapshotParser) {
        this.cycleDao = cycleDao;
        this.snapshotParser = snapshotParser;
    }

    /** 装配产物：图点序列（沿用入参行序）＋周期快照映射（供调用方解析各组统一标尺） */
    public record HistoryAssembly(List<PerfMineHistoryPoint> points,
                                  Map<String, PerfCycle> snapshotMap) {
    }

    /**
     *  mapper 行 → 图点：批量加载 CONFJSON 快照（含归档周期，主档在线保留），
     *  等次名按各周期冻结字典翻译，单周期快照损坏只回落原始 key、不拖垮整条线。
     */
    public HistoryAssembly assemble(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return new HistoryAssembly(List.of(), Map.of());
        }
        List<String> cycleIds = rows.stream()
                .map(r -> String.valueOf(r.get("CYCLEID"))).distinct().toList();
        Map<String, PerfCycle> snapshotMap = new HashMap<>();
        for (PerfCycle snapshotCycle : cycleDao.findSnapshotsByIds(cycleIds)) {
            snapshotMap.put(snapshotCycle.getId(), snapshotCycle);
        }
        List<PerfMineHistoryPoint> points = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            PerfMineHistoryPoint point = new PerfMineHistoryPoint();
            point.setCycleId(str(row.get("CYCLEID")));
            point.setCycleName(str(row.get("CYCLENAME")));
            point.setCstate(str(row.get("CSTATE")));
            point.setArchived("1".equals(str(row.get("ARCHSTATE"))));
            point.setBeginDate(str(row.get("BEGINDATE")));
            point.setEndDate(str(row.get("ENDDATE")));
            point.setSheetId(str(row.get("SHEETID")));
            point.setTotalscore(decimal(row.get("TOTALSCORE")));
            String grade = blankToNull(str(row.get("GRADE")));
            point.setGrade(grade);
            point.setRankNo(longValue(row.get("RANKNO")));
            String exempttype = str(row.get("EXEMPTTYPE"));
            point.setSpecial(StringUtils.isNotBlank(exempttype) && !"0".equals(exempttype));
            point.setGradeName(resolveGradeName(snapshotMap.get(point.getCycleId()), grade));
            points.add(point);
        }
        return new HistoryAssembly(points, snapshotMap);
    }

    /**
     * 统一等次标尺：取给定周期（约定为序列/分组内最新周期）冻结字典，按 sort 升序；
     * 不定档项目、快照缺失或损坏返回空表，调用方据此只画分数线。
     */
    public List<PerfMineHistoryView.GradeScaleItem> gradeScaleOf(PerfCycle latestCycle) {
        if (latestCycle == null) {
            return List.of();
        }
        try {
            ConfSnapshot snapshot = snapshotParser.parse(latestCycle);
            List<PerfGradeItem> grades = PerfGradeOptionUtils.gradeItems(snapshot);
            List<PerfMineHistoryView.GradeScaleItem> scale = new ArrayList<>(grades.size());
            for (PerfGradeItem grade : grades) {
                PerfMineHistoryView.GradeScaleItem item = new PerfMineHistoryView.GradeScaleItem();
                item.setKey(grade.getKey());
                item.setName(grade.getName());
                item.setColor(grade.getColor());
                item.setSort(grade.getSort());
                scale.add(item);
            }
            return scale;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** 单周期快照缺失/损坏不拖垮整条历史线：等次名回落原始 key（grade 为 null 时返回 null） */
    private String resolveGradeName(PerfCycle snapshotCycle, String grade) {
        if (snapshotCycle == null) {
            return grade;
        }
        try {
            ConfSnapshot snapshot = snapshotParser.parse(snapshotCycle);
            boolean noGrade = snapshot.getProject() != null && snapshot.getProject().isNoGrade();
            return PerfGradeOptionUtils.displayName(noGrade, grade,
                    PerfGradeOptionUtils.gradeNameMap(snapshot));
        } catch (RuntimeException e) {
            return grade;
        }
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String blankToNull(String value) {
        return StringUtils.isBlank(value) ? null : value;
    }

    private static BigDecimal decimal(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof BigDecimal bd ? bd : new BigDecimal(String.valueOf(value));
    }

    private static Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof Number n ? n.longValue() : Long.valueOf(String.valueOf(value));
    }
}
