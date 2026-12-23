package org.farm2.perf.analysis.utils;

import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.analysis.dto.PerfAnalysisTrend;
import org.farm2.perf.engine.model.grade.GradeDef;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.service.impl.GradeTreeParser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 同项目历史趋势的纯计算；输入必须已经按 (ENDDATE,PUBLISHTIME,ID) 升序。
 * 图例以时间序最后一个周期（最新已发布周期）的冻结等次为基准，按 key 对齐历史：
 * 最新方案新增档在老周期留空断点、已取消档不进图例（各周期 grades 仍全量保留）、
 * 同 key 改名只打 renamed 标记不拦截；基准自身不定档时不展示结构图，平均分趋势不受影响。
 */
public final class PerfAnalysisTrendCalculator {
    private PerfAnalysisTrendCalculator() {
    }

    public static PerfAnalysisTrend calculate(String currentCycleId, String projectName,
                                              List<PerfAnalysisQueryRows.CycleAggregate> history,
                                              List<PerfAnalysisQueryRows.CycleGradeCount> gradeCounts) {
        Map<String, Map<String, Long>> countsByCycle = new LinkedHashMap<>();
        for (PerfAnalysisQueryRows.CycleGradeCount row : gradeCounts) {
            String grade = blankToNull(row.getGrade());
            if (grade == null) {
                throw new RuntimeException("历史等次聚合出现空档，无法生成结构趋势");
            }
            countsByCycle.computeIfAbsent(row.getCycleId(), key -> new LinkedHashMap<>())
                    .merge(grade, row.getCount(), Long::sum);
        }
        PerfAnalysisTrend result = new PerfAnalysisTrend();
        result.setCycleId(currentCycleId);
        result.setProjectName(projectName);
        if (history.isEmpty()) {
            throw new RuntimeException("当前周期不在同项目已发布周期范围内，无法生成历史趋势");
        }

        // 基准＝最新已发布周期（输入末位），与入口周期是谁无关：同一项目任何入口看到的图例、颜色、口径一致。
        PerfAnalysisQueryRows.CycleAggregate baselineAggregate = history.get(history.size() - 1);
        boolean baselineNoGrade = isTrue(baselineAggregate.getNoGradeFlag());
        List<GradeDef> baselineGrades = List.of();
        Map<String, String> baselineNameByKey = Map.of();
        if (!baselineNoGrade) {
            GradeEnvelope baselineEnvelope = parseEnvelope(baselineAggregate, "最新周期");
            baselineGrades = sortedDefinitions(baselineEnvelope);
            if (baselineGrades.isEmpty()) {
                throw new RuntimeException("最新周期冻结等次字典为空：" + baselineAggregate.getCycleName());
            }
            baselineNameByKey = new LinkedHashMap<>();
            for (GradeDef definition : baselineGrades) {
                baselineNameByKey.put(definition.getKey(), definition.getName());
            }
        }

        boolean foundCurrent = false;
        for (int index = 0; index < history.size(); index++) {
            PerfAnalysisQueryRows.CycleAggregate aggregate = history.get(index);
            PerfAnalysisTrend.CyclePoint point = new PerfAnalysisTrend.CyclePoint();
            point.setCycleId(aggregate.getCycleId());
            point.setCycleName(aggregate.getCycleName());
            point.setBeginDate(aggregate.getBeginDate());
            point.setEndDate(aggregate.getEndDate());
            point.setPublishTime(aggregate.getPublishTime());
            point.setCurrent(currentCycleId.equals(aggregate.getCycleId()));
            foundCurrent = foundCurrent || point.isCurrent();
            point.setNoGrade(isTrue(aggregate.getNoGradeFlag()));
            point.setParticipantCount(aggregate.getParticipantCount());
            point.setScoreCount(aggregate.getScoreCount());
            point.setSpecialCount(aggregate.getSpecialCount());
            point.setGradedCount(point.isNoGrade() ? null : aggregate.getGradedCount());
            point.setAverageScore(PerfAnalysisNumbers.average(aggregate.getScoreSum(), aggregate.getScoreCount()));
            if (index > 0) {
                PerfAnalysisQueryRows.CycleAggregate previousRow = history.get(index - 1);
                PerfAnalysisTrend.CyclePoint previous = result.getCycles().get(index - 1);
                point.setParticipantDelta(aggregate.getParticipantCount() - previousRow.getParticipantCount());
                point.setAverageScoreDelta(PerfAnalysisNumbers.delta(point.getAverageScore(), previous.getAverageScore()));
            }
            fillGrades(point, aggregate,
                    countsByCycle.getOrDefault(aggregate.getCycleId(), Map.of()), baselineNameByKey);
            result.getCycles().add(point);
        }
        if (!foundCurrent) {
            throw new RuntimeException("当前周期不在同项目已发布周期范围内，无法生成历史趋势");
        }

        if (baselineNoGrade) {
            result.setComparable(false);
            result.setStructureGrades(List.of());
            result.setStructureMessage(buildNoBaselineMessage(result.getCycles()));
        } else {
            result.setComparable(true);
            result.setStructureGrades(baselineGrades.stream()
                    .map(grade -> new PerfAnalysisTrend.GradeItem(grade.getKey(), grade.getName(), grade.getSort()))
                    .toList());
            result.setStructureMessage(buildStructureMessage(result.getCycles(), baselineGrades));
        }
        return result;
    }

