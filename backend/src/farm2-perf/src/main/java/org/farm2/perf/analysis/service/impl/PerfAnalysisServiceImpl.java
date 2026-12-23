package org.farm2.perf.analysis.service.impl;

import org.farm2.perf.analysis.dao.PerfAnalysisMapper;
import org.farm2.perf.analysis.dto.PerfAnalysisAdjustment;
import org.farm2.perf.analysis.dto.PerfAnalysisDistribution;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillQuery;
import org.farm2.perf.analysis.dto.PerfAnalysisDrillResult;
import org.farm2.perf.analysis.dto.PerfAnalysisOverview;
import org.farm2.perf.analysis.dto.PerfAnalysisPerson;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;
import org.farm2.perf.analysis.dto.PerfAnalysisTrend;
import org.farm2.perf.analysis.dto.PerfPersonHistoryView;
import org.farm2.perf.analysis.service.PerfAnalysisServiceInter;
import org.farm2.perf.analysis.utils.PerfAnalysisAdjustmentCalculator;
import org.farm2.perf.analysis.utils.PerfAnalysisNumbers;
import org.farm2.perf.analysis.utils.PerfAnalysisSegmentNames;
import org.farm2.perf.analysis.utils.PerfAnalysisTrendCalculator;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.result.PerfMineHistoryPoint;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.engine.model.grade.GradeDef;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.service.impl.ConfSnapshotParser;
import org.farm2.perf.service.impl.GradeTreeParser;
import org.farm2.perf.service.impl.PerfHistoryAssembler;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** P6-3 只读装配；不重算、不写库、不发事件或消息。 */
@Service
@Transactional(readOnly = true)
public class PerfAnalysisServiceImpl implements PerfAnalysisServiceInter {
    private final PerfCycleDao perfCycleDao;
    private final PerfAnalysisMapper analysisMapper;
    private final ConfSnapshotParser confSnapshotParser;
    private final PerfSheetMapper sheetMapper;
    private final PerfHistoryAssembler historyAssembler;
    private final PerfSheetDao sheetDao;

    public PerfAnalysisServiceImpl(PerfCycleDao perfCycleDao,
                                   PerfAnalysisMapper analysisMapper,
                                   ConfSnapshotParser confSnapshotParser,
                                   PerfSheetMapper sheetMapper,
                                   PerfHistoryAssembler historyAssembler,
                                   PerfSheetDao sheetDao) {
        this.perfCycleDao = perfCycleDao;
        this.analysisMapper = analysisMapper;
        this.confSnapshotParser = confSnapshotParser;
        this.sheetMapper = sheetMapper;
        this.historyAssembler = historyAssembler;
        this.sheetDao = sheetDao;
    }

    @Override
    public PerfAnalysisOverview overview(String cycleId) {
        CycleContext context = loadPublishedCycle(cycleId);
        List<PerfAnalysisQueryRows.CycleAggregate> history =
                analysisMapper.aggregatePublishedCycles(context.cycle().getProjectid());
        int currentIndex = -1;
        for (int i = 0; i < history.size(); i++) {
            if (context.cycle().getId().equals(history.get(i).getCycleId())) {
                currentIndex = i;
                break;
            }
        }
        if (currentIndex < 0) {
            throw new RuntimeException("当前周期不在同项目已发布周期范围内，无法生成分析摘要");
        }
        PerfAnalysisQueryRows.CycleAggregate current = history.get(currentIndex);
        PerfAnalysisOverview result = new PerfAnalysisOverview();
        result.setCycleId(context.cycle().getId());
        result.setCycleName(context.cycle().getName());
        result.setProjectId(context.cycle().getProjectid());
        result.setProjectName(context.project().getName());
        result.setBeginDate(context.cycle().getBegindate());
        result.setEndDate(context.cycle().getEnddate());
        result.setPublishTime(context.cycle().getPublishtime());
        result.setNoGrade(context.noGrade());
        result.setParticipantCount(current.getParticipantCount());
        result.setScoreCount(current.getScoreCount());
        result.setSpecialCount(current.getSpecialCount());
        result.setGradedCount(context.noGrade() ? null : current.getGradedCount());
        result.setAverageScore(PerfAnalysisNumbers.average(current.getScoreSum(), current.getScoreCount()));

        if (currentIndex > 0) {
            PerfAnalysisQueryRows.CycleAggregate previous = history.get(currentIndex - 1);
            result.setPreviousCycleId(previous.getCycleId());
            result.setPreviousCycleName(previous.getCycleName());
            result.setPreviousParticipantCount(previous.getParticipantCount());
            result.setParticipantDelta(current.getParticipantCount() - previous.getParticipantCount());
            result.setPreviousAverageScore(PerfAnalysisNumbers.average(
                    previous.getScoreSum(), previous.getScoreCount()));
            result.setAverageScoreDelta(PerfAnalysisNumbers.delta(
                    result.getAverageScore(), result.getPreviousAverageScore()));
        }

        if (!context.noGrade()) {
            fillCalibrationSummary(result, context);
        }
        return result;
    }

