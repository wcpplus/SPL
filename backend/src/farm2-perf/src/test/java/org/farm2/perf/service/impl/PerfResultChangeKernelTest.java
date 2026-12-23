package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 公共结果变更内核直测（R3c 零行为重构）。
 * 校准宿主的完整链路在 PerfCalibrationServiceImplTest 覆盖；本类钉死上下文带来的差异能力：
 * 来源/申诉单落版本、零修改放行、系数写口可空、状态集合闸与写口 0 行冲突文案。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfResultChangeKernelTest {

    @Mock PerfSheetDao sheetDao;
    @Mock PerfRversionDao versionDao;
    @Mock PerfRversionItemDao versionItemDao;
    @Mock PerfResultSnapshotService snapshotService;
    @Mock PerfAuditServiceInter auditService;
    @Mock PerfCalibrationWriter calibrationWriter;
    @Mock PerfExternalFactResolver externalFactResolver;
    @Mock PerfResultChangeKernel.SheetResultWriter sheetResultWriter;
    @Mock PerfResultChangeKernel.ResultRevBumper resultRevBumper;
    @Mock PerfResultChangeKernel.CoefWriter coefWriter;

    private PerfResultChangeKernel kernel;
    private PerfCycle cycle;
    private PerfSheet normal;
    private PerfSheet special;
    private PerfFormalResultBatch batch;
    private PerfFormalResultBatch beforeBatch;

    @BeforeEach
    void setUp() {
        kernel = new PerfResultChangeKernel(sheetDao, versionDao, versionItemDao, snapshotService,
                auditService, calibrationWriter, externalFactResolver);
        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        cycle.setCstate("5");
        cycle.setResultrev(3);
        cycle.setConfjson("{\"version\":4}");
        normal = sheet("s1", "user001", "张三", 0);
        special = sheet("s2", "user002", "李四", 0);
        batch = batch();
        beforeBatch = batch();
        normal.setResultjson(JSON.toJSONString(
                PerfResultChangeKernel.resultSnapshot(batch.getMembers().get(0), batch.getScheme())));
        special.setResultjson(JSON.toJSONString(
                PerfResultChangeKernel.resultSnapshot(batch.getMembers().get(1), batch.getScheme())));
        when(sheetDao.listByCycle("c1")).thenReturn(List.of(normal, special));
        when(sheetDao.lockById("s1")).thenReturn(normal);
        when(sheetDao.lockById("s2")).thenReturn(special);
        when(versionDao.nextVersionNo("s1")).thenReturn(2);
        when(snapshotService.save(anyString(), anyString(), any())).thenReturn("{}");
        when(calibrationWriter.write(any())).thenReturn(Map.of());
        when(externalFactResolver.hash(any())).thenReturn("ext-hash");
        when(sheetResultWriter.write(anyString(), any(), any(), any(), any(), anyString(),
                anyInt(), anyString(), anyString())).thenReturn(1);
        when(resultRevBumper.bump(anyString(), anyInt(), anyString(), anyString())).thenReturn(1);
        when(coefWriter.write(anyString(), any(), anyInt(), anyString(), anyString())).thenReturn(1);
    }

    @Test
    void calibrationContext_writesSource1VersionAndInvokesEveryWriter() {
        PerfResultChangeKernel.Outcome outcome = kernel.applyChange(baseContext(true, true).build());

        assertEquals(4, outcome.getNextResultRev());
        ArgumentCaptor<PerfRversion> version = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao).insert(version.capture());
        assertEquals("1", version.getValue().getSource());
        assertEquals("NONE", version.getValue().getAppealid());
        assertEquals(Integer.valueOf(4), version.getValue().getResultrev());
        verify(sheetResultWriter, org.mockito.Mockito.times(2)).write(anyString(), any(), any(),
                any(), any(), anyString(), anyInt(), anyString(), anyString());
        verify(coefWriter).write(anyString(), any(), anyInt(), anyString(), anyString());
        verify(resultRevBumper).bump(eq("c1"), eq(3), anyString(), anyString());
        verify(auditService).append(anyString(), anyString(), anyString(), any(), any(), anyString());
    }

    @Test
    void appealContext_allowsZeroChangeAndWritesSource2VersionWithoutCoef() {
        PerfResultChangeKernel.Context context = baseContext(false, false)
                .allowedCstates(Set.of("6"))
                .source("2")
                .appealId("AP20261124001")
                .coefWriter(null)
                .completenessPolicy((c, b, a, bat, sheets) -> { })
                .build();
        cycle.setCstate("6");

        PerfResultChangeKernel.Outcome outcome = kernel.applyChange(context);

        assertEquals(4, outcome.getNextResultRev());
        ArgumentCaptor<PerfRversion> version = ArgumentCaptor.forClass(PerfRversion.class);
        verify(versionDao).insert(version.capture());
        assertEquals("2", version.getValue().getSource());
        assertEquals("AP20261124001", version.getValue().getAppealid());
        //R3c：Outcome 回填连续版本号，供申诉办结响应展示 vN
        assertEquals(Integer.valueOf(2), outcome.getVersionNo());
        assertEquals(Integer.valueOf(2), version.getValue().getVersionno());
        verify(sheetResultWriter, org.mockito.Mockito.times(2)).write(anyString(), any(), any(),
                any(), any(), anyString(), anyInt(), anyString(), anyString());
        verify(resultRevBumper).bump(eq("c1"), eq(3), anyString(), anyString());
        //零修改也出版本（维持原值），草稿未变化不构成拒绝
        verify(calibrationWriter).write(any());
    }

    @Test
    void requireChange_rejectsUnchangedDraftBeforeAnyWrite() {
        PerfResultChangeKernel.Context context = baseContext(true, false).build();

        RuntimeException error = assertThrows(RuntimeException.class, () -> kernel.applyChange(context));
        assertTrue(error.getMessage().contains("没有可提交的实际修改"));
        verify(calibrationWriter, never()).write(any());
        verify(versionDao, never()).insert(any());
        verify(sheetResultWriter, never()).write(anyString(), any(), any(), any(), any(), anyString(),
                anyInt(), anyString(), anyString());
    }

    @Test
    void cstateOutsideAllowedSet_rejectsBeforeAnyWrite() {
        cycle.setCstate("4");
        PerfResultChangeKernel.Context context = baseContext(true, true).build();

        RuntimeException error = assertThrows(RuntimeException.class, () -> kernel.applyChange(context));
        assertTrue(error.getMessage().contains("周期状态已变化"));
        verify(calibrationWriter, never()).write(any());
        verify(versionDao, never()).insert(any());
    }

    @Test
    void sheetWriterReturningZero_throwsConflictMessage() {
        when(sheetResultWriter.write(anyString(), any(), any(), any(), any(), anyString(),
                anyInt(), anyString(), anyString())).thenReturn(0);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> kernel.applyChange(baseContext(true, true).build()));
        assertTrue(error.getMessage().contains("结果写入冲突"));
        verify(resultRevBumper, never()).bump(anyString(), anyInt(), anyString(), anyString());
    }

    @Test
    void revBumperReturningZero_throwsConflictMessage() {
        when(resultRevBumper.bump(anyString(), anyInt(), anyString(), anyString())).thenReturn(0);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> kernel.applyChange(baseContext(true, true).build()));
        assertTrue(error.getMessage().contains("全场结果版本已变化"));
    }

    private PerfResultChangeKernel.Context.ContextBuilder baseContext(boolean requireChange, boolean changed) {
        PerfCalibrationRequest request = new PerfCalibrationRequest();
        request.setSheetId("s1");
        request.setCoef(new BigDecimal("1.25"));
        request.setReason("测试变更");
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(normal);
        draft.setScheme(batch.getScheme());
        draft.setRequest(request);
        draft.setBeforeCoef(BigDecimal.ONE);
        draft.setChanged(changed);
        return PerfResultChangeKernel.Context.builder()
                .allowedCstates(Set.of("5"))
                .source("1")
                .appealId("NONE")
                .requireChange(requireChange)
                .sheetResultWriter(sheetResultWriter)
                .resultRevBumper(resultRevBumper)
                .coefWriter(coefWriter)
                .completenessPolicy(PerfResultChangeKernel.CALIBRATION_TARGET_POLICY)
                .cycle(cycle)
                .targetSheet(normal)
                .currentSheets(List.of(normal, special))
                .beforeBatch(beforeBatch)
                .batch(batch)
                .beforeInput(new java.util.LinkedHashMap<>(Map.of("marker", "before")))
                .draft(draft)
                .reason("测试变更")
                .user(null)
                .now("20261124103000")
                .auditAction("CALIBRATION_SUBMIT")
                .auditLabel("校准提交并联动重算");
    }

    private PerfFormalResultBatch batch() {
        PerfFormalResultBatch batch = new PerfFormalResultBatch();
        Scheme scheme = new Scheme();
        scheme.setNoGrade(false);
        batch.setScheme(scheme);
        batch.setExternalFacts(PerfResultExternalFacts.empty());
        batch.getMembers().add(member("user001", "90", false));
        batch.getMembers().add(member("user002", "80", true));
        //内核 attachRowSnapshots 会向目标人 input 回写行快照，必须可变 Map
        batch.getInputs().put("user001", new java.util.LinkedHashMap<>(Map.of("marker", "a")));
        batch.getInputs().put("user002", new java.util.LinkedHashMap<>(Map.of("marker", "b")));
        return batch;
    }

    private static RosterGradeContext.Member member(String objkey, String score, boolean special) {
        EngineInput.Person person = new EngineInput.Person();
        person.setObjkey(objkey);
        person.setExempttype(special ? "1" : "0");
        EngineOutput output = new EngineOutput();
        output.setTotalScore(new BigDecimal(score));
        output.setComputable(true);
        if (!special) {
            EngineOutput.GradeResult grade = new EngineOutput.GradeResult();
            grade.setFinalGrade("A");
            grade.setGradeByScoreOnly("A");
            grade.setRankNo(1L);
            output.setGrade(grade);
        }
        RosterGradeContext.Member member = new RosterGradeContext.Member();
        member.setPerson(person);
        member.setOutput(output);
        return member;
    }

    private static PerfSheet sheet(String id, String objkey, String name, int revision) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setObjkey(objkey);
        sheet.setObjname(name);
        sheet.setState("1");
        sheet.setRevision(revision);
        sheet.setCycleid("c1");
        return sheet;
    }
}