    /** 各周期保留自己的全量冻结档（含最新方案已取消的档）；renamed 仅标记名称差异，不改变 key 身份。 */
    private static void fillGrades(PerfAnalysisTrend.CyclePoint point,
                                   PerfAnalysisQueryRows.CycleAggregate aggregate,
                                   Map<String, Long> counts,
                                   Map<String, String> baselineNameByKey) {
        if (point.isNoGrade()) {
            if (!counts.isEmpty()) {
                throw new RuntimeException("不定档周期存在等次结果，无法生成历史趋势：" + point.getCycleName());
            }
            return;
        }
        GradeEnvelope envelope = parseEnvelope(aggregate, "历史周期");
        List<GradeDef> definitions = sortedDefinitions(envelope);
        if (definitions.isEmpty()) {
            throw new RuntimeException("历史周期冻结等次字典为空：" + point.getCycleName());
        }
        long total = 0;
        for (GradeDef definition : definitions) {
            long count = counts.getOrDefault(definition.getKey(), 0L);
            PerfAnalysisTrend.GradeValue value = new PerfAnalysisTrend.GradeValue();
            value.setKey(definition.getKey());
            value.setName(definition.getName());
            value.setSort(definition.getSort());
            value.setCount(count);
            value.setPercentage(PerfAnalysisNumbers.percentage(count, aggregate.getGradedCount()));
            String baselineName = baselineNameByKey.get(definition.getKey());
            value.setRenamed(baselineName != null && !baselineName.equals(definition.getName()));
            point.getGrades().add(value);
            total += count;
        }
        for (String actualGrade : counts.keySet()) {
            if (actualGrade == null || !envelope.getGrades().containsKey(actualGrade)) {
                throw new RuntimeException("历史结果包含冻结等次字典之外的档位：" + actualGrade);
            }
        }
        // 全量冻结档（含不进图例的旧档）人数之和仍须等于定档总人数，数据损坏照常 fail-fast。
        if (total != aggregate.getGradedCount()) {
            throw new RuntimeException("历史周期等次人数与进入定档人数不一致：" + point.getCycleName());
        }
    }