    @Override
    public PerfAnalysisDistribution distribution(String cycleId, String segmentKey) {
        CycleContext context = loadPublishedCycle(cycleId);
        String selectedSegment = blankToNull(segmentKey);
        PerfAnalysisDistribution result = new PerfAnalysisDistribution();
        result.setCycleId(context.cycle().getId());
        result.setNoGrade(context.noGrade());
        result.setSegmentKey(selectedSegment);
        PerfAnalysisQueryRows.FormalStatus formalStatus =
                analysisMapper.countFormalStatus(context.cycle().getId());
        result.setSpecialCount(formalStatus.getSpecialCount());
        if (context.noGrade()) {
            result.setTotals(emptyRow());
            return result;
        }
        result.setGrades(context.envelope().getGrades().values().stream()
                .map(g -> new PerfAnalysisDistribution.GradeItem(g.getKey(), g.getName(), g.getSort()))
                .toList());

        List<PerfAnalysisQueryRows.DistributionAggregate> allAggregates =
                analysisMapper.aggregateDistribution(context.cycle().getId());
        Map<String, List<PerfAnalysisQueryRows.DistributionAggregate>> bySegment = new LinkedHashMap<>();
        for (PerfAnalysisQueryRows.DistributionAggregate aggregate : allAggregates) {
            bySegment.computeIfAbsent(aggregate.getSegmentKey(), key -> new ArrayList<>()).add(aggregate);
        }
        List<PerfAnalysisDistribution.Row> allRows = new ArrayList<>();
        for (Map.Entry<String, List<PerfAnalysisQueryRows.DistributionAggregate>> entry : bySegment.entrySet()) {
            String segmentName = segmentName(context.envelope(), entry.getKey(), entry.getValue().get(0));
            allRows.add(buildRow(entry.getKey(), segmentName, entry.getValue(), context.envelope()));
        }
        allRows.sort(Comparator.comparing(PerfAnalysisDistribution.Row::getSegmentName,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PerfAnalysisDistribution.Row::getSegmentKey, Comparator.nullsLast(Comparator.naturalOrder())));
        result.setSegments(allRows.stream()
                .map(row -> new PerfAnalysisDistribution.SegmentItem(
                        row.getSegmentKey(), row.getSegmentName() == null ? row.getSegmentKey() : row.getSegmentName()))
                .toList());
        long groupedCount = allRows.stream().mapToLong(PerfAnalysisDistribution.Row::getParticipantCount).sum();
        if (groupedCount > formalStatus.getNormalCount()) {
            throw new RuntimeException("分组计算人数超过正常正式参与人数，结果证据存在异常");
        }
        result.setUngroupedCount(formalStatus.getNormalCount() - groupedCount);

        if (selectedSegment != null && !bySegment.containsKey(selectedSegment)) {
            throw new RuntimeException("所选分组在当前周期结果中不存在，请刷新后重试");
        }
        List<PerfAnalysisQueryRows.DistributionAggregate> filtered = selectedSegment == null
                ? allAggregates : allAggregates.stream()
                .filter(row -> selectedSegment.equals(row.getSegmentKey())).toList();
        result.setRows(allRows.stream()
                .filter(row -> selectedSegment == null || selectedSegment.equals(row.getSegmentKey())).toList());
        result.setTotals(buildRow("ALL", "合计", filtered, context.envelope()));
        return result;
    }

