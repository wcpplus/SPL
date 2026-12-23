package org.farm2.perf.service.impl;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.engine.PerfScoreEngine;
import org.farm2.perf.engine.SharedTicketNormalizer;
import org.farm2.perf.engine.TicketNormalizer;
import org.farm2.perf.engine.grade.PerfGradeEngine;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeSegmentOrg;
import org.farm2.perf.service.PerfRuntimeDataProvider;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** P5 全场正式计算内核：CONFJSON + 正式输入 → 逐人 evaluate → 全场 derive。 */
@Component
public class PerfFormalResultCalculator {

    private final PerfSheetDao sheetDao;
    private final PerfScoreMapper scoreMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfDynitemMapper dynitemMapper;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfKeyeventMapper keyeventMapper;
    private final HrEmpStatusClassifier hrStatusClassifier;
    private final PerfSharedScoreDao sharedScoreDao;
    private final CycleSchemeAssembler schemeAssembler;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final PerfExternalFactResolver externalFactResolver;
    private final PerfScoreEngine scoreEngine = new PerfScoreEngine();
    private final PerfGradeEngine gradeEngine = new PerfGradeEngine();

    public PerfFormalResultCalculator(PerfSheetDao sheetDao, PerfScoreMapper scoreMapper,
                                      PerfEtaskMapper etaskMapper, PerfResolveFailMapper resolveFailMapper,
                                      PerfKeyeventMapper keyeventMapper,
                                      HrEmpStatusClassifier hrStatusClassifier,
                                      PerfSharedScoreDao sharedScoreDao,
                                      PerfDynitemMapper dynitemMapper,
                                      CycleSchemeAssembler schemeAssembler,
                                      SchemeSnapshotLoader schemeSnapshotLoader,
                                      PerfExternalFactResolver externalFactResolver) {
        this.sheetDao = sheetDao;
        this.scoreMapper = scoreMapper;
        this.etaskMapper = etaskMapper;
        this.dynitemMapper = dynitemMapper;
        this.resolveFailMapper = resolveFailMapper;
        this.keyeventMapper = keyeventMapper;
        this.hrStatusClassifier = hrStatusClassifier;
        this.sharedScoreDao = sharedScoreDao;
        this.schemeAssembler = schemeAssembler;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.externalFactResolver = externalFactResolver;
    }

    public PerfFormalResultBatch calculate(PerfCycle cycle) {
        return calculate(cycle, UnaryOperator.identity(), Set.of());
    }

    /** P5 校准预览：在同一正式 Provider 上叠加内存草稿，后续 evaluate+derive 完全复用。 */
    public PerfFormalResultBatch calculate(PerfCycle cycle,
                                           UnaryOperator<CycleRuntimeDataProvider> customizer) {
        return calculate(cycle, customizer, Set.of());
    }

    /**
     * 校准预览/结果依据专用：traceObjkeys 内的被考核人开启逐节点算分留痕（traces），
     * 其余人保持关闭——TraceCollector 内部短路，正式批算零构串成本的纪律不变。
     * 基线/提交等落库链路传空集，留痕只随预览响应临时返回、不进数据库。
     */
    public PerfFormalResultBatch calculate(PerfCycle cycle,
                                           UnaryOperator<CycleRuntimeDataProvider> customizer,
                                           Set<String> traceObjkeys) {
        Set<String> skipped = new LinkedHashSet<>();
        skipped.addAll(etaskMapper.listSkippedUnitIds(cycle.getId()));
        skipped.addAll(resolveFailMapper.listSkippedUnitIds(cycle.getId()));
        Scheme scheme = schemeAssembler.assemble(cycle, skipped);
        List<PerfSheet> sheets = sheetDao.listByCycle(cycle.getId());
        //objkey→考核表映射：输入快照补工作台行集合时按人取 sheetId
        Map<String, PerfSheet> sheetByObj = new LinkedHashMap<>();
        for (PerfSheet sheet : sheets) {
            sheetByObj.put(sheet.getObjkey(), sheet);
        }
        PerfResultExternalFacts facts = externalFactResolver.resolveForRuntime(cycle, scheme, sheets);
        CycleRuntimeDataProvider baseProvider = new CycleRuntimeDataProvider(cycle.getId(), cycle.getCstate(),
                scheme, sheetDao, scoreMapper, etaskMapper, resolveFailMapper, keyeventMapper,
                hrStatusClassifier, sharedScoreDao, dynitemMapper, facts);
        PerfRuntimeDataProvider provider = customizer.apply(baseProvider);
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);
        Map<String, Map<String, Set<String>>> sharedUniverse =
                schemeSnapshotLoader.buildSharedUniverse(scheme, universe);