    /** 按基准 key 集合 diff 各周期，产出给人看的结构变化说明；无差异时回到简洁口径。 */
    private static String buildStructureMessage(List<PerfAnalysisTrend.CyclePoint> cycles,
                                                List<GradeDef> baselineGrades) {
        Map<String, String> baselineNames = new LinkedHashMap<>();
        for (GradeDef grade : baselineGrades) {
            baselineNames.put(grade.getKey(), grade.getName());
        }
        Set<String> baselineKeys = baselineNames.keySet();
        LinkedHashSet<String> missingKeys = new LinkedHashSet<>();
        LinkedHashSet<String> droppedKeys = new LinkedHashSet<>();
        Map<String, String> droppedNames = new HashMap<>();
        LinkedHashSet<String> renamedKeys = new LinkedHashSet<>();
        List<String> noGradeCycleNames = new ArrayList<>();
        for (PerfAnalysisTrend.CyclePoint cycle : cycles) {
            if (cycle.isNoGrade()) {
                noGradeCycleNames.add(cycle.getCycleName());
                continue;
            }
            Set<String> cycleKeys = new LinkedHashSet<>();
            for (PerfAnalysisTrend.GradeValue grade : cycle.getGrades()) {
                cycleKeys.add(grade.getKey());
                if (grade.isRenamed()) {
                    renamedKeys.add(grade.getKey());
                }
                if (!baselineKeys.contains(grade.getKey())) {
                    droppedKeys.add(grade.getKey());
                    droppedNames.putIfAbsent(grade.getKey(), grade.getName());
                }
            }
            for (String baselineKey : baselineKeys) {
                if (!cycleKeys.contains(baselineKey)) {
                    missingKeys.add(baselineKey);
                }
            }
        }
        List<String> parts = new ArrayList<>();
        if (!noGradeCycleNames.isEmpty()) {
            parts.add("周期「" + String.join("、", noGradeCycleNames) + "」为不定档，等次结构留空，平均分趋势照常展示");
        }
        if (!missingKeys.isEmpty()) {
            parts.add("等次 " + joinNamedKeys(missingKeys, baselineNames)
                    + " 为最新方案新增，早期未设置的周期留空断点");
        }
        if (!droppedKeys.isEmpty()) {
            parts.add("等次 " + joinNamedKeys(droppedKeys, droppedNames)
                    + " 已在最新方案取消，不进入图例，对应周期悬停可查原档位人数");
        }
        if (!renamedKeys.isEmpty()) {
            parts.add("等次 " + joinNamedKeys(renamedKeys, baselineNames)
                    + " 在部分历史周期名称不同，悬停显示各期原名，对比仍按同一等次 key");
        }
        if (parts.isEmpty()) {
            return "各周期等次结构一致，按进入定档人数占比比较";
        }
        return String.join("；", parts) + "；图例与排序以最新周期为准";
    }

    private static String buildNoBaselineMessage(List<PerfAnalysisTrend.CyclePoint> cycles) {
        boolean hasGradedHistory = cycles.stream().anyMatch(cycle -> !cycle.isNoGrade());
        if (hasGradedHistory) {
            return "最新周期为不定档，等次结构图不展示；历史定档周期可逐期钻取，平均分趋势仍可查看";
        }
        return "本项目各周期均为不定档，无等次结构；平均分趋势仍可查看";
    }

    private static String joinNamedKeys(Set<String> keys, Map<String, String> names) {
        return keys.stream()
                .map(key -> key + "·" + names.getOrDefault(key, key))
                .reduce((left, right) -> left + "、" + right)
                .orElse("");
    }

    private static GradeEnvelope parseEnvelope(PerfAnalysisQueryRows.CycleAggregate aggregate, String scope) {
        if (aggregate.getGradeJson() == null || aggregate.getGradeJson().isBlank()) {
            throw new RuntimeException(scope + "冻结等次配置为空：" + aggregate.getCycleName());
        }
        return GradeTreeParser.parse(aggregate.getGradeJson());
    }

    private static List<GradeDef> sortedDefinitions(GradeEnvelope envelope) {
        return envelope.getGrades().values().stream()
                .sorted(Comparator.comparingInt(GradeDef::getSort).thenComparing(GradeDef::getKey))
                .toList();
    }

    private static boolean isTrue(String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