    @Override
    public PerfAnalysisAdjustment adjustment(String cycleId) {
        CycleContext context = loadPublishedCycle(cycleId);
        PerfAnalysisQueryRows.FormalStatus formalStatus =
                analysisMapper.countFormalStatus(context.cycle().getId());
        PerfAnalysisAdjustment result = context.noGrade()
                ? new PerfAnalysisAdjustment()
                : PerfAnalysisAdjustmentCalculator.calculate(
                        analysisMapper.aggregateAdjustmentFacts(context.cycle().getId()), context.envelope());
        result.setCycleId(context.cycle().getId());
        result.setNoGrade(context.noGrade());
        result.setSpecialCount(formalStatus.getSpecialCount());
        if (context.noGrade()) {
            result.setParticipantCount(formalStatus.getNormalCount());
        } else if (result.getParticipantCount() != formalStatus.getNormalCount()) {
            throw new RuntimeException("正常参与人数与评价收口基线人数不一致，无法生成结果调整对比");
        }
        return result;
    }

    @Override
    public PerfAnalysisTrend trend(String cycleId) {
        CycleContext context = loadPublishedCycle(cycleId);
        PerfAnalysisTrend result = PerfAnalysisTrendCalculator.calculate(
                context.cycle().getId(), context.project().getName(),
                analysisMapper.aggregatePublishedCycles(context.cycle().getProjectid()),
                analysisMapper.aggregatePublishedGradeCounts(context.cycle().getProjectid()));
        result.setProjectId(context.cycle().getProjectid());
        return result;
    }

    @Override
    public PerfAnalysisDrillResult queryDrill(String cycleId, PerfAnalysisDrillQuery query) {
        String drillType = query == null ? null : blankToNull(query.getDrillType());
        if (drillType == null || !List.of("DISTRIBUTION", "CALIBRATION", "TREND").contains(drillType)) {
            throw new RuntimeException("个人钻取类型只支持 DISTRIBUTION、CALIBRATION、TREND");
        }
        CycleContext context = loadPublishedCycle(cycleId);
        int page = query.getPage() == null ? 1 : query.getPage();
        int pageSize = query.getPageSize() == null ? 20 : query.getPageSize();
        if (page < 1) {
            throw new RuntimeException("页码必须大于等于 1");
        }
        if (pageSize < 1 || pageSize > 100) {
            throw new RuntimeException("每页条数必须在 1~100 之间");
        }
        if (context.noGrade() && !"TREND".equals(drillType)) {
            throw new RuntimeException("本项目不定档，不支持等次个人钻取");
        }
        if ("DISTRIBUTION".equals(drillType)) {
            return queryDistributionDrill(context, query, page, pageSize);
        }
        if ("CALIBRATION".equals(drillType)) {
            return queryAdjustmentDrill(context, query, page, pageSize);
        }
        return queryTrendDrill(context, query, page, pageSize);
    }

    private PerfAnalysisDrillResult queryDistributionDrill(
            CycleContext context, PerfAnalysisDrillQuery query, int page, int pageSize) {
        if (hasAdjustmentFilters(query) || blankToNull(query.getTargetCycleId()) != null) {
            throw new RuntimeException("等次分布钻取不允许携带结果调整或历史周期筛选条件");
        }
        String segmentKey = blankToNull(query.getSegmentKey());
        List<String> gradeKeys = normalizeGradeKeys(query.getGradeKeys(), context.envelope());
        PerfAnalysisDrillResult result = newResultPage(page, pageSize);
        long total = analysisMapper.countDistributionPeople(context.cycle().getId(), segmentKey, gradeKeys);
        result.setTotal(total);
        if (total == 0) {
            return result;
        }
        long offset = (long) (page - 1) * pageSize;
        List<PerfAnalysisQueryRows.PersonRow> rows = analysisMapper.queryDistributionPeople(
                context.cycle().getId(), segmentKey, gradeKeys, pageSize, offset);
        for (PerfAnalysisQueryRows.PersonRow row : rows) {
            result.getRecords().add(toPerson(row, context.envelope()));
        }
        return result;
    }

