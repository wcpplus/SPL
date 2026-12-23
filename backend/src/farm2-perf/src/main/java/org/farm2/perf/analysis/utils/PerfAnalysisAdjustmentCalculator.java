package org.farm2.perf.analysis.utils;

import org.farm2.perf.analysis.dto.PerfAnalysisAdjustment;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.engine.model.grade.GradeDef;
import org.farm2.perf.engine.model.grade.GradeEnvelope;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 三种结果调整口径共用的纯计算。
 * 全程=基线→当前正式结果；校准=基线→最后校准；申诉=最后校准→申诉后结果。
 */
public final class PerfAnalysisAdjustmentCalculator {
    public static final String UP = "UP";
    public static final String DOWN = "DOWN";
    public static final String ENTER_GRADE = "ENTER_GRADE";
    public static final String EXIT_GRADE = "EXIT_GRADE";
    public static final String UNCHANGED = "UNCHANGED";

    private PerfAnalysisAdjustmentCalculator() {
    }

    public static PerfAnalysisAdjustment calculate(
            List<PerfAnalysisQueryRows.AdjustmentFact> facts, GradeEnvelope envelope) {
        PerfAnalysisAdjustment result = new PerfAnalysisAdjustment();
        accumulate(result.getFull(), facts, envelope, PerfAnalysisAdjustment.SCOPE_FULL);
        accumulate(result.getCalibration(), facts, envelope, PerfAnalysisAdjustment.SCOPE_CALIBRATION);
        accumulate(result.getAppeal(), facts, envelope, PerfAnalysisAdjustment.SCOPE_APPEAL);
        result.setParticipantCount(result.getFull().getParticipantCount());
        return result;
    }

    /** 真实 NONE 等次 key 与空等次严格分开；方向只按冻结 sort 判断。 */
    public static String direction(String fromGrade, String toGrade, GradeEnvelope envelope) {
        String from = blankToNull(fromGrade);
        String to = blankToNull(toGrade);
        validateGrade(from, envelope);
        validateGrade(to, envelope);
        if (Objects.equals(from, to)) {
            return UNCHANGED;
        }
        if (from == null) {
            return ENTER_GRADE;
        }
        if (to == null) {
            return EXIT_GRADE;
        }
        return envelope.getGrades().get(to).getSort() < envelope.getGrades().get(from).getSort() ? UP : DOWN;
    }

    private static void accumulate(PerfAnalysisAdjustment.View view,
                                   List<PerfAnalysisQueryRows.AdjustmentFact> facts,
                                   GradeEnvelope envelope, String scope) {
        Map<Endpoint, Map<Endpoint, Long>> matrix = new LinkedHashMap<>();
        for (PerfAnalysisQueryRows.AdjustmentFact fact : facts) {
            if (fact.getCount() < 0) {
                throw new RuntimeException("结果调整聚合计数不能为负数");
            }
            String from;
            String to;
            switch (scope) {
                case PerfAnalysisAdjustment.SCOPE_FULL -> {
                    from = fact.getBaselineGrade();
                    to = fact.getFinalGrade();
                }
                case PerfAnalysisAdjustment.SCOPE_CALIBRATION -> {
                    from = fact.getBaselineGrade();
                    to = fact.getCalibrationGrade();
                }
                case PerfAnalysisAdjustment.SCOPE_APPEAL -> {
                    from = fact.getCalibrationGrade();
                    to = fact.getFinalGrade();
                }
                default -> throw new RuntimeException("未知结果调整口径：" + scope);
            }
            from = blankToNull(from);
            to = blankToNull(to);
            String direction = direction(from, to, envelope);
            long count = fact.getCount();
            view.setParticipantCount(view.getParticipantCount() + count);
            switch (direction) {
                case UP -> view.setUpCount(view.getUpCount() + count);
                case DOWN -> view.setDownCount(view.getDownCount() + count);
                case ENTER_GRADE -> view.setEnterGradeCount(view.getEnterGradeCount() + count);
                case EXIT_GRADE -> view.setExitGradeCount(view.getExitGradeCount() + count);
                case UNCHANGED -> view.setUnchangedCount(view.getUnchangedCount() + count);
                default -> throw new IllegalStateException("未知迁移方向：" + direction);
            }
            matrix.computeIfAbsent(new Endpoint(from), key -> new LinkedHashMap<>())
                    .merge(new Endpoint(to), count, Long::sum);
        }
        view.setChangeCount(view.getUpCount() + view.getDownCount()
                + view.getEnterGradeCount() + view.getExitGradeCount());
        buildMatrix(view, matrix, envelope);
    }

    private static void buildMatrix(PerfAnalysisAdjustment.View view,
                                    Map<Endpoint, Map<Endpoint, Long>> matrix,
                                    GradeEnvelope envelope) {
        boolean hasUngradedColumn = matrix.values().stream()
                .anyMatch(row -> row.keySet().stream().anyMatch(endpoint -> endpoint.key() == null));
        List<Endpoint> columns = new ArrayList<>();
        envelope.getGrades().keySet().forEach(key -> columns.add(new Endpoint(key)));
        if (hasUngradedColumn) {
            columns.add(new Endpoint(null));
        }
        List<Endpoint> rows = new ArrayList<>(matrix.keySet());
        rows.sort(endpointComparator(envelope));
        for (Endpoint from : rows) {
            PerfAnalysisAdjustment.Row row = new PerfAnalysisAdjustment.Row();
            row.setFrom(option(from, envelope));
            Map<Endpoint, Long> targets = matrix.get(from);
            row.setTotalCount(targets.values().stream().mapToLong(Long::longValue).sum());
            for (Endpoint to : columns) {
                PerfAnalysisAdjustment.Cell cell = new PerfAnalysisAdjustment.Cell();
                cell.setTo(option(to, envelope));
                cell.setCount(targets.getOrDefault(to, 0L));
                cell.setDirection(direction(from.key(), to.key(), envelope));
                cell.setPercentage(PerfAnalysisNumbers.percentage(cell.getCount(), row.getTotalCount()));
                row.getCells().add(cell);
            }
            view.getRows().add(row);
        }
        view.setColumns(columns.stream().map(endpoint -> option(endpoint, envelope)).toList());
    }

    private static Comparator<Endpoint> endpointComparator(GradeEnvelope envelope) {
        return Comparator.comparing((Endpoint endpoint) -> endpoint.key() == null)
                .thenComparing(endpoint -> endpoint.key() == null ? Integer.MAX_VALUE
                        : envelope.getGrades().get(endpoint.key()).getSort())
                .thenComparing(Endpoint::key, Comparator.nullsLast(Comparator.naturalOrder()));
    }

    private static PerfAnalysisAdjustment.GradeOption option(Endpoint endpoint, GradeEnvelope envelope) {
        if (endpoint.key() == null) {
            return new PerfAnalysisAdjustment.GradeOption(null, "未定档", true);
        }
        GradeDef grade = envelope.getGrades().get(endpoint.key());
        return new PerfAnalysisAdjustment.GradeOption(grade.getKey(), grade.getName(), false);
    }

    private static void validateGrade(String grade, GradeEnvelope envelope) {
        if (grade != null && !envelope.getGrades().containsKey(grade)) {
            throw new RuntimeException("结果包含冻结等次字典之外的档位：" + grade);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** null 只表示未定档；字符串 NONE 仍是正常等次 key。 */
    private record Endpoint(String key) {
        private Endpoint {
            key = blankToNull(key);
        }
    }
}
