package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.service.impl.PerfTdataServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * PerfTdataServiceImpl 测试（P3-F6a，详设 §15：套启用互斥/级联清理/票查重/自动建档）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTdataServiceImplTest {

    @Mock
    private PerfTdataDao perfTdataDao;
    @Mock
    private PerfTdataGroupDao perfTdataGroupDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfEunitDao perfEunitDao;

    @InjectMocks
    private PerfTdataServiceImpl service;

    private PerfTdata set;
    private PerfGroup evalGroup;
    private PerfGroup refGroup;

    @BeforeEach
    void setUp() {
        set = new PerfTdata();
        set.setId("t1");
        set.setProjectid("p1");
        set.setState("1");
        set.setSetname("正常场景");
        set.setPersonjson("{\"persons\":[]}");
        when(perfTdataDao.findById("t1")).thenReturn(set);

        evalGroup = new PerfGroup();
        evalGroup.setId("ge");
        evalGroup.setProjectid("p1");
        evalGroup.setState("1");
        evalGroup.setGrouptype("2");
        evalGroup.setName("服务对象评价");
        when(perfGroupDao.findById("ge")).thenReturn(evalGroup);

        refGroup = new PerfGroup();
        refGroup.setId("gr");
        refGroup.setProjectid("p1");
        refGroup.setState("1");
        refGroup.setGrouptype("3");
        refGroup.setName("民主测评");
        when(perfGroupDao.findById("gr")).thenReturn(refGroup);

        PerfGroup sharedGroup = new PerfGroup();
        sharedGroup.setId("g4");
        sharedGroup.setProjectid("p1");
        sharedGroup.setState("1");
        sharedGroup.setGrouptype("4");
        sharedGroup.setName("同事共评");
        when(perfGroupDao.findById("g4")).thenReturn(sharedGroup);
    }

    /*--------------------------------- 套启用互斥 ---------------------------------*/

    @Test
    void switchActiveDeactivatesAllThenActivatesOne() {
        service.switchActive("t1");
        //先全置 0（项目级全局语义）再置 1，同事务
        org.mockito.InOrder inOrder = inOrder(perfTdataDao);
        inOrder.verify(perfTdataDao).deactivateAll("p1");
        ArgumentCaptor<PerfTdata> cap = ArgumentCaptor.forClass(PerfTdata.class);
        inOrder.verify(perfTdataDao).update(cap.capture());
        assertEquals("1", cap.getValue().getIsactive());
    }

    /*--------------------------------- 级联清理 ---------------------------------*/

    @Test
    void deleteSetCascadesGroupRows() {
        service.deleteSet("t1");
        //先组级行后套
        org.mockito.InOrder inOrder = inOrder(perfTdataGroupDao, perfTdataDao);
        inOrder.verify(perfTdataGroupDao).deleteByTdataId("t1");
        inOrder.verify(perfTdataDao).deleteById("t1");
    }

    @Test
    void savePersonsDroppingObjkeyCascadesTheirTicketsAndRefScores() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"},{\"objkey\":\"李四\"}]}");
        PerfTdataGroup evalRow = new PerfTdataGroup();
        evalRow.setId("r1");
        evalRow.setTdataid("t1");
        evalRow.setGroupid("ge");
        evalRow.setDatajson("{\"skippedUnitIds\":[],\"tickets\":["
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"r1\",\"items\":[]},"
                + "{\"objkey\":\"李四\",\"unitId\":\"u1\",\"raterKey\":\"r1\",\"items\":[]}]}");
        PerfTdataGroup refRow = new PerfTdataGroup();
        refRow.setId("r2");
        refRow.setTdataid("t1");
        refRow.setGroupid("gr");
        refRow.setDatajson("{\"refScores\":{\"张三\":{\"demo\":[80]},\"李四\":{\"demo\":[70]}}}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow, refRow));

        //新档案只留张三 → 李四的票与引用分级联清除
        service.savePersons("t1", "{\"persons\":[{\"objkey\":\"张三\"}]}", null);

        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao, times(2)).update(cap.capture());
        List<PerfTdataGroup> updated = cap.getAllValues();
        assertTrue(updated.stream().anyMatch(r -> r.getGroupid().equals("ge")
                        && !r.getDatajson().contains("李四") && r.getDatajson().contains("张三")),
                "评价组行应剔除李四保留张三");
        assertTrue(updated.stream().anyMatch(r -> r.getGroupid().equals("gr")
                        && !r.getDatajson().contains("李四") && r.getDatajson().contains("张三")),
                "引用组行应剔除李四保留张三");
    }

    @Test
    void savePersonsRenameCascadesTheirDataKeys() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"},{\"objkey\":\"李四\"}]}");
        PerfTdataGroup evalRow = new PerfTdataGroup();
        evalRow.setId("r1");
        evalRow.setTdataid("t1");
        evalRow.setGroupid("ge");
        evalRow.setDatajson("{\"skippedUnitIds\":[],\"tickets\":["
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"r1\",\"items\":[]},"
                + "{\"objkey\":\"李四\",\"unitId\":\"u1\",\"raterKey\":\"r1\",\"items\":[]}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(evalRow));

        //张三改名王小二（renameFrom）→ 其票 objkey 跟随迁移，李四不动
        service.savePersons("t1",
                "{\"persons\":[{\"objkey\":\"王小二\"},{\"objkey\":\"李四\"}]}", "张三");

        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao).update(cap.capture());
        String json = cap.getValue().getDatajson();
        assertTrue(json.contains("王小二"), "票应迁移到新名:" + json);
        assertFalse(json.contains("张三"), "旧名不应残留:" + json);
        assertTrue(json.contains("李四"), "他人不动:" + json);
    }

    @Test
    void savePersonsRejectsDuplicateObjkey() {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.savePersons("t1",
                "{\"persons\":[{\"objkey\":\"张三\"},{\"objkey\":\"张三\"}]}", null));
        assertTrue(ex.getMessage().contains("重复"), "应报重复被评人，实际:" + ex.getMessage());
    }

    @Test
    void savePersonsDroppingObjkeyCascadesSharedTickets() {
        //F7-S2 补漏：共评组合成票 sharedTickets 必须随删人级联，否则残留票经自动建档使人复活
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"},{\"objkey\":\"李四\"}]}");
        PerfTdataGroup sharedRow = new PerfTdataGroup();
        sharedRow.setId("r3");
        sharedRow.setTdataid("t1");
        sharedRow.setGroupid("g4");
        sharedRow.setDatajson("{\"sharedTickets\":["
                + "{\"objkey\":\"张三\",\"groupId\":\"g4\",\"unitId\":\"NONE\",\"raterKey\":\"SHARED\",\"items\":[]},"
                + "{\"objkey\":\"李四\",\"groupId\":\"g4\",\"unitId\":\"NONE\",\"raterKey\":\"SHARED\",\"items\":[]}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(sharedRow));

        service.savePersons("t1", "{\"persons\":[{\"objkey\":\"张三\"}]}", null);

        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao).update(cap.capture());
        String json = cap.getValue().getDatajson();
        assertTrue(json.contains("张三"), "保留张三合成票:" + json);
        assertFalse(json.contains("李四"), "李四合成票应级联清除:" + json);
    }

    @Test
    void savePersonsRenameCascadesSharedTicketObjkey() {
        set.setPersonjson("{\"persons\":[{\"objkey\":\"张三\"},{\"objkey\":\"李四\"}]}");
        PerfTdataGroup sharedRow = new PerfTdataGroup();
        sharedRow.setId("r3");
        sharedRow.setTdataid("t1");
        sharedRow.setGroupid("g4");
        sharedRow.setDatajson("{\"sharedTickets\":["
                + "{\"objkey\":\"张三\",\"groupId\":\"g4\",\"unitId\":\"NONE\",\"raterKey\":\"SHARED\",\"items\":[]},"
                + "{\"objkey\":\"李四\",\"groupId\":\"g4\",\"unitId\":\"NONE\",\"raterKey\":\"SHARED\",\"items\":[]}]}");
        when(perfTdataGroupDao.findByTdataId("t1")).thenReturn(List.of(sharedRow));

        service.savePersons("t1",
                "{\"persons\":[{\"objkey\":\"王小二\"},{\"objkey\":\"李四\"}]}", "张三");

        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao).update(cap.capture());
        String json = cap.getValue().getDatajson();
        assertTrue(json.contains("王小二"), "合成票 objkey 应跟随改名:" + json);
        assertFalse(json.contains("张三"), "旧名不应残留:" + json);
        assertTrue(json.contains("李四"), "他人合成票不动:" + json);
    }

    /*--------------------------------- 组级 DATAJSON ---------------------------------*/

    @Test
    void saveGroupDataRejectsDuplicateTickets() {
        String dup = "{\"tickets\":["
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"lisi\",\"items\":[]},"
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"lisi\",\"items\":[]}"
                + "]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.saveGroupData("t1", "ge", dup));
        assertTrue(ex.getMessage().contains("重复测试票"), "应报票查重，实际:" + ex.getMessage());
    }

    @Test
    void saveGroupDataAllowsSameObjkeyDifferentRater() {
        String ok = "{\"tickets\":["
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"lisi\",\"items\":[]},"
                + "{\"objkey\":\"张三\",\"unitId\":\"u1\",\"raterKey\":\"wangwu\",\"items\":[]}"
                + "]}";
        when(perfTdataGroupDao.findByTdataAndGroup("t1", "ge")).thenReturn(null);
        assertDoesNotThrow(() -> service.saveGroupData("t1", "ge", ok));
    }

    @Test
    void saveGroupDataAutoRegistersUnknownPersons() {
        when(perfTdataGroupDao.findByTdataAndGroup("t1", "ge")).thenReturn(null);
        service.saveGroupData("t1", "ge",
                "{\"tickets\":[{\"objkey\":\"新人\",\"unitId\":\"u1\",\"raterKey\":\"lisi\",\"items\":[]}]}");
        //未建档被评人自动入套级人档案（默认 coef=1）
        ArgumentCaptor<PerfTdata> cap = ArgumentCaptor.forClass(PerfTdata.class);
        verify(perfTdataDao, atLeastOnce()).update(cap.capture());
        assertTrue(cap.getValue().getPersonjson().contains("新人"),
                "应自动建档新人，实际:" + cap.getValue().getPersonjson());
    }

    @Test
    void saveGroupDataRejectsAggregateGroup() {
        PerfGroup agg = new PerfGroup();
        agg.setId("ga");
        agg.setProjectid("p1");
        agg.setState("1");
        agg.setGrouptype("1");
        when(perfGroupDao.findById("ga")).thenReturn(agg);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.saveGroupData("t1", "ga", "{}"));
        assertTrue(ex.getMessage().contains("聚合组"), "聚合组应拒收，实际:" + ex.getMessage());
    }

    @Test
    void saveGroupDataRejectsCrossProjectGroup() {
        PerfGroup other = new PerfGroup();
        other.setId("gx");
        other.setProjectid("p2");
        other.setState("1");
        other.setGrouptype("2");
        when(perfGroupDao.findById("gx")).thenReturn(other);
        assertThrows(RuntimeException.class, () -> service.saveGroupData("t1", "gx", "{}"));
    }

    @Test
    void saveGroupDataCoercesNumbersAndNormalizesReferenceScores() {
        when(perfTdataGroupDao.findByTdataAndGroup("t1", "gr")).thenReturn(null);
        service.saveGroupData("t1", "gr",
                "{\"refScores\":{\"张三\":{\"demo\":[80,90.5,null]}}}");
        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao).insert(cap.capture());
        String json = cap.getValue().getDatajson();
        assertTrue(json.contains("80") && json.contains("90.5"), "数值应保留:" + json);
        assertFalse(json.contains("null"), "空值应剔除:" + json);
    }

    /*--------------------------------- F7-S2 共评组 DATAJSON ---------------------------------*/

    @Test
    void sharedGroupDefaultShapeHasOnlySharedTickets() {
        when(perfTdataGroupDao.findByTdataAndGroup("t1", "g4")).thenReturn(null);
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> shape =
                (java.util.Map<String, Object>) service.getGroupData("t1", "g4");
        assertTrue(shape.containsKey("sharedTickets"));
        assertFalse(shape.containsKey("tickets"));
        assertTrue(((List<?>) shape.get("sharedTickets")).isEmpty());
    }

    @Test
    void saveSharedTicketsNormalizesAndAutoRegistersPerson() {
        when(perfTdataGroupDao.findByTdataAndGroup("t1", "g4")).thenReturn(null);
        String payload = "{\"sharedTickets\":[{\"objkey\":\"新人\",\"groupId\":\"g4\","
                + "\"items\":[{\"gitemId\":\"gi1\",\"indkey\":\"i1\","
                + "\"rows\":[{\"dynId\":null,\"values\":{\"qty\":10,\"grade\":\"a\"}}]}]},"
                //夹带老键，归一后应丢弃
                + "{\"objkey\":\"老人\",\"tickets\":[]}]}";
        service.saveGroupData("t1", "g4", payload);

        ArgumentCaptor<PerfTdataGroup> cap = ArgumentCaptor.forClass(PerfTdataGroup.class);
        verify(perfTdataGroupDao).insert(cap.capture());
        String json = cap.getValue().getDatajson();
        assertTrue(json.contains("sharedTickets"), "只保留共评票键:" + json);
        assertFalse(json.contains("\"tickets\""), "环评票键不应入库:" + json);
        assertTrue(json.contains("\"unitId\":\"NONE\"") && json.contains("\"raterKey\":\"SHARED\""),
                "虚拟标识应钉死:" + json);
        //自动建档（两张票的 objkey 都在）
        ArgumentCaptor<PerfTdata> setCap = ArgumentCaptor.forClass(PerfTdata.class);
        verify(perfTdataDao, atLeastOnce()).update(setCap.capture());
        assertTrue(setCap.getValue().getPersonjson().contains("新人"));
    }

    @Test
    void saveSharedTicketsRejectsDuplicateObjkey() {
        String dup = "{\"sharedTickets\":["
                + "{\"objkey\":\"张三\",\"items\":[]},{\"objkey\":\"张三\",\"items\":[]}]}";
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.saveGroupData("t1", "g4", dup));
        assertTrue(ex.getMessage().contains("重复合成票"), "实际:" + ex.getMessage());
    }

    /*--------------------------------- 参数值 ---------------------------------*/

    @Test
    void saveParamsRejectsNonNumericValue() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.saveParams("t1", "{\"demo\":\"高分\"}"));
        assertTrue(ex.getMessage().contains("数值"), "参数值应为数值，实际:" + ex.getMessage());
    }

    @Test
    void saveParamsNormalizesAndPersists() {
        service.saveParams("t1", "{\"demo\":88}");
        ArgumentCaptor<PerfTdata> cap = ArgumentCaptor.forClass(PerfTdata.class);
        verify(perfTdataDao).update(cap.capture());
        assertEquals("{\"demo\":88}", cap.getValue().getParamvals());
    }
}