    private PerfAnalysisDrillResult queryAdjustmentDrill(
            CycleContext context, PerfAnalysisDrillQuery query, int page, int pageSize) {
        if (blankToNull(query.getSegmentKey()) != null || query.getGradeKeys() != null
                || blankToNull(query.getTargetCycleId()) != null) {
            throw new RuntimeException("结果调整钻取不允许携带分布或历史周期筛选条件");
        }
        String scope = blankToNull(query.getScope());
        if (scope == null || !List.of(PerfAnalysisAdjustment.SCOPE_FULL, PerfAnalysisAdjustment.SCOPE_CALIBRATION,
                PerfAnalysisAdjustment.SCOPE_APPEAL).contains(scope)) {
            throw new RuntimeException("结果调整口径只支持 FULL、CALIBRATION、APPEAL");
        }
        List<PerfAnalysisQueryRows.GradePair> pairs = buildAdjustmentPairs(query, context.envelope());
        PerfAnalysisDrillResult result = newResultPage(page, pageSize);
        if (pairs != null && pairs.isEmpty()) {
            return result;
        }
        long total = analysisMapper.countAdjustmentPeople(context.cycle().getId(), scope, pairs);
        result.setTotal(total);
        if (total == 0) {
            return result;
        }
        long offset = (long) (page - 1) * pageSize;
        List<PerfAnalysisQueryRows.PersonRow> rows = analysisMapper.queryAdjustmentPeople(
                context.cycle().getId(), scope, pairs, pageSize, offset);
        for (PerfAnalysisQueryRows.PersonRow row : rows) {
            result.getRecords().add(toAdjustmentPerson(row, context.envelope(), scope));
        }
        return result;
    }

    private PerfAnalysisDrillResult queryTrendDrill(
            CycleContext context, PerfAnalysisDrillQuery query, int page, int pageSize) {
        if (blankToNull(query.getSegmentKey()) != null || query.getGradeKeys() != null
                || hasAdjustmentFilters(query)) {
            throw new RuntimeException("历史人员钻取只允许携带目标周期和分页参数");
        }
        String targetCycleId = blankToNull(query.getTargetCycleId());
        if (targetCycleId == null) {
            throw new RuntimeException("历史人员钻取必须提供目标周期");
        }
        CycleContext target = loadPublishedCycle(targetCycleId);
        if (!context.cycle().getProjectid().equals(target.cycle().getProjectid())) {
            throw new RuntimeException("目标周期不属于当前项目，无法钻取");
        }
        PerfAnalysisDrillResult result = newResultPage(page, pageSize);
        result.setCycleId(target.cycle().getId());
        result.setCycleName(target.cycle().getName());
        result.setBeginDate(target.cycle().getBegindate());
        result.setEndDate(target.cycle().getEnddate());
        result.setPublishTime(target.cycle().getPublishtime());
        long total = analysisMapper.countTrendPeople(targetCycleId);
        result.setTotal(total);
        if (total == 0) {
            return result;
        }
        long offset = (long) (page - 1) * pageSize;
        List<PerfAnalysisQueryRows.PersonRow> rows = analysisMapper.queryTrendPeople(
                targetCycleId, pageSize, offset);
        for (PerfAnalysisQueryRows.PersonRow row : rows) {
            result.getRecords().add(toPerson(row, target.envelope()));
        }
        return result;
    }

    private PerfAnalysisDrillResult newResultPage(int page, int pageSize) {
        PerfAnalysisDrillResult result = new PerfAnalysisDrillResult();
        result.setPage(page);
        result.setPageSize(pageSize);
        return result;
    }

