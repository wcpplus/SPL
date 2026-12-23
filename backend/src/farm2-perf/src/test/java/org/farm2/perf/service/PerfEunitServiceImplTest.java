package org.farm2.perf.service;

import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.service.PerfProjectPubstateServiceInter;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.dto.PerfEunitSaveDto;
import org.farm2.perf.service.impl.PerfEunitServiceImpl;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfEunitServiceImpl F3 规则分支测试（Mockito，无需 DB）：
 * 创建一步填全/挂组类型/key 跨表查重/七型 EVALREF 归一/按型限制/SHOWUNITS 校验/位次重排/删除引用拦截。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfEunitServiceImplTest {

    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private PerfRaterGroupDao perfRaterGroupDao;
    @Mock
    private PerfDataRegisterDao perfDataRegisterDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfWindowDependencyValidator windowDependencyValidator;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfEunitServiceImpl service;

    private PerfProject project;
    private PerfGroup evalGroup;
    private PerfGroup aggGroup;

    @BeforeEach
    void setUp() {
        project = new PerfProject();
        project.setId("p1");
        project.setState("1");

        evalGroup = group("g1", "2");
        aggGroup = group("g0", "1");

        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(perfGroupDao.findById("g1")).thenReturn(evalGroup);
        when(perfGroupDao.findById("g0")).thenReturn(aggGroup);
        when(perfEunitDao.findByProjectAndUnitKey(anyString(), anyString())).thenReturn(null);
        when(perfGroupDao.findByProjectAndGrpKey(anyString(), anyString())).thenReturn(null);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of()));
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of()));

        doAnswer(inv -> {
            PerfEunit u = inv.getArgument(0);
            FarmUUID.to(u, "id");
            return null;
        }).when(perfEunitDao).insert(any());
    }

    private PerfGroup group(String id, String grouptype) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid("p1");
        g.setGrouptype(grouptype);
        g.setName("组" + id);
        return g;
    }

    private PerfEunit unit(String id, String groupId, String unitkey, String name, int sort) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setState("1");
        u.setProjectid("p1");
        u.setGroupid(groupId);
        u.setUnitkey(unitkey);
        u.setName(name);
        u.setEvaltype("1");
        u.setEvalref("NONE");
        u.setFailsafe("2");
        u.setUnitaggr("avg");
        u.setAnonymous("0");
        u.setSortcode(sort);
        return u;
    }

    /** 360 评价人组桩件 */
    private PerfRaterGroup raterGroup(String id, String projectId) {
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId(id);
        rg.setState("1");
        rg.setProjectid(projectId);
        rg.setName("组" + id);
        return rg;
    }

    /** 全字段保存入参（默认本人型）*/
    private PerfEunitSaveDto saveDto(String evaltype, String evalref) {
        PerfEunitSaveDto dto = new PerfEunitSaveDto();
        dto.setGroupid("g1");
        dto.setUnitkey("self_eval");
        dto.setName("自评");
        dto.setEvaltype(evaltype);
        dto.setEvalref(evalref);
        dto.setFailsafe("2");
        dto.setUnitaggr("avg");
        dto.setAnonymous("0");
        return dto;
    }

    /*--------------------------------- 新建（一步填全） ---------------------------------*/

    @Test
    void addWithFullConfigSucceeds() {
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(unit("old", "g1", "old", "旧", 3)));
        when(perfRaterGroupDao.findById("rg1")).thenReturn(raterGroup("rg1", "p1"));
        PerfEunitSaveDto dto = saveDto("6",
                "{\"raterGroupId\":\"rg1\",\"name\":\"同事组\"}");
        dto.setFailsafe("1");
        dto.setAnonymous("1");
        PerfEunit saved = service.addUnit(dto);
        assertEquals("p1", saved.getProjectid());
        assertEquals("g1", saved.getGroupid());
        assertEquals("6", saved.getEvaltype());
        assertEquals("1", saved.getFailsafe());
        assertEquals("1", saved.getAnonymous());
        assertEquals("rg1", PerfEvalRefUtils.raterGroupIdOf(saved.getEvalref()));
        assertEquals(4, saved.getSortcode());//落同组末位
    }

    @Test
    void addType6RejectsMissingOrForeignGroup() {
        //缺 raterGroupId：归一化即拒
        assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("6", "{\"name\":\"同事组\"}")));
        //组不存在：引用勾稽拦截
        when(perfRaterGroupDao.findById("rgX")).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("6", "{\"raterGroupId\":\"rgX\",\"name\":\"X\"}")));
        //组属于别的项目：拦截
        when(perfRaterGroupDao.findById("rg2")).thenReturn(raterGroup("rg2", "pOther"));
        assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("6", "{\"raterGroupId\":\"rg2\",\"name\":\"Y\"}")));
    }

    @Test
    void addType1ForcesNone() {
        PerfEunit saved = service.addUnit(saveDto("1", "{\"users\":[\"x\"]}"));
        assertEquals("NONE", saved.getEvalref());
    }

    @Test
    void addFirstUnitInGroupDefaultsWeight100() {
        //组内首个单元未传权重→默认 100（组总分=该单元分，免配置）
        PerfEunit saved = service.addUnit(saveDto("1", "NONE"));
        assertEquals(new java.math.BigDecimal("100"), saved.getWeight());
    }

    @Test
    void addSecondUnitKeepsNullWeight() {
        when(perfEunitDao.findByGroup("g1"))
                .thenReturn(List.of(unit("old", "g1", "old", "旧", 1)));
        PerfEunit saved = service.addUnit(saveDto("1", "NONE"));
        assertNull(saved.getWeight());
    }

    @Test
    void addRejectsBadWeight() {
        PerfEunitSaveDto over = saveDto("1", "NONE");
        over.setWeight(new java.math.BigDecimal("101"));
        assertThrows(RuntimeException.class, () -> service.addUnit(over));
        PerfEunitSaveDto scale = saveDto("1", "NONE");
        scale.setWeight(new java.math.BigDecimal("12.345"));
        assertThrows(RuntimeException.class, () -> service.addUnit(scale));
    }

    @Test
    void editWeightRangeAndClear() {
        PerfEunit exist = unit("u1", "g1", "self_eval", "自评", 1);
        exist.setWeight(new java.math.BigDecimal("80"));
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setWeight(new java.math.BigDecimal("20"));
        service.editUnit("u1", dto);
        assertEquals(new java.math.BigDecimal("20"), exist.getWeight());

        //清空权重→专用 SET NULL
        dto.setWeight(null);
        service.editUnit("u1", dto);
        verify(perfEunitDao).clearWeight("u1");
    }

    @Test
    void addRejectsNonEvalGroup() {
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setGroupid("g0");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(dto));
        assertEquals(true, ex.getMessage().contains("环评组"));
    }

    @Test
    void addRejectsBadKeyAndReservedKey() {
        PerfEunitSaveDto bad = saveDto("1", "NONE");
        bad.setUnitkey("Self");
        assertThrows(RuntimeException.class, () -> service.addUnit(bad));
        bad.setUnitkey("total");
        assertThrows(RuntimeException.class, () -> service.addUnit(bad));
    }

    @Test
    void addRejectsDupUnitKey() {
        when(perfEunitDao.findByProjectAndUnitKey("p1", "self_eval"))
                .thenReturn(unit("u9", "g1", "self_eval", "已存在", 1));
        assertThrows(RuntimeException.class, () -> service.addUnit(saveDto("1", "NONE")));
    }

    @Test
    void addRejectsDupGrpKey() {
        PerfGroup grp = new PerfGroup();
        grp.setGrpkey("leader");
        when(perfGroupDao.findByProjectAndGrpKey("p1", "leader")).thenReturn(grp);
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setUnitkey("leader");
        assertThrows(RuntimeException.class, () -> service.addUnit(dto));
    }

    @Test
    void addRejectsBlankName() {
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setName("  ");
        assertThrows(RuntimeException.class, () -> service.addUnit(dto));
    }

    /*--------------------------------- 编辑：七型/按型限制 ---------------------------------*/

    @Test
    void editType1ForcesNoneAndAnonymousOff() {
        PerfEunit exist = unit("u1", "g1", "self_eval", "自评", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        service.editUnit("u1", saveDto("1", "{\"users\":[\"x\"]}"));
        assertEquals("NONE", exist.getEvalref());

        PerfEunitSaveDto anon = saveDto("1", "NONE");
        anon.setAnonymous("1");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", anon));
    }

    @Test
    void editType3RequiresPostsAndNormalizes() {
        PerfEunit exist = unit("u1", "g1", "vp", "副总评", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        assertThrows(RuntimeException.class,
                () -> service.editUnit("u1", saveDto("3", "{\"posts\":[]}")));

        PerfEunitSaveDto ok = saveDto("3",
                "{\"posts\":[{\"id\":\"pos1\",\"name\":\"分管副总\"}]}");
        service.editUnit("u1", ok);
        assertEquals("pos1", com.alibaba.fastjson2.JSON.parseObject(exist.getEvalref())
                .getJSONArray("posts").getJSONObject(0).getString("id"));
    }

    @Test
    void editType6RequiresValidRaterGroup() {
        PerfEunit exist = unit("u1", "g1", "peer360", "互评", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        //缺引用：归一化即拒
        assertThrows(RuntimeException.class,
                () -> service.editUnit("u1", saveDto("6", "{\"name\":\"同事组\"}")));
        //引用不存在的组：failsafe 给对也拒
        when(perfRaterGroupDao.findById("rgX")).thenReturn(null);
        PerfEunitSaveDto bad = saveDto("6", "{\"raterGroupId\":\"rgX\",\"name\":\"X\"}");
        bad.setFailsafe("1");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", bad));

        //引用有效：failsafe=1/匿名=1 通过
        when(perfRaterGroupDao.findById("rg1")).thenReturn(raterGroup("rg1", "p1"));
        PerfEunitSaveDto dto = saveDto("6", "{\"raterGroupId\":\"rg1\",\"name\":\"同事组\"}");
        dto.setFailsafe("1");//6 型只许跳过/转人工
        dto.setAnonymous("1");//6 型可匿名
        service.editUnit("u1", dto);
        assertEquals("1", exist.getAnonymous());
        assertEquals("rg1", PerfEvalRefUtils.raterGroupIdOf(exist.getEvalref()));
    }

    @Test
    void editType7ForcesCanonicalHiddenFields() {
        PerfEunit exist = unit("u1", "g1", "ext", "外部", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        //旧形态（仅备注无 items）不再合法
        assertThrows(RuntimeException.class,
                () -> service.editUnit("u1", saveDto("7", "{\"name\":\"客户问卷\"}")));

        stubNumericExtractBed();
        PerfEunitSaveDto dto = saveDto("7", extractDoc("value", "sum", "block", null));
        //隐藏控件入参一律拒收：failsafe/anonymous/unitaggr 钉死规范值
        dto.setFailsafe("2");
        dto.setAnonymous("1");
        dto.setUnitaggr("median");
        dto.setRatablejson("{\"gi1\":{\"values\":[\"value\"]}}");
        service.editUnit("u1", dto);
        assertEquals("1", exist.getFailsafe());
        assertEquals("0", exist.getAnonymous());
        assertEquals("avg", exist.getUnitaggr());
        assertNull(exist.getRatablejson());//7 型无人工填写宇宙
        assertEquals("ERP 推送", com.alibaba.fastjson2.JSON.parseObject(exist.getEvalref())
                .getString("name"));
    }

    @Test
    void editRejectsExprAggrAndType5Users() {
        PerfEunit exist = unit("u1", "g1", "u5", "指定", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        assertThrows(RuntimeException.class,
                () -> service.editUnit("u1", saveDto("5", "{\"users\":[]}")));

        PerfEunitSaveDto ok = saveDto("5", "{\"users\":[\"zhang\"]}");
        ok.setUnitaggr("expr:1+2");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", ok));
    }

    /*--------------------------------- SHOWUNITS/位次/删除 ---------------------------------*/

    @Test
    void showUnitsCannotReferenceSelf() {
        PerfEunit exist = unit("u1", "g1", "self_eval", "自评", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        //同组只有自己：引用自己不在"位次在前"集合中，拒
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(exist));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"self_eval\"]");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        assertEquals(true, ex.getMessage().contains("只读回显"));
    }

    @Test
    void showUnitsRejectsMissingAndLaterAndCrossGroup() {
        //u2(领导评,sort2) 同组；u0 属于其他组
        PerfEunit self = unit("u1", "g1", "self_eval", "自评", 1);
        PerfEunit leader = unit("u2", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findById("u1")).thenReturn(self);
        //本单元 sort=1，集合"位次在前"为空→任何引用都拒（ghost/后面的 leader/跨组同效）
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(self, leader));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"ghost\"]");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        //第一位的单元引用排在后面的单元也拒（业务顺序倒置）
        dto.setShowunits("[\"leader\"]");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
    }

    @Test
    void showUnitsSucceedsForEarlierUnitInSameGroup() {
        //u1(自评,sort1) 在前，u2(领导评,sort2) 引用它合法
        PerfEunit self = unit("u1", "g1", "self_eval", "自评", 1);
        PerfEunit leader = unit("u2", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findById("u2")).thenReturn(leader);
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(self, leader));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"self_eval\"]");
        service.editUnit("u2", dto);
        assertEquals("[\"self_eval\"]", leader.getShowunits());
    }

    @Test
    void editWithSortcodeRearrangesSiblings() {
        PerfEunit u1 = unit("u1", "g1", "self_eval", "自评", 1);
        PerfEunit u2 = unit("u2", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u1, u2)));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setSortcode(2);//自评挪到第 2 位
        service.editUnit("u1", dto);
        assertEquals(1, u2.getSortcode());
        assertEquals(2, u1.getSortcode());
    }

    @Test
    void deleteBlockedWhenReferencedByShowUnits() {
        PerfEunit self = unit("u1", "g1", "self_eval", "自评", 1);
        PerfEunit leader = unit("u2", "g1", "leader", "领导评", 2);
        leader.setShowunits("[\"self_eval\"]");
        when(perfEunitDao.findById("u1")).thenReturn(self);
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(self, leader));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteUnit("u1"));
        assertEquals(true, ex.getMessage().contains("领导评"));
        verify(perfEunitDao, never()).deleteById(anyString());
    }

    @Test
    void deleteBlockedWhenReferencedByGroupFormula() {
        //F5：本组 ITEMAGG 公式引用本单元（{grp.<unitkey>.xxx}）时拒删
        PerfEunit u1 = unit("u1", "g1", "self_eval", "自评", 1);
        PerfGroup owner = new PerfGroup();
        owner.setId("g1");
        owner.setFormula("{grp.self_eval.total} * 0.8");
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u1));
        when(perfGroupDao.findById("g1")).thenReturn(owner);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteUnit("u1"));
        assertTrue(ex.getMessage().contains("公式"));
        verify(perfEunitDao, never()).deleteById(anyString());
    }

    @Test
    void deleteSucceedsAndRenumbersGroup() {
        PerfEunit u1 = unit("u1", "g1", "self_eval", "自评", 1);
        PerfEunit u2 = unit("u2", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u1, u2));
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u2)));
        service.deleteUnit("u1");
        verify(perfEunitDao).deleteById("u1");
        assertEquals(1, u2.getSortcode());//删除后位次收编
    }

    /*------------ F4b：RATABLEJSON 字段级共填（P2-17/P2-26） ------------*/

    private PerfGitem gitem(String id) {
        PerfGitem g = new PerfGitem();
        g.setId(id);
        g.setState("1");
        g.setGroupid("g1");
        g.setIndid("ind1");
        return g;
    }

    private PerfIvalue ivalue(String key) {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype("1");
        return v;
    }

    @Test
    void ratableRejectsDeadGitemKey() {
        //键=本组现存挂接，失效键拒绝（红行人工消解）
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(ivalue("content")));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setRatablejson("{\"gi_ghost\":{\"values\":[\"content\"]}}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(dto));
        assertEquals(true, ex.getMessage().contains("gi_ghost"));
    }

    @Test
    void ratableRejectsDeadValueKey() {
        PerfGitem gi = gitem("gi1");
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi)));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(ivalue("content")));
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setRatablejson("{\"gi1\":{\"values\":[\"ghost_val\"]}}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(dto));
        assertEquals(true, ex.getMessage().contains("ghost_val"));
    }

    @Test
    void ratableIgnoresLegacyEchoKey() {
        //2026-11-03 起 echo 键废弃（回显归 SHOWUNITS）：旧数据带 echo 不报错，归一化后不再输出
        PerfGitem gi = gitem("gi1");
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi)));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(
                List.of(ivalue("content"), ivalue("score")));
        PerfEunit u0 = unit("u0", "g1", "self_eval", "自评", 1);
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u0, u1)));
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setRatablejson("{\"gi1\":{\"echo\":true,\"values\":[\"score\",\"score\"]}}");
        service.editUnit("u1", dto);
        assertEquals("{\"gi1\":{\"values\":[\"score\"]}}", u1.getRatablejson());
    }

    @Test
    void ratableKeepsEmptyEntriesAsViewOnlyAndDedups() {
        //2026-11-04 三态拍板：values 空数组=该挂接只看不填，空条目保留（区别于"缺键=全值可评"）；
        //保存期不拦"单元整体无可填值"，交 F6 校验；非空条目仍去重归一
        PerfGitem gi = gitem("gi1");
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi)));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(
                List.of(ivalue("content"), ivalue("score")));
        PerfEunit u0 = unit("u0", "g1", "self_eval", "自评", 1);
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u0, u1)));
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        //空条目保留：只看不填（全条目皆空也放行，F6 兜底）
        dto.setRatablejson("{\"gi1\":{\"values\":[]}}");
        service.editUnit("u1", dto);
        assertEquals("{\"gi1\":{\"values\":[]}}", u1.getRatablejson());
        //非空条目照常去重归一
        dto.setRatablejson("{\"gi1\":{\"values\":[\"score\",\"score\"]}}");
        service.editUnit("u1", dto);
        assertEquals("{\"gi1\":{\"values\":[\"score\"]}}", u1.getRatablejson());
        //混合条目：空条目与白名单条目共存（gi2 只看不填、gi1 限填 score）
        PerfGitem gi2 = gitem("gi2");
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi, gi2)));
        dto.setRatablejson("{\"gi1\":{\"values\":[\"score\"]},\"gi2\":{\"values\":[]}}");
        service.editUnit("u1", dto);
        assertEquals("{\"gi1\":{\"values\":[\"score\"]},\"gi2\":{\"values\":[]}}",
                u1.getRatablejson());
    }

    @Test
    void ratableClearAndUnchangedSkipWiring() {
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        u1.setRatablejson("{\"gi1\":{\"values\":[\"score\"]}}");
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(unit("u0", "g1", "self_eval", "自评", 1), u1)));
        //清空→专用 SET NULL
        PerfEunitSaveDto clear = saveDto("2", "NONE");
        clear.setRatablejson("");
        service.editUnit("u1", clear);
        verify(perfEunitDao).clearRatablejson("u1");
        //未改动（同串）跳过重校验：即使挂接已被删（findByGroup 空）也不打回（移位保护）
        PerfEunit u2 = unit("u2", "g1", "peer", "同事评", 2);
        u2.setRatablejson("{\"gi_gone\":{\"values\":[\"x\"]}}");
        when(perfEunitDao.findById("u2")).thenReturn(u2);
        PerfEunitSaveDto same = saveDto("2", "NONE");
        same.setRatablejson(u2.getRatablejson());
        service.editUnit("u2", same);
        assertEquals(u2.getRatablejson(), "{\"gi_gone\":{\"values\":[\"x\"]}}");
        verify(perfEunitDao, never()).clearRatablejson("u2");
    }

    /*------------ P4-echo：回显字段 SHOWVALUEJSON + 锁行 SHOWROWLOCK + 行公式交叉校验 ------------*/

    private PerfGitem echoGitem() {
        PerfGitem gi = gitem("gi1");
        gi.setIndid("ind1");
        gi.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.score} * {echo.weight} / {echo.rows.weight.sum}\"}");
        return gi;
    }

    @Test
    void rowLockRequiresShowUnits() {
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowrowlock("1");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        assertTrue(ex.getMessage().contains("锁定动态行"));
    }

    @Test
    void showValueJsonRejectsDeadKeysAndClearsWithoutShowUnits() {
        PerfGitem gi = gitem("gi1");
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi)));
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(ivalue("score")));
        PerfEunit u0 = unit("u0", "g1", "self_eval", "自评", 1);
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u0, u1)));
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        //失效挂接键拒绝
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"self_eval\"]");
        dto.setShowvaluejson("{\"gi_ghost\":{\"values\":[\"score\"]}}");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        //失效值 key 拒绝
        dto.setShowvaluejson("{\"gi1\":{\"values\":[\"ghost\"]}}");
        assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        //无回显单元时回显字段强制清空
        dto.setShowunits(null);
        dto.setShowvaluejson("{\"gi1\":{\"values\":[\"score\"]}}");
        service.editUnit("u1", dto);
        assertNull(u1.getShowvaluejson());
        //有回显单元但 values 全空：回显字段无第三态，空条目剔除→null（对照 ratable 保留空条目）
        dto.setShowunits("[\"self_eval\"]");
        dto.setShowvaluejson("{\"gi1\":{\"values\":[]}}");
        service.editUnit("u1", dto);
        assertNull(u1.getShowvaluejson());
    }

    @Test
    void echoFormulaMustReferenceConfiguredFieldAndSource() {
        PerfGitem gi = echoGitem();
        when(perfGitemDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(gi)));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(ivalue("score"), ivalue("weight")));
        PerfEunit u0 = unit("u0", "g1", "self_eval", "自评", 1);
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u0, u1)));
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        //行公式引 echo.weight 但回显字段只勾 score → 拒
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"self_eval\"]");
        dto.setShowvaluejson("{\"gi1\":{\"values\":[\"score\"]}}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        assertTrue(ex.getMessage().contains("只读回显"), ex.getMessage());
        //勾上 weight 后通过（未传锁行，默认 0）
        dto.setShowvaluejson("{\"gi1\":{\"values\":[\"score\",\"weight\"]}}");
        service.editUnit("u1", dto);
        assertEquals("0", u1.getShowrowlock());
        //限定源不在名单内 → 拒
        gi.setAggrfunc(gi.getAggrfunc().replace("{echo.weight}", "{echo.ghost.weight}"));
        RuntimeException ex2 = assertThrows(RuntimeException.class, () -> service.editUnit("u1", dto));
        assertTrue(ex2.getMessage().contains("名单"));
    }

    @Test
    void rowLockWithShowUnitsPersists() {
        PerfEunit u0 = unit("u0", "g1", "self_eval", "自评", 1);
        PerfEunit u1 = unit("u1", "g1", "leader", "领导评", 2);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(u0, u1)));
        when(perfEunitDao.findById("u1")).thenReturn(u1);
        PerfEunitSaveDto dto = saveDto("2", "NONE");
        dto.setShowunits("[\"self_eval\"]");
        dto.setShowrowlock("1");
        service.editUnit("u1", dto);
        assertEquals("1", u1.getShowrowlock());
    }

    /*--------------------------------- F2c-1 评价窗口下沉单元 ---------------------------------*/

    @Test
    void addWindjsonNormalizedAndDependencyValidatorInvoked() {
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setWindjson("{\"start\":\"D-5\",\"end\":\"D+10\"}");
        PerfEunit saved = service.addUnit(dto);
        assertEquals("{\"start\":\"D-5\",\"end\":\"D+10\"}", saved.getWindjson());
        //落库后跑全项目窗口依赖校验（三入口同一把尺）
        verify(windowDependencyValidator).validateOrThrow(any(), any());
    }

    @Test
    void addRejectsBadWindjson() {
        PerfEunitSaveDto bad = saveDto("1", "NONE");
        bad.setWindjson("{\"start\":\"D+10\",\"end\":\"D-5\"}");//起晚于止
        assertThrows(RuntimeException.class, () -> service.addUnit(bad));
    }

    @Test
    void editClearWindjsonCallsMapperSetNull() {
        PerfEunit exist = unit("u1", "g1", "leader", "领导评", 1);
        exist.setWindjson("{\"start\":\"D-5\",\"end\":\"D+10\"}");
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(exist)));
        //dto 不带 windjson（=清空）：通用 update 跳 null 列，须走专用 SET NULL
        service.editUnit("u1", saveDto("2", "NONE"));
        verify(perfEunitDao).clearWindjson("u1");
    }

    @Test
    void editValidatorErrorPropagatesAndRollsBack() {
        //D-25：仅形状类 ERROR 透传回滚；时序/环为 WARNING 不抛（由 validateOrThrow 内部分流，mock 模拟 ERROR）
        PerfEunit exist = unit("u1", "g1", "leader", "领导评", 1);
        when(perfEunitDao.findById("u1")).thenReturn(exist);
        when(perfEunitDao.findByGroup("g1")).thenReturn(new ArrayList<>(List.of(exist)));
        doThrow(new RuntimeException("评价窗口起偏移不能晚于止偏移"))
                .when(windowDependencyValidator).validateOrThrow(any(), any());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.editUnit("u1", saveDto("2", "NONE")));
        assertTrue(ex.getMessage().contains("起偏移不能晚于止偏移"));
    }

    /*------------ F6-4：7 型 EVALREF v3 数据提取 ------------*/

    private PerfIvalue scorableIvalue(String key, String type) {
        PerfIvalue v = new PerfIvalue();
        v.setIndid("ind1");
        v.setValuekey(key);
        v.setName(key);
        v.setValuetype(type);
        if ("3".equals(type)) {
            v.setScale(2);
            v.setMinval(new java.math.BigDecimal("0"));
            v.setMaxval(new java.math.BigDecimal("100"));
        }
        return v;
    }

    private PerfDataRegister numberRegister(java.math.BigDecimal maxval) {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg1");
        r.setRegname("数字注册行");
        r.setIndid("ind1");
        r.setValuekey("value");
        r.setValuetype("3");
        r.setScale(2);
        r.setMinval(java.math.BigDecimal.ZERO);
        r.setMaxval(maxval);
        return r;
    }

    private PerfDataRegister optionRegister() {
        PerfDataRegister r = new PerfDataRegister();
        r.setId("reg2");
        r.setRegname("选项注册行");
        r.setIndid("ind1");
        r.setValuekey("level");
        r.setValuetype("11");
        r.setOptionsjson("[{\"label\":\"满意\",\"value\":\"opt_a\",\"score\":100},"
                + "{\"label\":\"一般\",\"value\":\"opt_b\",\"score\":60}]");
        return r;
    }

    /** v3 文档（单挂接单值，valuekey 可指定；aggr 支持裸词或 JSON 串，用 JSONObject 装配防引号拼接损坏） */
    private String extractDoc(String valuekey, String aggr, String missing, Object defval) {
        return extractDoc("gi1", valuekey, aggr, missing, defval);
    }

    /** v3 文档（gitemId 可指定，供共评组 g4/gi4 夹具复用） */
    private String extractDoc(String gitemId, String valuekey, String aggr, String missing, Object defval) {
        java.util.LinkedHashMap<String, Object> order = new java.util.LinkedHashMap<>();
        com.alibaba.fastjson2.JSONObject conf = new com.alibaba.fastjson2.JSONObject(order);
        if (aggr.trim().startsWith("{")) {
            conf.put("aggr", com.alibaba.fastjson2.JSON.parse(aggr));
        } else {
            conf.put("aggr", aggr);
        }
        conf.put("missing", missing);
        conf.put("defval", defval);
        com.alibaba.fastjson2.JSONObject values =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        values.put(valuekey, conf);
        com.alibaba.fastjson2.JSONObject entry =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        entry.put("values", values);
        com.alibaba.fastjson2.JSONObject items =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        items.put(gitemId, entry);
        com.alibaba.fastjson2.JSONObject doc =
                new com.alibaba.fastjson2.JSONObject(new java.util.LinkedHashMap<>());
        doc.put("name", "ERP 推送");
        doc.put("items", items);
        return doc.toJSONString();
    }

    private void stubNumericExtractBed() {
        when(perfGitemDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(scorableIvalue("value", "3")));
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(numberRegister(new java.math.BigDecimal("100"))));
    }

    @Test
    void addType7ExtractSucceedsWithCanonicalFields() {
        stubNumericExtractBed();
        PerfEunit saved = service.addUnit(saveDto("7", extractDoc("value", "sum", "block", null)));
        assertEquals("7", saved.getEvaltype());
        assertEquals("1", saved.getFailsafe());
        assertEquals("0", saved.getAnonymous());
        assertEquals("avg", saved.getUnitaggr());
        assertNull(saved.getRatablejson());
        assertNull(saved.getShowunits());
        com.alibaba.fastjson2.JSONObject o =
                com.alibaba.fastjson2.JSON.parseObject(saved.getEvalref());
        assertEquals("ERP 推送", o.getString("name"));
        assertEquals("sum", o.getJSONObject("items").getJSONObject("gi1")
                .getJSONObject("values").getJSONObject("value").getString("aggr"));
    }

    @Test
    void addType7RejectsMissingRegisterRow() {
        when(perfGitemDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(scorableIvalue("value", "3")));
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of());
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("7", extractDoc("value", "sum", "block", null))));
        assertTrue(ex.getMessage().contains("数据注册行"));
    }

    @Test
    void addType7RejectsNonScorableValueType() {
        when(perfGitemDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(scorableIvalue("value", "1")));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("7", extractDoc("value", "sum", "block", null))));
        assertTrue(ex.getMessage().contains("仅数字/选项"));
        verify(perfDataRegisterDao, never()).listEnabledByIndAndValue(anyString(), anyString());
    }

    @Test
    void optionValueOnlyAllowsLastAndCountRatio() {
        when(perfGitemDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(scorableIvalue("level", "11")));
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind1", "level"))
                .thenReturn(List.of(optionRegister()));
        //数字聚合作用于选项→拒
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addUnit(saveDto("7", extractDoc("level", "sum", "block", null))));
        assertTrue(ex.getMessage().contains("仅支持"));
        //最新一条合法
        PerfEunit saved = service.addUnit(saveDto("7", extractDoc("level", "last", "block", null)));
        assertEquals("last", com.alibaba.fastjson2.JSON.parseObject(saved.getEvalref())
                .getJSONObject("items").getJSONObject("gi1").getJSONObject("values")
                .getJSONObject("level").getString("aggr"));
    }

    @Test
    void countRatioRejectsMissingMaxvalAndDefvalOutOfRange() {
        when(perfGitemDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(gitem("gi1"))));
        when(perfIvalueDao.findByIndid("ind1"))
                .thenReturn(List.of(scorableIvalue("value", "3")));
        //MAXVAL 空→达标率保存拒绝
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(numberRegister(null)));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(saveDto("7",
                extractDoc("value", "{\"fn\":\"count_ratio\",\"rate\":0.8}", "block", null))));
        assertTrue(ex.getMessage().contains("上限"), "ACTUAL: " + ex.getMessage());
        //补回 MAXVAL；defval 越上限仍拒
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind1", "value"))
                .thenReturn(List.of(numberRegister(new java.math.BigDecimal("100"))));
        RuntimeException dv = assertThrows(RuntimeException.class, () -> service.addUnit(saveDto("7",
                extractDoc("value", "avg", "defval", 101))));
        assertTrue(dv.getMessage().contains("上限"));
        //合法 defval 通过
        PerfEunit ok = service.addUnit(saveDto("7", extractDoc("value", "avg", "defval", 50)));
        assertEquals(50, com.alibaba.fastjson2.JSON.parseObject(ok.getEvalref())
                .getJSONObject("items").getJSONObject("gi1").getJSONObject("values")
                .getJSONObject("value").getIntValue("defval"));
    }

    @Test
    void d12Released_allowsSharedGitemAcrossExtractAndManualUnits() {
        //F6-5（2026-11-18 拍板放开 D-12）：所有评价人类型规则一致，数据提取只是自动取数，
        //同一指标允许多个单元共评，各出各票按单元权重合并，保存期不再互斥
        stubNumericExtractBed();
        //场景一：同组另一个 7 型单元已接管 gi1——再建一个接管同指标的 7 型单元，放行
        PerfEunit siblingExtract = unit("uX", "g1", "ext2", "外部2", 1);
        siblingExtract.setEvaltype("7");
        siblingExtract.setEvalref(extractDoc("value", "sum", "block", null));
        when(perfEunitDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(siblingExtract)));
        PerfEunit savedExtract = service.addUnit(saveDto("7", extractDoc("value", "sum", "block", null)));
        assertEquals("7", savedExtract.getEvaltype());

        //场景二：同组人工单元缺省宇宙=全值可评（含 gi1），与提取单元共评——同样放行
        PerfEunit manual = unit("uM", "g1", "manual", "人工", 1);
        manual.setEvaltype("1");
        manual.setRatablejson(null);
        when(perfEunitDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(manual)));
        PerfEunit saved2 = service.addUnit(saveDto("7", extractDoc("value", "sum", "block", null)));
        assertEquals("7", saved2.getEvaltype());
    }

    @Test
    void manualUnitAllowedAlongsideExtractedGitem() {
        //D-12 放开后反向闸同步拆除：人工单元可评宇宙含已被提取单元接管的指标不再拦截
        stubNumericExtractBed();
        PerfEunit owner = unit("uX", "g1", "ext2", "外部2", 1);
        owner.setEvaltype("7");
        owner.setEvalref(extractDoc("value", "sum", "block", null));
        when(perfEunitDao.findByGroup("g1"))
                .thenReturn(new ArrayList<>(List.of(owner)));
        //人工单元缺省宇宙=全值可评，撞已接管 gi1 也放行；显式只看不填（空数组）同样放行
        PerfEunitSaveDto dto = saveDto("1", "NONE");
        dto.setRatablejson(null);
        PerfEunit saved = service.addUnit(dto);
        assertEquals("1", saved.getEvaltype());
        dto.setRatablejson("{\"gi1\":{\"values\":[]}}");
        PerfEunit saved2 = service.addUnit(dto);
        assertEquals("1", saved2.getEvaltype());
    }

    /*--------------------------------- F7 共评组（GROUPTYPE=4）定义层 ---------------------------------*/

    /** 共评组夹具（g4）；findByGroup 默认空 list=组内首单元场景 */
    private PerfGroup sharedGroup() {
        PerfGroup g = group("g4", "4");
        when(perfGroupDao.findById("g4")).thenReturn(g);
        return g;
    }

    /** 共评组通道入参：隐藏字段故意带“错误/非中性”值，验证后端白名单强制覆盖，前端入参不被采信 */
    private PerfEunitSaveDto sharedDto(String evaltype) {
        PerfEunitSaveDto dto = new PerfEunitSaveDto();
        dto.setGroupid("g4");
        dto.setUnitkey("shared_one");
        dto.setName("共评通道");
        dto.setEvaltype(evaltype);
        dto.setEvalref("NONE");
        dto.setFailsafe("2");   //共评组应被钉为 1
        dto.setUnitaggr("median"); //共评组应被钉为 avg
        dto.setAnonymous("1");  //共评组应被钉为 0
        dto.setItemagg("sum");  //共评组应被钉为 weighted_sum
        dto.setFormulaItem("{ind.x}"); //共评组无票内公式，应清空
        dto.setWeight(new java.math.BigDecimal("100")); //共评组无单元权重，应清空
        dto.setShowunits("[\"old\"]"); //共评组无来源回显，应清空
        dto.setShowrowlock("1"); //应钉为 0
        return dto;
    }

    @Test
    void sharedGroupUnitPinsNeutralHiddenFields() {
        sharedGroup();
        PerfEunit saved = service.addUnit(sharedDto("1"));
        //NOT NULL 三列中性值（严重项①：UNITAGGR/ITEMAGG/ANONYMOUS 非空 + DTO 必填）
        assertEquals("1", saved.getFailsafe());
        assertEquals("0", saved.getAnonymous());
        assertEquals("avg", saved.getUnitaggr());
        assertEquals("weighted_sum", saved.getItemagg());
        //仅 WEIGHT/FORMULAITEM 置 NULL；SHOWUNITS 置 NULL、SHOWROWLOCK=0
        assertNull(saved.getFormulaItem());
        assertNull(saved.getWeight());
        assertNull(saved.getShowunits());
        assertEquals("0", saved.getShowrowlock());
        //人工通道解析结果保留
        assertEquals("1", saved.getEvaltype());
        assertEquals("NONE", saved.getEvalref());
    }

    @Test
    void sharedGroupRejectsType6() {
        sharedGroup();
        //6 型 360 角色组永久禁入普通组
        RuntimeException e6 = assertThrows(RuntimeException.class,
                () -> service.addUnit(sharedDto("6")));
        assertTrue(e6.getMessage().contains("共评组"));
        verify(perfEunitDao, never()).insert(any());
    }

    /** F7-S4 共评 7 型床：g4/gi4/ind4 数字计分值 + 启用注册行 */
    private void stubSharedExtractBed() {
        PerfGitem gi4 = new PerfGitem();
        gi4.setId("gi4");
        gi4.setState("1");
        gi4.setGroupid("g4");
        gi4.setIndid("ind4");
        gi4.setDynamicadd("0");
        when(perfGitemDao.findByGroup("g4")).thenReturn(new ArrayList<>(List.of(gi4)));
        PerfIvalue iv = new PerfIvalue();
        iv.setIndid("ind4");
        iv.setValuekey("value");
        iv.setName("value");
        iv.setValuetype("3");
        iv.setScale(2);
        iv.setMinval(java.math.BigDecimal.ZERO);
        iv.setMaxval(new java.math.BigDecimal("100"));
        when(perfIvalueDao.findByIndid("ind4")).thenReturn(List.of(iv));
        PerfDataRegister reg = new PerfDataRegister();
        reg.setId("reg4");
        reg.setRegname("共评数字注册行");
        reg.setIndid("ind4");
        reg.setValuekey("value");
        reg.setValuetype("3");
        reg.setScale(2);
        reg.setMinval(java.math.BigDecimal.ZERO);
        reg.setMaxval(new java.math.BigDecimal("100"));
        when(perfDataRegisterDao.listEnabledByIndAndValue("ind4", "value"))
                .thenReturn(List.of(reg));
    }

    @Test
    void sharedGroupType7ExtractSucceedsAndPinsHiddenFields() {
        sharedGroup();
        stubSharedExtractBed();
        PerfEunitSaveDto dto = sharedDto("7");
        dto.setEvalref(extractDoc("gi4", "value", "sum", "block", null));
        //入参故意带人工宇宙/展示槽，7 型应强制钉 null
        dto.setRatablejson("{\"gi4\":{\"values\":[\"value\"]}}");
        dto.setShowvaluejson("{\"gi4\":{\"values\":[\"value\"]}}");
        PerfEunit saved = service.addUnit(dto);

        assertEquals("7", saved.getEvaltype());
        //中性值白名单与人工通道同尺
        assertEquals("1", saved.getFailsafe());
        assertEquals("0", saved.getAnonymous());
        assertEquals("avg", saved.getUnitaggr());
        assertEquals("weighted_sum", saved.getItemagg());
        assertNull(saved.getWeight());
        assertNull(saved.getFormulaItem());
        assertNull(saved.getShowunits());
        assertEquals("0", saved.getShowrowlock());
        //7 型无人工填写宇宙/展示槽
        assertNull(saved.getRatablejson());
        assertNull(saved.getShowvaluejson());
        //EVALREF v3 原样保留
        com.alibaba.fastjson2.JSONObject o =
                com.alibaba.fastjson2.JSON.parseObject(saved.getEvalref());
        assertEquals("sum", o.getJSONObject("items").getJSONObject("gi4")
                .getJSONObject("values").getJSONObject("value").getString("aggr"));
    }

    @Test
    void sharedGroupType7RejectsSkipPolicy() {
        sharedGroup();
        stubSharedExtractBed();
        PerfEunitSaveDto dto = sharedDto("7");
        dto.setEvalref(extractDoc("gi4", "value", "sum", "skip", null));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(dto));
        assertTrue(ex.getMessage().contains("跳过"), ex.getMessage());
        verify(perfEunitDao, never()).insert(any());
    }

    @Test
    void sharedGroupType7RejectsDynamicGitem() {
        sharedGroup();
        stubSharedExtractBed();
        //挂接改动态指标：保存期硬拦
        PerfGitem dynamic = perfGitemDao.findByGroup("g4").get(0);
        dynamic.setDynamicadd("1");
        PerfEunitSaveDto dto = sharedDto("7");
        dto.setEvalref(extractDoc("gi4", "value", "sum", "block", null));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addUnit(dto));
        assertTrue(ex.getMessage().contains("动态指标"), ex.getMessage());
        verify(perfEunitDao, never()).insert(any());
    }

    @Test
    void sharedGroupFirstUnitHasNoDefaultWeight() {
        sharedGroup();
        //共评组不套用环评组“首单元默认权重 100”，WEIGHT 恒 NULL
        PerfEunitSaveDto dto = sharedDto("1");
        PerfEunit saved = service.addUnit(dto);
        assertNull(saved.getWeight());
    }

    @Test
    void sharedGroupKeepsReadOnlyDisplayWithoutShowUnits() {
        //N19：共评组只读展示槽（SHOWVALUEJSON）独立于 SHOWUNITS——领导通道只填 leader、只读看 self（本人自评）
        sharedGroup();
        PerfGitem gi = new PerfGitem();
        gi.setId("gi4");
        gi.setState("1");
        gi.setGroupid("g4");
        gi.setIndid("ind4");
        when(perfGitemDao.findByGroup("g4")).thenReturn(List.of(gi));
        PerfIvalue vSelf = new PerfIvalue();
        vSelf.setIndid("ind4");
        vSelf.setValuekey("self");
        vSelf.setValuetype("3");
        PerfIvalue vLeader = new PerfIvalue();
        vLeader.setIndid("ind4");
        vLeader.setValuekey("leader");
        vLeader.setValuetype("3");
        when(perfIvalueDao.findByIndid("ind4")).thenReturn(List.of(vSelf, vLeader));

        PerfEunitSaveDto dto = sharedDto("1");
        dto.setRatablejson("{\"gi4\":{\"values\":[\"leader\"]}}");
        dto.setShowvaluejson("{\"gi4\":{\"values\":[\"self\"]}}");
        PerfEunit saved = service.addUnit(dto);

        //无前排单元（SHOWUNITS 恒空），只读展示仍独立落库；填写宇宙与展示槽互不覆盖
        assertNull(saved.getShowunits());
        assertEquals("{\"gi4\":{\"values\":[\"self\"]}}", saved.getShowvaluejson());
        assertEquals("{\"gi4\":{\"values\":[\"leader\"]}}", saved.getRatablejson());
    }
}
