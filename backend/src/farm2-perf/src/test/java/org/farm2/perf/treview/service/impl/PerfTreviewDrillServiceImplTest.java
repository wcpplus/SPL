package org.farm2.perf.treview.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.dto.TreviewDrillSheetView;
import org.farm2.perf.treview.utils.AxisConfig;
import org.farm2.perf.treview.utils.TreviewAxisUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTreviewDrillServiceImplTest {

    @Mock private PerfTreviewAccessService accessService;
    @Mock private PerfTreviewMemberDao memberDao;
    @Mock private PerfCycleDao cycleDao;
    @Mock private PerfProjectDao projectDao;
    @Mock private PerfSheetDao sheetDao;
    @Mock private PerfCalibrationServiceInter calibrationService;

    private PerfTreviewDrillServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfTreviewDrillServiceImpl();
        ReflectionTestUtils.setField(service, "accessService", accessService);
        ReflectionTestUtils.setField(service, "memberDao", memberDao);
        ReflectionTestUtils.setField(service, "cycleDao", cycleDao);
        ReflectionTestUtils.setField(service, "projectDao", projectDao);
        ReflectionTestUtils.setField(service, "sheetDao", sheetDao);
        ReflectionTestUtils.setField(service, "calibrationService", calibrationService);
        when(accessService.requireReadable("t1", "owner")).thenReturn(project());
        when(memberDao.findByBiz("t1", "u1")).thenReturn(member("1"));
        when(cycleDao.findById("c1")).thenReturn(cycle("7"));
        PerfProject perfProject = new PerfProject();
        perfProject.setName("年度绩效项目");
        when(projectDao.findById("p1")).thenReturn(perfProject);
        PerfSheet sheet = new PerfSheet();
        sheet.setId("sheet-derived");
        when(sheetDao.findByCycleAndObjkey("c1", "u1")).thenReturn(sheet);
    }

    @Test
    void owner_canDrillOnlyDerivedSheetAndGetsNarrowView() {
        Scheme scheme = new Scheme();
        PerfSheetResultSnapshot result = new PerfSheetResultSnapshot();
        PerfCalibrationSheetView full = new PerfCalibrationSheetView();
        full.setScheme(scheme);
        full.setResult(result);
        when(calibrationService.sheet("sheet-derived")).thenReturn(full);

        TreviewDrillSheetView view = service.sheet("t1", "u1", "x", "owner");

        assertEquals("c1", view.getCycleId());
        assertEquals("2026 年度考核", view.getCycleName());
        assertEquals("年度绩效项目", view.getProjectName());
        assertEquals("7", view.getCstate());
        assertSame(scheme, view.getScheme());
        assertSame(result, view.getResult());
        verify(calibrationService).sheet("sheet-derived");
    }

    @Test
    void nonOwnerWithManagePermission_canDrill() {
        when(accessService.requireReadable("t1", "manager")).thenReturn(project());
        when(calibrationService.sheet("sheet-derived")).thenReturn(new PerfCalibrationSheetView());

        service.sheet("t1", "u1", "X", "manager");

        verify(accessService).requireReadable("t1", "manager");
        verify(calibrationService).sheet("sheet-derived");
    }

    @Test
    void nonOwnerWithoutManagePermission_rejectedBeforeExpensiveCalculation() {
        when(accessService.requireReadable("t1", "other"))
                .thenThrow(new RuntimeException("只能访问本人创建的盘点项目"));

        assertThrows(RuntimeException.class, () -> service.sheet("t1", "u1", "X", "other"));

        verify(memberDao, never()).findByBiz(anyString(), anyString());
        verify(calibrationService, never()).sheet(anyString());
    }

    @Test
    void removedMember_rejected() {
        when(memberDao.findByBiz("t1", "u1")).thenReturn(member("0"));

        assertThrows(RuntimeException.class, () -> service.sheet("t1", "u1", "X", "owner"));

        verify(cycleDao, never()).findById(anyString());
        verify(calibrationService, never()).sheet(anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "5", "6", "8"})
    void onlyPublishedCycle_canDrill(String state) {
        when(cycleDao.findById("c1")).thenReturn(cycle(state));

        assertThrows(RuntimeException.class, () -> service.sheet("t1", "u1", "X", "owner"));

        verify(calibrationService, never()).sheet(anyString());
    }

    @Test
    void axisJsonAndProjectCycleMismatch_rejected() {
        PerfTreview drifted = project();
        drifted.setCyclexid("another-cycle");
        when(accessService.requireReadable("t1", "owner")).thenReturn(drifted);

        assertThrows(RuntimeException.class, () -> service.sheet("t1", "u1", "X", "owner"));

        verify(cycleDao, never()).findById(anyString());
    }

    @Test
    void missingSheet_doesNotFallBackToAnotherCycle() {
        when(sheetDao.findByCycleAndObjkey("c1", "u1")).thenReturn(null);

        assertThrows(RuntimeException.class, () -> service.sheet("t1", "u1", "X", "owner"));

        verify(calibrationService, never()).sheet(anyString());
    }

    private static PerfTreview project() {
        PerfTreview project = new PerfTreview();
        project.setId("t1");
        project.setState("1");
        project.setTstate("2");
        project.setCuserkey("owner");
        project.setCyclexid("c1");
        project.setCycleyid("NONE");
        project.setAxisxjson(axisJson("c1"));
        project.setAxisyjson(axisJson("NONE"));
        return project;
    }

    private static String axisJson(String cycleId) {
        AxisConfig axis = new AxisConfig();
        axis.setBindCycle(!"NONE".equals(cycleId));
        axis.setCycleId(cycleId);
        return TreviewAxisUtils.stringify(axis);
    }

    private static PerfTreviewMember member(String state) {
        PerfTreviewMember member = new PerfTreviewMember();
        member.setTreviewid("t1");
        member.setMemberkey("u1");
        member.setState(state);
        return member;
    }

    private static PerfCycle cycle(String state) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setState("1");
        cycle.setCstate(state);
        cycle.setProjectid("p1");
        cycle.setName("2026 年度考核");
        return cycle;
    }
}