    private void fillCalibrationSummary(PerfAnalysisOverview result, CycleContext context) {
        PerfAnalysisAdjustment adjustment = PerfAnalysisAdjustmentCalculator.calculate(
                analysisMapper.aggregateAdjustmentFacts(context.cycle().getId()), context.envelope());
        long population = adjustment.getParticipantCount();
        long expected = result.getParticipantCount() - result.getSpecialCount();
        if (population != expected) {
            throw new RuntimeException("正常参与人数与评价收口基线人数不一致，无法生成校准净变化");
        }
        PerfAnalysisAdjustment.View calibration = adjustment.getCalibration();
        result.setCalibrationParticipantCount(population);
        result.setUpCount(calibration.getUpCount());
        result.setDownCount(calibration.getDownCount());
        result.setEnterGradeCount(calibration.getEnterGradeCount());
        result.setExitGradeCount(calibration.getExitGradeCount());
        result.setUnchangedCount(calibration.getUnchangedCount());
        result.setChangeCount(calibration.getChangeCount());
    }

    private PerfAnalysisDistribution.Row buildRow(
            String segmentKey, String segmentName, List<PerfAnalysisQueryRows.DistributionAggregate> aggregates,
            GradeEnvelope envelope) {
        PerfAnalysisDistribution.Row row = new PerfAnalysisDistribution.Row();
        row.setSegmentKey(segmentKey);
        row.setSegmentName(segmentName);
        Map<String, Long> counts = new LinkedHashMap<>();
        for (PerfAnalysisQueryRows.DistributionAggregate aggregate : aggregates) {
            row.setParticipantCount(row.getParticipantCount() + aggregate.getParticipantCount());
            row.setUngradedCount(row.getUngradedCount() + aggregate.getUngradedCount());
            String grade = blankToNull(aggregate.getGrade());
            if (grade != null) {
                if (!envelope.getGrades().containsKey(grade)) {
                    throw new RuntimeException("结果包含冻结等次字典之外的档位：" + grade);
                }
                counts.merge(grade, aggregate.getGradedCount(), Long::sum);
                row.setGradedCount(row.getGradedCount() + aggregate.getGradedCount());
            }
        }
        for (String gradeKey : envelope.getGrades().keySet()) {
            long count = counts.getOrDefault(gradeKey, 0L);
            row.getCells().add(new PerfAnalysisDistribution.Cell(gradeKey, count, row.getGradedCount(),
                    PerfAnalysisNumbers.percentage(count, row.getGradedCount())));
        }
        return row;
    }

    private String segmentName(GradeEnvelope envelope, String segmentKey,
                               PerfAnalysisQueryRows.DistributionAggregate aggregate) {
        PerfAnalysisQueryRows.PersonRow representative = new PerfAnalysisQueryRows.PersonRow();
        representative.setSegmentKey(segmentKey);
        representative.setOrgId(aggregate.getOrgId());
        representative.setOrgName(aggregate.getOrgName());
        representative.setPostId(aggregate.getPostId());
        representative.setPostName(aggregate.getPostName());
        return PerfAnalysisSegmentNames.resolve(envelope, representative);
    }

    private PerfAnalysisDistribution.Row emptyRow() {
        PerfAnalysisDistribution.Row row = new PerfAnalysisDistribution.Row();
        row.setSegmentKey("ALL");
        row.setSegmentName("合计");
        return row;
    }

    private PerfAnalysisPerson toPerson(PerfAnalysisQueryRows.PersonRow row, GradeEnvelope envelope) {
        PerfAnalysisPerson person = new PerfAnalysisPerson();
        person.setSheetId(row.getSheetId());
        person.setName(row.getName());
        person.setOrgId(row.getOrgId());
        person.setOrgName(row.getOrgName());
        person.setPostId(row.getPostId());
        person.setPostName(row.getPostName());
        person.setTotalScore(row.getTotalScore());
        String grade = blankToNull(row.getGrade());
        person.setGrade(grade);
        if (grade != null) {
            if (envelope == null) {
                throw new RuntimeException("不定档项目存在等次结果，无法解析个人结果");
            }
            GradeDef def = envelope.getGrades().get(grade);
            if (def == null) {
                throw new RuntimeException("结果包含冻结等次字典之外的档位：" + grade);
            }
            person.setGradeName(def.getName());
        }
        person.setSpecial(!"0".equals(row.getExemptType()));
        person.setRankNo(row.getRankNo());
        person.setRosterSize(row.getRosterSize());
        person.setSegmentKey(row.getSegmentKey());
        person.setSegmentName(envelope == null ? null : PerfAnalysisSegmentNames.resolve(envelope, row));
        return person;
    }

