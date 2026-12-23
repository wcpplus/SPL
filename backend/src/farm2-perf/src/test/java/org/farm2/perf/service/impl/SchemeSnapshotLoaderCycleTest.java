package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * 周期装配专项（P4-F1-4，详设 §1.3/§5.4）：
 * ①6 型单元 minrater 按 EVALREF.raterGroupId 从 360 组回填（下限闸唯一通道）；
 * ②CONFJSON v2 运行期四字段 evaltype/evalref/failsafe/anonymous 必须装进 Scheme.Unit。
 */
@ExtendWith(MockitoExtension.class)
class SchemeSnapshotLoaderCycleTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private PerfRaterGroupDao perfRaterGroupDao;

    @InjectMocks
    private SchemeSnapshotLoader loader;

    @BeforeEach
    void stub() {
        PerfProject project = new PerfProject();
        project.setId("p1");
        project.setProkey("demo");
        project.setState("1");
        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of());
        when(perfGitemDao.findAllByProject("p1")).thenReturn(List.of());
        when(perfGroupRefprojectDao.findAllByProject("p1")).thenReturn(List.of());

        PerfEunit u360 = new PerfEunit();
        u360.setId("u1");
        u360.setGroupid("g1");
        u360.setEvaltype("6");
        u360.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        u360.setFailsafe("1");
        u360.setAnonymous("1");
        PerfEunit uMgr = new PerfEunit();
        uMgr.setId("u2");
        uMgr.setGroupid("g1");
        uMgr.setEvaltype("2");
        uMgr.setFailsafe("3");
        uMgr.setAnonymous("0");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u360, uMgr));

        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg1");
        rg.setMinrater(3);
        when(perfRaterGroupDao.findByProject("p1")).thenReturn(List.of(rg));
    }

    @Test
    void cycleScheme_fillsRuntimeFieldsAndMinrater() {
        Scheme scheme = loader.loadCycleScheme("p1");
        Scheme.Unit u360 = scheme.getUnits().get(0);
        assertEquals("6", u360.getEvaltype());
        assertEquals("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}", u360.getEvalref());
        assertEquals("1", u360.getFailsafe());
        assertEquals("1", u360.getAnonymous());
        //下限闸：6 型从引用组回填
        assertEquals(Integer.valueOf(3), u360.getMinrater());

        Scheme.Unit uMgr = scheme.getUnits().get(1);
        assertEquals("2", uMgr.getEvaltype());
        assertEquals("3", uMgr.getFailsafe());
        assertNull(uMgr.getMinrater());
    }

    @Test
    void loadShapeUnchanged_skippedStillWired() {
        //试算入口形状不变：skipped 集合仍生效
        Scheme scheme = loader.load("p1", java.util.Set.of("u1"));
        assertEquals(true, scheme.getUnits().get(0).isSkipped());
        assertEquals(false, scheme.getUnits().get(1).isSkipped());
    }
}