        PerfFormalResultBatch batch = new PerfFormalResultBatch();
        batch.setScheme(scheme);
        batch.setExternalFacts(facts);
        TicketNormalizer normalizer = new TicketNormalizer(scheme, universe);
        for (EngineInput.Person person : provider.roster()) {
            String objkey = person.getObjkey();
            Map<String, List<java.math.BigDecimal>> refScores = provider.refScoresOf(objkey);
            var rawVotes = provider.votesOf(objkey);
            var rawSharedVotes = provider.sharedVotesOf(objkey);
            var events = provider.eventsOf(objkey);
            for (Scheme.RefLine line : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
                line.setResolvedScores(refScores.getOrDefault(line.getProkey(), List.of()));
            }
            TicketNormalizer.Result normalized = normalizer.normalize(rawVotes);
            EngineInput input = new EngineInput();
            input.setScheme(scheme);
            input.setPerson(person);
            input.setParamValues(provider.paramValues(objkey));
            input.setVotes(normalized.votes());
            input.setDroppedTickets(normalized.dropped());
            input.setSharedTickets(rawSharedVotes);
            input.setSharedUniverse(sharedUniverse);
            input.setEvents(events);
            input.setTraceEnabled(traceObjkeys.contains(objkey));
            EngineOutput output = scoreEngine.evaluate(input);

            Map<String, Object> inputSnapshot = new LinkedHashMap<>();
            inputSnapshot.put("person", person);
            inputSnapshot.put("votes", rawVotes);
            inputSnapshot.put("sharedVotes", rawSharedVotes);
            inputSnapshot.put("events", events);
            inputSnapshot.put("paramValues", provider.paramValues(objkey));
            inputSnapshot.put("refScores", refScores);
            //补工作台行集合（scoreRows/sharedRows/dynItems）：收口基线版本须与校准/申诉版本同形状，
            //否则 v1 快照缺行，申诉历史恢复会把动态行误判为后加行而全删（2026-11-24 真机缺陷）
            PerfSheet personSheet = sheetByObj.get(objkey);
            if (personSheet != null) {
                List<PerfScore> scoreRows = scoreMapper.listSubmittedBySheet(personSheet.getId());
                List<PerfSharedScore> sharedRows = sharedScoreDao.listBySheet(personSheet.getId());
                List<PerfDynitem> dynRows = dynitemMapper.listBySheet(cycle.getId(), personSheet.getId());
                PerfResultChangeKernel.attachRowSnapshotsFromRows(inputSnapshot, scoreRows, sharedRows, dynRows);
            }
            batch.getInputs().put(objkey, inputSnapshot);

            RosterGradeContext.Member member = new RosterGradeContext.Member();
            member.setPerson(person);
            member.setVotes(normalized.votes());
            member.setSharedVotes(new SharedTicketNormalizer(scheme)
                    .normalize(rawSharedVotes));
            member.setEvents(events);
            member.setParamValues(provider.paramValues(objkey));
            member.setOutput(output);
            batch.getMembers().add(member);
        }
        if (!scheme.isNoGrade()) {
            GradeEnvelope envelope = GradeTreeParser.parse(scheme.getGradeJson());
            assertFrozenSegmentMembers(envelope);
            RosterGradeContext context = new RosterGradeContext();
            context.setScheme(scheme);
            context.setEnvelope(envelope);
            context.setMembers(batch.getMembers());
            gradeEngine.derive(context);
        }
        return batch;
    }

    private static void assertFrozenSegmentMembers(GradeEnvelope envelope) {
        if (!"2".equals(envelope.getDistScope()) && !"4".equals(envelope.getDistScope())) {
            return;
        }
        for (GradeSegmentOrg segment : envelope.getSegmentOrgs()) {
            if (segment.getMemberOrgIds() == null) {
                throw new RuntimeException("周期快照缺少冻结的机构分段成员，请重建周期后再评价收口");
            }
        }
    }
}