    private boolean hasAdjustmentFilters(PerfAnalysisDrillQuery query) {
        return blankToNull(query.getScope()) != null || blankToNull(query.getDirection()) != null
                || blankToNull(query.getFromGrade()) != null || blankToNull(query.getToGrade()) != null
                || query.getFromUngraded() != null || query.getToUngraded() != null;
    }

    /** 把方向和具体迁移对统一翻译成受控端点组合，SQL 只接收参数，不拼接等次。 */
    private List<PerfAnalysisQueryRows.GradePair> buildAdjustmentPairs(
            PerfAnalysisDrillQuery query, GradeEnvelope envelope) {
        String direction = blankToNull(query.getDirection());
        String fromGrade = blankToNull(query.getFromGrade());
        String toGrade = blankToNull(query.getToGrade());
        boolean fromUngraded = Boolean.TRUE.equals(query.getFromUngraded());
        boolean toUngraded = Boolean.TRUE.equals(query.getToUngraded());
        if ((fromUngraded && fromGrade != null) || (toUngraded && toGrade != null)) {
            throw new RuntimeException("同一端的正常等次与未定档标记不能同时携带");
        }
        boolean hasFrom = fromGrade != null || fromUngraded;
        boolean hasTo = toGrade != null || toUngraded;
        if (hasFrom != hasTo) {
            throw new RuntimeException("具体迁移对必须同时提供起点和终点");
        }
        if (direction != null && hasFrom) {
            throw new RuntimeException("迁移方向与具体迁移对不能同时携带");
        }
        if ((fromGrade != null && !envelope.getGrades().containsKey(fromGrade))
                || (toGrade != null && !envelope.getGrades().containsKey(toGrade))) {
            throw new RuntimeException("钻取等次不在当前周期冻结等次字典中");
        }
        if (hasFrom) {
            return List.of(new PerfAnalysisQueryRows.GradePair(
                    fromGrade, toGrade, fromUngraded, toUngraded));
        }
        if (direction == null) {
            return null;
        }
        if (!List.of(PerfAnalysisAdjustmentCalculator.UP, PerfAnalysisAdjustmentCalculator.DOWN,
                PerfAnalysisAdjustmentCalculator.ENTER_GRADE, PerfAnalysisAdjustmentCalculator.EXIT_GRADE,
                PerfAnalysisAdjustmentCalculator.UNCHANGED).contains(direction)) {
            throw new RuntimeException("未知迁移方向：" + direction);
        }
        List<String> endpoints = new ArrayList<>(envelope.getGrades().keySet());
        endpoints.add(null);
        List<PerfAnalysisQueryRows.GradePair> pairs = new ArrayList<>();
        for (String from : endpoints) {
            for (String to : endpoints) {
                if (direction.equals(PerfAnalysisAdjustmentCalculator.direction(from, to, envelope))) {
                    pairs.add(new PerfAnalysisQueryRows.GradePair(
                            from, to, from == null, to == null));
                }
            }
        }
        return pairs;
    }

    private PerfAnalysisPerson toAdjustmentPerson(PerfAnalysisQueryRows.PersonRow row,
                                                   GradeEnvelope envelope, String scope) {
        PerfAnalysisPerson person = toPerson(row, envelope);
        person.setBaseline(resultPoint(row, row.getBaselineTotalScore(), row.getBaselineGrade(),
                row.getBaselineRankNo(), row.getBaselineRosterSize(), row.getBaselineSegmentKey(), envelope));
        person.setAfterCalibration(resultPoint(row, row.getCalibrationTotalScore(), row.getCalibrationGrade(),
                row.getCalibrationRankNo(), row.getCalibrationRosterSize(), row.getCalibrationSegmentKey(), envelope));
        person.setFinalResult(resultPoint(row, row.getTotalScore(), row.getGrade(),
                row.getRankNo(), row.getRosterSize(), row.getSegmentKey(), envelope));
        person.setCalibrationImpactType(row.getCalibrationImpactType());
        person.setAppealImpactType(row.getAppealImpactType());
        String from = PerfAnalysisAdjustment.SCOPE_APPEAL.equals(scope)
                ? row.getCalibrationGrade() : row.getBaselineGrade();
        String to = PerfAnalysisAdjustment.SCOPE_CALIBRATION.equals(scope)
                ? row.getCalibrationGrade() : row.getGrade();
        person.setAdjustmentDirection(PerfAnalysisAdjustmentCalculator.direction(from, to, envelope));
        return person;
    }

