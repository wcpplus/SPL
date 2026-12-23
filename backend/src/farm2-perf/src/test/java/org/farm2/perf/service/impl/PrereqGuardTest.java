package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * F3-1 D-26 填写顺序护栏单测。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PrereqGuardTest {

    @Mock
    private PerfEtaskMapper etaskMapper;
    @InjectMocks
    private PrereqGuard guard;

    @Test
    void noShowUnits_alwaysReady() {
        PerfEtask etask = task("0");
        Scheme scheme = schemeWithSources(List.of());
        PrereqGuard.Result result = guard.check(etask, scheme);
        assertTrue(result.ready());
        assertTrue(result.blockingUnitNames().isEmpty());
    }

    @Test
    void forceFlagBypassesBlockingUnits() {
        PerfEtask etask = task("1");
        Scheme scheme = schemeWithSources(List.of("uk-self"));
        //即使源单元有真人待评，强制放行直接就绪
        when(etaskMapper.listBlockingPrereqUnits(anyString(), anyList())).thenReturn(List.of("u-self"));
        PrereqGuard.Result result = guard.check(etask, scheme);
        assertTrue(result.ready());
    }

    @Test
    void blockingRealPendingTask_notReadyWithUnitName() {
        PerfEtask etask = task("0");
        Scheme scheme = schemeWithSources(List.of("uk-self"));
        when(etaskMapper.listBlockingPrereqUnits(anyString(), anyList())).thenReturn(List.of("u-self"));
        PrereqGuard.Result result = guard.check(etask, scheme);
        assertFalse(result.ready());
        assertEquals(List.of("自评单元"), result.blockingUnitNames());
    }

    @Test
    void sourceSettled_ready() {
        PerfEtask etask = task("0");
        Scheme scheme = schemeWithSources(List.of("uk-self"));
        //无真人待评（已交/关闭/占位都不算阻塞）
        when(etaskMapper.listBlockingPrereqUnits(anyString(), anyList())).thenReturn(List.of());
        assertTrue(guard.check(etask, scheme).ready());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private PerfEtask task(String forceFlag) {
        PerfEtask e = new PerfEtask();
        e.setSheetid("sheet1");
        e.setUnitid("u-current");
        e.setForceflag(forceFlag);
        return e;
    }

    private Scheme schemeWithSources(List<String> showUnitKeys) {
        Scheme scheme = new Scheme();
        Scheme.Unit self = new Scheme.Unit();
        self.setId("u-self");
        self.setUnitkey("uk-self");
        self.setName("自评单元");
        Scheme.Unit current = new Scheme.Unit();
        current.setId("u-current");
        current.setUnitkey("uk-current");
        current.setName("主管评价");
        //SHOWUNITS 配在当前任务所属单元上（回显源指向 self）
        current.setShowUnits(showUnitKeys);
        scheme.setUnits(List.of(self, current));
        scheme.setGroups(List.of());
        scheme.setGitems(List.of());
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }
}