    private PerfAnalysisPerson.ResultPoint resultPoint(
            PerfAnalysisQueryRows.PersonRow source, BigDecimal score, String grade,
            Integer rankNo, Integer rosterSize, String segmentKey, GradeEnvelope envelope) {
        PerfAnalysisPerson.ResultPoint point = new PerfAnalysisPerson.ResultPoint();
        point.setTotalScore(score);
        String normalizedGrade = blankToNull(grade);
        point.setGrade(normalizedGrade);
        if (normalizedGrade != null) {
            GradeDef def = envelope.getGrades().get(normalizedGrade);
            if (def == null) {
                throw new RuntimeException("结果包含冻结等次字典之外的档位：" + normalizedGrade);
            }
            point.setGradeName(def.getName());
        }
        point.setRankNo(rankNo);
        point.setRosterSize(rosterSize);
        point.setSegmentKey(segmentKey);
        PerfAnalysisQueryRows.PersonRow segmentSource = new PerfAnalysisQueryRows.PersonRow();
        segmentSource.setOrgId(source.getOrgId());
        segmentSource.setOrgName(source.getOrgName());
        segmentSource.setPostId(source.getPostId());
        segmentSource.setPostName(source.getPostName());
        segmentSource.setSegmentKey(segmentKey);
        point.setSegmentName(PerfAnalysisSegmentNames.resolve(envelope, segmentSource));
        return point;
    }

    private List<String> normalizeGradeKeys(List<String> requested, GradeEnvelope envelope) {
        if (requested == null) {
            return null;
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String value : requested) {
            String key = blankToNull(value);
            if (key == null || !envelope.getGrades().containsKey(key)) {
                throw new RuntimeException("钻取等次不在当前周期冻结等次字典中");
            }
            keys.add(key);
        }
        return List.copyOf(keys);
    }

    @Override
    public PerfPersonHistoryView personHistory(String targetLogin, String currentLogin, boolean canViewAnalysis) {
        if (StringUtils.isBlank(targetLogin) || StringUtils.isBlank(currentLogin)) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        String target = targetLogin.trim();
        String current = currentLogin.trim();
        //横向越权硬闸：本人零门槛；查他人必须持 perfAnalysis.view（控制器把持有情况传入）
        if (!target.equals(current) && !canViewAnalysis) {
            throw new RuntimeException("无权查看他人考核结果");
        }
        PerfPersonHistoryView view = new PerfPersonHistoryView();
        //SQL 已做 CSTATE=6/7＋OBJKEY＋总分非空三闸，含归档周期；全局按考核期间升序
        List<Map<String, Object>> rows = sheetMapper.listMyHistoryScores(target);
        if (rows.isEmpty()) {
            return view;
        }
        view.setTargetName(asString(rows.get(0).get("OBJNAME")));
        view.setGroups(buildProjectGroups(rows));
        return view;
    }

    @Override
    public PerfMineHistoryView sheetHistory(String sheetId) {
        PerfMineHistoryView view = new PerfMineHistoryView();
        if (StringUtils.isBlank(sheetId)) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        PerfSheet sheet = sheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已失效");
        }
        PerfCycle cycle = perfCycleDao.findById(sheet.getCycleid());
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        //同一人员的全部分组，再过滤出本考核表所属方案；含归档周期，历史线全覆盖
        List<Map<String, Object>> rows = sheetMapper.listMyHistoryScores(sheet.getObjkey());
        if (rows.isEmpty()) {
            return view;
        }
        List<PerfPersonHistoryView.ProjectGroup> groups = buildProjectGroups(rows);
        String targetProjectId = cycle.getProjectid();
        PerfPersonHistoryView.ProjectGroup matched = groups.stream()
                .filter(g -> targetProjectId == null
                        ? g.getProjectId() == null
                        : targetProjectId.equals(g.getProjectId()))
                .findFirst()
                .orElse(null);
        if (matched != null) {
            view.setPoints(matched.getPoints());
            view.setGradeScale(matched.getGradeScale());
        }
        return view;
    }

    /**
     * mapper 行 → 按考核方案（项目）分组的图点序列。LinkedHashMap 保首次出现序——
     * SQL 全局时间升序，组间即最早参与先后；每组标尺取组内最新周期（末位点）的冻结字典。
     */
    private List<PerfPersonHistoryView.ProjectGroup> buildProjectGroups(List<Map<String, Object>> rows) {
        PerfHistoryAssembler.HistoryAssembly assembly = historyAssembler.assemble(rows);
        Map<String, PerfPersonHistoryView.ProjectGroup> groupMap = new LinkedHashMap<>();
        List<String> groupOrder = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String projectId = asString(row.get("PROJECTID"));
            String key = projectId == null ? "NONE" : projectId;
            if (!groupMap.containsKey(key)) {
                PerfPersonHistoryView.ProjectGroup group = new PerfPersonHistoryView.ProjectGroup();
                group.setProjectId(projectId);
                String projectName = asString(row.get("PROJECTNAME"));
                group.setProjectName(projectName != null ? projectName : "未归属方案");
                groupMap.put(key, group);
                groupOrder.add(key);
            }
        }
        //图点挂组（assembly.points 与 rows 同序同长，逐行对位）
        List<PerfMineHistoryPoint> points = assembly.points();
        for (int i = 0; i < rows.size(); i++) {
            String projectId = asString(rows.get(i).get("PROJECTID"));
            String key = projectId == null ? "NONE" : projectId;
            groupMap.get(key).getPoints().add(points.get(i));
        }
        //每组统一标尺取组内最新周期（末位点）的冻结字典；快照缺失/不定档时标尺为空，前端只画分数线
        List<PerfPersonHistoryView.ProjectGroup> groups = new ArrayList<>(groupOrder.size());
        for (String key : groupOrder) {
            PerfPersonHistoryView.ProjectGroup group = groupMap.get(key);
            PerfMineHistoryPoint latest = group.getPoints().get(group.getPoints().size() - 1);
            group.setGradeScale(historyAssembler.gradeScaleOf(
                    assembly.snapshotMap().get(latest.getCycleId())));
            groups.add(group);
        }
        return groups;
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private CycleContext loadPublishedCycle(String cycleId) {
        String id = blankToNull(cycleId);
        if (id == null) {
            throw new RuntimeException("周期 ID 不能为空");
        }
        PerfCycle cycle = perfCycleDao.findById(id);
        if (cycle == null) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!"1".equals(cycle.getState()) || !"7".equals(cycle.getCstate())) {
            throw new RuntimeException("只有已发布周期才能查看分析报表");
        }
        ConfSnapshot snapshot = confSnapshotParser.parse(cycle);
        if (snapshot.getProject() == null) {
            throw new RuntimeException("周期冻结快照缺少项目信息");
        }
        ConfSnapshot.Project project = snapshot.getProject();
        GradeEnvelope envelope = null;
        if (!project.isNoGrade()) {
            envelope = GradeTreeParser.parse(project.getGradeJson());
            if (envelope.getGrades().isEmpty()) {
                throw new RuntimeException("定档项目的冻结等次字典为空");
            }
            // GradeTreeParser 保留 JSON 数组原序，不负责按 sort 排序；矩阵列和上下调统一使用冻结 sort。
            Map<String, GradeDef> sortedGrades = new LinkedHashMap<>();
            envelope.getGrades().values().stream()
                    .sorted(Comparator.comparingInt(GradeDef::getSort).thenComparing(GradeDef::getKey))
                    .forEach(grade -> sortedGrades.put(grade.getKey(), grade));
            envelope.setGrades(sortedGrades);
        }
        return new CycleContext(cycle, project, envelope);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private record CycleContext(PerfCycle cycle, ConfSnapshot.Project project, GradeEnvelope envelope) {
        private boolean noGrade() {
            return project.isNoGrade();
        }
    }
}
