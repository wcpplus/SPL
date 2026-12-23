package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfGroupAddDto;
import org.farm2.perf.dto.PerfGroupEditDto;
import org.farm2.perf.service.impl.PerfGroupServiceImpl;
import org.farm2.tools.db.commons.FarmUUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfGroupServiceImpl 结构规则分支测试（Mockito，无需 DB）：
 * 建组父级合法性/根唯一/key 查重、面板白名单与根组权重、删除保护、移动防环/跨项目/类型。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfGroupServiceImplTest {

    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private org.farm2.perf.dao.PerfGitemDao perfGitemDao;
    @Mock
    private org.farm2.perf.dao.PerfIndicatorDao perfIndicatorDao;
    @Mock
    private org.farm2.perf.dao.PerfIvalueDao perfIvalueDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private org.farm2.perf.dao.PerfTdataGroupDao perfTdataGroupDao;
    @Mock
    private PerfWindowDependencyValidator windowDependencyValidator;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfGroupServiceImpl service;

    private PerfProject project;
    private PerfGroup root;
    /** 最近一次 insert 的实体（模拟 SuperDao 的 ID 回填） */
    private PerfGroup lastInserted;

    @BeforeEach
    void setUp() {
        project = new PerfProject();
        project.setId("p1");
        project.setState("1");

        root = group("rootid", "p1", "NONE", "root_aaaaaaaa", "总分", "1");
        root.setTreecode("rootid");

        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(perfGroupDao.findByProjectAndGrpKey(anyString(), anyString())).thenReturn(null);
        when(perfGroupDao.findByParentid(anyString())).thenReturn(List.of());
        //纯收集子组判定的装配查询：默认空夹具（无挂接=无子组可判纯收集，各用例按需覆写）
        when(perfGitemDao.findAllByProject(anyString())).thenReturn(List.of());
        when(perfIvalueDao.findByIndids(any())).thenReturn(List.of());

        //insert 回填 32 位 ID（与 SuperDao 生产行为一致）
        doAnswer(inv -> {
            PerfGroup g = inv.getArgument(0);
            FarmUUID.to(g, "id");
            lastInserted = g;
            return null;
        }).when(perfGroupDao).insert(any());
        //findById：根组/最新插入实体（initTreeCode 需要回读）
        when(perfGroupDao.findById(anyString())).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if ("rootid".equals(id)) {
                return root;
            }
            if (lastInserted != null && id.equals(lastInserted.getId())) {
                return lastInserted;
            }
            return null;
        });
    }

    private PerfGroup group(String id, String projectId, String parentId, String grpkey,
                            String name, String grouptype) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid(projectId);
        g.setParentid(parentId);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setGrouptype(grouptype);
        g.setTreecode(id);
        g.setSortcode(1);
        return g;
    }

    private PerfEunit unit(String id, String groupId, String unitkey) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setProjectid("p1");
        u.setGroupid(groupId);
        u.setUnitkey(unitkey);
        u.setName(unitkey);
        u.setState("1");
        return u;
    }

    private PerfGroupAddDto addDto(String parentId, String grpkey, String name, String type) {
        PerfGroupAddDto dto = new PerfGroupAddDto();
        dto.setProjectid("p1");
        dto.setParentid(parentId);
        dto.setGrpkey(grpkey);
        dto.setName(name);
        dto.setGrouptype(type);
        return dto;
    }

    @Test
    void addEvalGroupUnderRootSucceeds() {
        PerfGroup saved = service.addGroup(addDto("rootid", "performance", "业绩", "2"));
        assertEquals("p1", saved.getProjectid());
        assertEquals("rootid", saved.getParentid());
        assertEquals("2", saved.getGrouptype());
        assertEquals(1, saved.getSortcode());
        assertEquals(0, saved.getInitscore().signum());
        assertNull(saved.getWeight());
        //TREECODE 回填为 父+自身
        assertEquals("rootid" + saved.getId(), saved.getTreecode());
    }

    @Test
    void addGroupWithWeightPersists() {
        //建组弹窗可顺手配权重：落库即带值，不用再跑右侧面板
        PerfGroupAddDto dto = addDto("rootid", "performance", "业绩", "2");
        dto.setWeight(new BigDecimal("30.5"));
        PerfGroup saved = service.addGroup(dto);
        assertEquals(0, saved.getWeight().compareTo(new BigDecimal("30.5")));
    }

    @Test
    void addGroupRejectsOutOfRangeWeight() {
        PerfGroupAddDto over = addDto("rootid", "performance", "业绩", "2");
        over.setWeight(new BigDecimal("120"));
        assertThrows(RuntimeException.class, () -> service.addGroup(over));
        PerfGroupAddDto badScale = addDto("rootid", "performance2", "业绩二", "2");
        badScale.setWeight(new BigDecimal("1.234"));
        assertThrows(RuntimeException.class, () -> service.addGroup(badScale));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsInvalidOrReservedGrpkey() {
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "Performance", "业绩", "2")));
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "total", "业绩", "2")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsDuplicateGrpkey() {
        when(perfGroupDao.findByProjectAndGrpKey("p1", "performance"))
                .thenReturn(group("x", "p1", "rootid", "performance", "旧", "2"));
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "performance", "业绩", "2")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsGrpkeyCollidingWithUnitKey() {
        //E3 跨表查重反向一半：GRPKEY 也不得撞同项目 UNITKEY（公式坐标同空间）
        org.farm2.perf.domain.PerfEunit unit = new org.farm2.perf.domain.PerfEunit();
        unit.setId("u1");
        unit.setUnitkey("u_custom");
        when(perfEunitDao.findByProjectAndUnitKey("p1", "u_custom")).thenReturn(unit);
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "u_custom", "业绩", "2")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsNoneParent() {
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("NONE", "agg", "聚合", "1")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsParentThatIsEvalGroup() {
        PerfGroup evalParent = group("ev", "p1", "rootid", "quality", "素质", "2");
        when(perfGroupDao.findById("ev")).thenReturn(evalParent);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("ev", "sub", "子", "1")));
        assertTrue(ex.getMessage().contains("环评组"));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsCrossProjectParent() {
        PerfGroup otherRoot = group("root2", "p2", "NONE", "root_bbbbbbbb", "总分", "1");
        when(perfGroupDao.findById("root2")).thenReturn(otherRoot);
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("root2", "sub", "子", "2")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void addRejectsBadTypeAndBlankName() {
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "g1", "名", "9")));
        assertThrows(RuntimeException.class,
                () -> service.addGroup(addDto("rootid", "g1", "  ", "1")));
        verify(perfGroupDao, never()).insert(any());
    }

    @Test
    void editWhitelistUpdatesFields() {
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        exist.setWeight(new BigDecimal("30"));
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩组");
        dto.setWeight(new BigDecimal("70"));
        dto.setMaxscore(new BigDecimal("100"));
        dto.setInitscore(new BigDecimal("0"));
        service.editGroup("g1", dto);
        assertEquals("业绩组", exist.getName());
        assertEquals(0, exist.getWeight().compareTo(new BigDecimal("70")));
        assertEquals("performance", exist.getGrpkey(), "GRPKEY 必须锁定");
        assertEquals("2", exist.getGrouptype(), "GROUPTYPE 不可改");
        verify(perfGroupDao).update(exist);
        verify(perfGroupDao, never()).clearWeight(anyString());
    }

    @Test
    void editMinScoreAcceptsNegativeButNotAboveMax() {
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "纪律", "2");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        //负数下限合法（扣分业务）
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("纪律");
        dto.setMaxscore(new BigDecimal("100"));
        dto.setMinscore(new BigDecimal("-50"));
        service.editGroup("g1", dto);
        assertEquals(0, exist.getMinscore().compareTo(new BigDecimal("-50")));

        //下限高于上限拒
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("纪律");
        bad.setMaxscore(new BigDecimal("60"));
        bad.setMinscore(new BigDecimal("80"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("g1", bad));
        assertTrue(ex.getMessage().contains("下限"));

        //空下限按 0
        PerfGroupEditDto blank = new PerfGroupEditDto();
        blank.setName("纪律");
        blank.setMinscore(null);
        service.editGroup("g1", blank);
        assertEquals(0, exist.getMinscore().compareTo(BigDecimal.ZERO));
    }

    @Test
    void editClearingWeightOnLeafUsesDedicatedUpdate() {
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        exist.setWeight(new BigDecimal("30"));
        exist.setMaxscore(new BigDecimal("100"));
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setWeight(null);
        dto.setMaxscore(null);
        dto.setInitscore(null);
        service.editGroup("g1", dto);
        assertNull(exist.getWeight());
        verify(perfGroupDao).clearWeight("g1");
        verify(perfGroupDao).clearMaxscore("g1");
        assertEquals(0, exist.getInitscore().signum(), "起始分空按 0");
    }

    @Test
    void editRootForcesWeightNull() {
        when(perfGroupDao.findById("rootid")).thenReturn(root);
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("总分");
        dto.setWeight(new BigDecimal("99"));//绕传也必须置 NULL
        dto.setInitscore(new BigDecimal("0"));
        service.editGroup("rootid", dto);
        assertNull(root.getWeight());
        verify(perfGroupDao, never()).clearWeight(anyString());
    }

    @Test
    void editAggrWhitelist() {
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setChildaggr("avg");
        service.editGroup("g1", dto);
        assertEquals("avg", exist.getChildaggr());

        //下级汇总允许 sum（下级分量求和或基础分扣减制；公式只是汇总方式之一）
        dto.setChildaggr("sum");
        service.editGroup("g1", dto);
        assertEquals("sum", exist.getChildaggr());

        //null/空归一默认 weighted_sum
        PerfGroupEditDto blank = new PerfGroupEditDto();
        blank.setName("业绩");
        service.editGroup("g1", blank);
        assertEquals("weighted_sum", exist.getChildaggr());
        //P4-F0：票内汇总 ITEMAGG 已下沉到评分单元，组实体不再持有该列
    }

    @Test
    void editChildFormulaPersists() {
        //P4-F0：组上只保留 CHILD 公式（单元汇总 {grp.单元.total}）；FORMULAITEM 已下沉评分单元
        PerfGroup eval = group("g1", "p1", "rootid", "perf", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(eval);
        PerfEunit u = new PerfEunit();
        u.setId("u1");
        u.setUnitkey("u001");
        u.setGroupid("g1");
        when(perfEunitDao.findByGroup("g1")).thenReturn(List.of(u));
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, eval));

        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setChildaggr("formula");
        dto.setFormula("{grp.u001.total} * 0.8");
        service.editGroup("g1", dto);
        assertEquals("{grp.u001.total} * 0.8", eval.getFormula());
    }

    @Test
    void editFormulaRequiresExpressionAndStaticCheck() {
        //CHILD 场景：聚合组选 formula，空表达式拒
        PerfGroup agg = group("g1", "p1", "rootid", "biz", "业务", "1");
        when(perfGroupDao.findById("g1")).thenReturn(agg);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, agg));
        PerfGroupEditDto empty = new PerfGroupEditDto();
        empty.setName("业务");
        empty.setChildaggr("formula");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("g1", empty));
        assertTrue(ex.getMessage().contains("公式表达式必填"));
        //引用不存在的直接孩子被静态校验拦
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("业务");
        bad.setChildaggr("formula");
        bad.setFormula("{grp.ghost.total}");
        RuntimeException ex2 = assertThrows(RuntimeException.class, () -> service.editGroup("g1", bad));
        assertTrue(ex2.getMessage().contains("直接下级"));

        //合法：根组（root 无父、是聚合组）CHILD 公式引用直接子组 biz
        when(perfGroupDao.findById("rootid")).thenReturn(root);
        PerfGroupEditDto ok = new PerfGroupEditDto();
        ok.setName("总分");
        ok.setChildaggr("formula");
        ok.setFormula("{grp.biz.total}");
        service.editGroup("rootid", ok);
        assertEquals("{grp.biz.total}", root.getFormula());

        //切回枚举后 FORMULA 被清空（专用 SET NULL 路径由 clearFormula 承载）
        PerfGroupEditDto back = new PerfGroupEditDto();
        back.setName("总分");
        back.setChildaggr("weighted_sum");
        service.editGroup("rootid", back);
        assertNull(root.getFormula());
        verify(perfGroupDao).clearFormula("rootid");
    }

    @Test
    void editRefGroupFormulaWithRefRows() {
        //F5 引用汇总公式（2026-10-29 拍板方案 A）：坐标锚=被引项目 PROKEY，引用行装配进 CHILD 上下文
        PerfGroup refGroup = group("rg1", "p1", "rootid", "ref01", "外部引用", "3");
        when(perfGroupDao.findById("rg1")).thenReturn(refGroup);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, refGroup));
        //引用行：被引项目 p9（prokey=pro_931）
        org.farm2.perf.domain.PerfGroupRefproject row =
                new org.farm2.perf.domain.PerfGroupRefproject();
        row.setId("r1");
        row.setGroupid("rg1");
        row.setRefprojectid("p9");
        when(perfGroupRefprojectDao.findByGroup("rg1")).thenReturn(List.of(row));
        PerfProject p9 = new PerfProject();
        p9.setId("p9");
        p9.setProkey("pro_931");
        p9.setName("360测评");
        when(perfProjectDao.findById("p9")).thenReturn(p9);

        //合法：引用被引项目 PROKEY 的 total
        PerfGroupEditDto ok = new PerfGroupEditDto();
        ok.setName("外部引用");
        ok.setChildaggr("formula");
        ok.setFormula("{grp.pro_931.total} * 0.3");
        service.editGroup("rg1", ok);
        assertEquals("{grp.pro_931.total} * 0.3", refGroup.getFormula());

        //非法：PROKEY 不在引用行中
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("外部引用");
        bad.setChildaggr("formula");
        bad.setFormula("{grp.pro_ghost.total}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("rg1", bad));
        assertTrue(ex.getMessage().contains("直接下级"));
    }

    @Test
    void editFormulaRejectsPureCollectionChildAndAllowsScorable() {
        //根下两个评价组：业绩（数字值可出分）/合理化建议（仅文本=纯收集）
        PerfGroup score = group("g1", "p1", "rootid", "score", "业绩", "2");
        PerfGroup collect = group("g2", "p1", "rootid", "collect", "合理化建议", "2");
        when(perfGroupDao.findById("rootid")).thenReturn(root);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, score, collect));
        PerfGitem gi1 = new PerfGitem();
        gi1.setId("gi1");
        gi1.setGroupid("g1");
        gi1.setIndid("ind1");
        PerfIvalue v1 = new PerfIvalue();
        v1.setIndid("ind1");
        v1.setValuekey("score");
        v1.setValuetype("3");
        PerfGitem gi2 = new PerfGitem();
        gi2.setId("gi2");
        gi2.setGroupid("g2");
        gi2.setIndid("ind2");
        PerfIvalue v2 = new PerfIvalue();
        v2.setIndid("ind2");
        v2.setValuekey("content");
        v2.setValuetype("1");
        when(perfGitemDao.findAllByProject("p1")).thenReturn(List.of(gi1, gi2));
        when(perfIvalueDao.findByIndids(any())).thenReturn(List.of(v1, v2));

        //纯收集子组：保存期硬拦并点名
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("总分");
        bad.setChildaggr("formula");
        bad.setFormula("{grp.collect.total}");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.editGroup("rootid", bad));
        assertTrue(ex.getMessage().contains("纯收集") && ex.getMessage().contains("合理化建议"),
                "实际=" + ex.getMessage());

        //可出分子组：正常保存
        PerfGroupEditDto ok = new PerfGroupEditDto();
        ok.setName("总分");
        ok.setChildaggr("formula");
        ok.setFormula("{grp.score.total}");
        service.editGroup("rootid", ok);
        assertEquals("{grp.score.total}", root.getFormula());
    }

    @Test
    void editParamJsonEvalGroupOnly() {
        //评价组可声明引用参数（合法：项目 pro_931 的引用参数）
        PerfGroup eval = group("g1", "p1", "rootid", "perf", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(eval);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, eval));
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setParamjson("[{\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]");
        service.editGroup("g1", dto);
        assertTrue(eval.getParamjson().contains("pro_931"));

        //聚合组强制不接受参数（仅评价组可声明，即使绕传也置 null）
        PerfGroup agg = group("g2", "p1", "rootid", "biz", "业务", "1");
        agg.setParamjson("[{\"key\":\"old\",\"source\":\"history\"}]");
        when(perfGroupDao.findById("g2")).thenReturn(agg);
        PerfGroupEditDto aggDto = new PerfGroupEditDto();
        aggDto.setName("业务");
        aggDto.setParamjson("[{\"key\":\"last_score\",\"source\":\"history\"}]");
        service.editGroup("g2", aggDto);
        assertNull(agg.getParamjson());
        verify(perfGroupDao).clearParamjson("g2");
    }

    @Test
    void editRejectsOutOfRangeWeightAndScale() {
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("业绩");
        bad.setWeight(new BigDecimal("70.123"));
        assertThrows(RuntimeException.class, () -> service.editGroup("g1", bad));
        bad.setWeight(new BigDecimal("120"));
        assertThrows(RuntimeException.class, () -> service.editGroup("g1", bad));
        bad.setWeight(null);
        bad.setMaxscore(new BigDecimal("-1"));
        assertThrows(RuntimeException.class, () -> service.editGroup("g1", bad));
        verify(perfGroupDao, never()).update(any());
    }

    @Test
    void deleteRejectsRoot() {
        when(perfGroupDao.findById("rootid")).thenReturn(root);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup("rootid"));
        assertTrue(ex.getMessage().contains("根组"));
        verify(perfGroupDao, never()).deleteById(anyString());
    }

    @Test
    void deleteRejectsWhenHasChildren() {
        PerfGroup agg = group("agg", "p1", "rootid", "biz", "业务", "1");
        when(perfGroupDao.findById("agg")).thenReturn(agg);
        when(perfGroupDao.countChildren("agg")).thenReturn(2);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup("agg"));
        assertTrue(ex.getMessage().contains("2"), "提示应带出子组数，实际:" + ex.getMessage());
        verify(perfGroupDao, never()).deleteById(anyString());
    }

    @Test
    void deleteRefGroupCascadesRefRows() {
        //引用组的引用项目行随组级联物理删除（2026-11-03 起不再要求先清空）
        PerfGroup ref = group("rg1", "p1", "rootid", "ref01", "外部引用", "3");
        when(perfGroupDao.findById("rg1")).thenReturn(ref);
        when(perfGroupDao.countChildren("rg1")).thenReturn(0);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(ref));
        service.deleteGroup("rg1");
        verify(perfGroupRefprojectDao).deleteByGroupId("rg1");
        verify(perfGroupDao).deleteById("rg1");
        verify(perfTdataGroupDao).deleteByGroupId("rg1");
    }

    @Test
    void deleteLeafSucceeds() {
        PerfGroup leaf = group("ev", "p1", "rootid", "quality", "素质", "2");
        when(perfGroupDao.findById("ev")).thenReturn(leaf);
        when(perfGroupDao.countChildren("ev")).thenReturn(0);
        when(perfEunitDao.findByGroup("ev")).thenReturn(List.of());
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(leaf));
        service.deleteGroup("ev");
        //叶子组级联：挂接→单元→引用行→组→组级试算数据
        verify(perfGitemDao).deleteByGroupId("ev");
        verify(perfEunitDao).deleteByGroupId("ev");
        verify(perfGroupRefprojectDao).deleteByGroupId("ev");
        verify(perfGroupDao).deleteById("ev");
        verify(perfTdataGroupDao).deleteByGroupId("ev");
    }

    @Test
    void deleteEvalGroupCascadesUnitsAndGitems() {
        //评价组下有单元和挂接指标时直接级联删除（2026-11-03 用户拍板，不再要求先逐个清空）
        PerfGroup leaf = group("ev", "p1", "rootid", "quality", "素质", "2");
        PerfEunit u1 = unit("u1", "ev", "self");
        PerfEunit u2 = unit("u2", "ev", "boss");
        when(perfGroupDao.findById("ev")).thenReturn(leaf);
        when(perfGroupDao.countChildren("ev")).thenReturn(0);
        when(perfEunitDao.findByGroup("ev")).thenReturn(List.of(u1, u2));
        //项目内仅本组单元（无组外回显引用）
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(u1, u2));
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(leaf));
        service.deleteGroup("ev");
        verify(perfGitemDao).deleteByGroupId("ev");
        verify(perfEunitDao).deleteByGroupId("ev");
        verify(perfGroupDao).deleteById("ev");
    }

    @Test
    void deleteRejectsWhenUnitShownByOtherGroupUnit() {
        //组内单元被其他评价组的单元设为回显源（SHOWUNITS）时拒删——外部依赖不能静默断链
        PerfGroup leaf = group("ev", "p1", "rootid", "quality", "素质", "2");
        PerfGroup otherGroup = group("og", "p1", "rootid", "culture", "文化", "2");
        PerfEunit self = unit("u1", "ev", "self");
        PerfEunit outsider = unit("uo", "og", "boss");
        outsider.setShowunits("[\"self\"]");
        when(perfGroupDao.findById("ev")).thenReturn(leaf);
        when(perfGroupDao.countChildren("ev")).thenReturn(0);
        when(perfEunitDao.findByGroup("ev")).thenReturn(List.of(self));
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(self, outsider));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup("ev"));
        assertTrue(ex.getMessage().contains("回显"), "提示应说明回显引用，实际:" + ex.getMessage());
        verify(perfGroupDao, never()).deleteById(anyString());
        verify(perfEunitDao, never()).deleteByGroupId(anyString());
    }

    @Test
    void deleteRejectsWhenReferencedByRefgroups() {
        //F4：被他组 REFGROUPS 引用时删除被拒（详设 §七）
        PerfGroup leaf = group("ev", "p1", "rootid", "quality", "素质", "2");
        PerfGroup other = group("ev2", "p1", "rootid", "culture", "文化", "2");
        other.setRefgroups("[\"quality\"]");
        when(perfGroupDao.findById("ev")).thenReturn(leaf);
        when(perfGroupDao.countChildren("ev")).thenReturn(0);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(leaf, other));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup("ev"));
        assertTrue(ex.getMessage().contains("文化"), "提示应带出引用方组名，实际:" + ex.getMessage());
        verify(perfGroupDao, never()).deleteById(anyString());
    }

    @Test
    void deleteRejectsWhenDeclaredParamReferencedByOtherFormula() {
        //F5 审查修复 M2：被删评价组声明的参数仍被他组公式引用（{param.key}）时拒删——
        //否则他组此后任何保存（重校全项目 paramjson）必报"未声明的参数"被卡死
        PerfGroup leaf = group("ev", "p1", "rootid", "quality", "素质", "2");
        leaf.setParamjson("[{\"key\":\"pro_931\",\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]");
        PerfGroup other = group("ev2", "p1", "rootid", "culture", "文化", "2");
        other.setFormula("{param.pro_931} * 0.5");
        when(perfGroupDao.findById("ev")).thenReturn(leaf);
        when(perfGroupDao.countChildren("ev")).thenReturn(0);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(leaf, other));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteGroup("ev"));
        assertTrue(ex.getMessage().contains("参数") && ex.getMessage().contains("文化"),
                "提示应带出参数与引用方组名，实际:" + ex.getMessage());
        verify(perfGroupDao, never()).deleteById(anyString());
    }

    @Test
    void editParamShrinkRejectedWhenStillReferencedElsewhere() {
        //P4-F0：参数声明收缩时，被移除 key 仍被他组单元的 FORMULAITEM 引用则拦（扫描下沉到单元）
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        exist.setParamjson("[{\"key\":\"pro_931\",\"prokey\":\"pro_931\",\"refprojectid\":\"p2\"}]");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroup other = group("g2", "p1", "rootid", "culture", "文化", "2");
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(exist, other));
        PerfEunit otherUnit = new PerfEunit();
        otherUnit.setId("u2");
        otherUnit.setGroupid("g2");
        otherUnit.setName("他组领导评");
        otherUnit.setFormulaItem("{param.pro_931} * {ind.i001}");
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of(otherUnit));
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setParamjson("[]");//清空声明
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("g1", dto));
        assertTrue(ex.getMessage().contains("pro_931") && ex.getMessage().contains("他组领导评"),
                "提示应带出被移除参数与引用方单元名，实际:" + ex.getMessage());
        //无引用时可正常收缩
        otherUnit.setFormulaItem(null);
        service.editGroup("g1", dto);
        verify(perfGroupDao).clearParamjson("g1");
    }

    @Test
    void editRefgroupsValidation() {
        //F4：REFGROUPS 进白名单，同项目存在+不引自身（F2c-2：WINDJSON 已下沉单元，组 DTO 无此字段）
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        when(perfGroupDao.findByProjectAndGrpKey("p1", "quality"))
                .thenReturn(group("g2", "p1", "rootid", "quality", "素质", "2"));
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setRefgroups("[\"quality\"]");
        service.editGroup("g1", dto);
        assertEquals("[\"quality\"]", exist.getRefgroups());

        dto.setRefgroups("[\"performance\"]");//自身
        assertThrows(RuntimeException.class, () -> service.editGroup("g1", dto));
        dto.setRefgroups("[\"ghost\"]");//不存在（setUp 默认 stub 返回 null）
        assertThrows(RuntimeException.class, () -> service.editGroup("g1", dto));

        //非评价组强制清空
        PerfGroup agg = group("g0", "p1", "rootid", "biz", "业务", "1");
        when(perfGroupDao.findById("g0")).thenReturn(agg);
        dto.setRefgroups("[\"quality\"]");
        service.editGroup("g0", dto);
        assertNull(agg.getRefgroups());
    }

    @Test
    void editGroupRunsWindowDependencyValidation() {
        //F2c-1：组保存（REFGROUPS 编辑入口）落库后跑窗口依赖全图校验，违规透传触发回滚
        PerfGroup exist = group("g1", "p1", "rootid", "performance", "业绩", "2");
        when(perfGroupDao.findById("g1")).thenReturn(exist);
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("业绩");
        dto.setRefgroups("[\"quality\"]");
        when(perfGroupDao.findByProjectAndGrpKey("p1", "quality"))
                .thenReturn(group("g2", "p1", "rootid", "quality", "素质", "2"));
        service.editGroup("g1", dto);
        verify(windowDependencyValidator).validateOrThrow(any(), any());

        //D-25：形状类 ERROR 透传（时序/环 WARNING 不拦，validateOrThrow 内部已分流，mock 模拟 ERROR）
        doThrow(new RuntimeException("评价窗口不是合法 JSON 对象"))
                .when(windowDependencyValidator).validateOrThrow(any(), any());
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("g1", dto));
        assertTrue(ex.getMessage().contains("不是合法 JSON"));
    }

    @Test
    void moveRejectsRootAndNoneTarget() {
        when(perfGroupDao.findById("rootid")).thenReturn(root);
        assertThrows(RuntimeException.class, () -> service.moveGroup(List.of("rootid"), "agg"));
        assertThrows(RuntimeException.class, () -> service.moveGroup(List.of("g1"), "NONE"));
        verify(perfGroupDao, never()).update(any());
    }

    @Test
    void moveRejectsEvalTargetAndCrossProject() {
        PerfGroup src = group("ev", "p1", "rootid", "quality", "素质", "2");
        PerfGroup evalTarget = group("ev2", "p1", "rootid", "culture", "文化", "2");
        PerfGroup otherTarget = group("agg2", "p2", "root2", "biz2", "业务", "1");
        when(perfGroupDao.findById("ev")).thenReturn(src);
        when(perfGroupDao.findById("ev2")).thenReturn(evalTarget);
        when(perfGroupDao.findById("agg2")).thenReturn(otherTarget);
        assertThrows(RuntimeException.class, () -> service.moveGroup(List.of("ev"), "ev2"));
        assertThrows(RuntimeException.class, () -> service.moveGroup(List.of("ev"), "agg2"));
        verify(perfGroupDao, never()).update(any());
    }

    @Test
    void moveRejectsMovingIntoOwnDescendant() {
        PerfGroup agg = group("agg", "p1", "rootid", "biz", "业务", "1");
        agg.setTreecode("rootidagg");
        PerfGroup grand = group("sub", "p1", "agg", "sub", "子组", "1");
        grand.setTreecode("rootidagg" + "sub");
        when(perfGroupDao.findById("agg")).thenReturn(agg);
        when(perfGroupDao.findById("sub")).thenReturn(grand);
        assertThrows(RuntimeException.class,
                () -> service.moveGroup(List.of("agg"), "sub"));
        verify(perfGroupDao, never()).update(any());
    }

    @Test
    void moveToAnotherAggregateRebuildsTreecode() {
        PerfGroup src = group("ev", "p1", "rootid", "quality", "素质", "2");
        PerfGroup target = group("agg", "p1", "rootid", "biz", "业务", "1");
        when(perfGroupDao.findById("ev")).thenReturn(src);
        when(perfGroupDao.findById("agg")).thenReturn(target);
        List<PerfGroup> sub = new ArrayList<>(List.of(src));
        when(perfGroupDao.findSubNodes("ev")).thenReturn(sub);
        service.moveGroup(List.of("ev"), "agg");
        assertEquals("agg", src.getParentid());
        //落目标层末位（findByParentid 空→1）
        assertEquals(1, src.getSortcode());
        //自身 TREECODE 重建：agg.treecode + ev.id
        assertEquals("agg" + "ev", src.getTreecode());
        //两次 update：改父/位次一次、自身 TREECODE 重建一次（同 itype 移动模式）
        verify(perfGroupDao, org.mockito.Mockito.times(2)).update(src);
    }

    @Test
    void designRejectsMissingProject() {
        when(perfProjectDao.findById("nope")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.getDesign("nope"));
    }

    @Test
    void designReturnsProjectGroupsAndEmptyArrays() {
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root));
        when(perfEunitDao.findAllByProject("p1")).thenReturn(List.of());
        var design = service.getDesign("p1");
        assertEquals(project, design.get("project"));
        assertEquals(List.of(root), design.get("groups"));
        assertEquals(List.of(), design.get("units"));
        assertEquals(List.of(), design.get("gitems"));
    }

    /*--------------------------------- F7 共评组（GROUPTYPE=4）定义层 ---------------------------------*/

    @Test
    void addSharedGroupUnderRootSucceeds() {
        PerfGroup saved = service.addGroup(addDto("rootid", "shared_perf", "共评", "4"));
        assertEquals("4", saved.getGrouptype());
        assertEquals("rootid", saved.getParentid());
        assertEquals("weighted_sum", saved.getChildaggr());
        assertNull(saved.getWeight());
    }

    /** 共评组 ITEM 公式夹具：g4 下一个挂接指标 sales（数字值 score） */
    private void stubSharedItemBed() {
        PerfGroup shared = group("g4", "p1", "rootid", "shared_perf", "共评", "4");
        when(perfGroupDao.findById("g4")).thenReturn(shared);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, shared));
        PerfGitem gi = new PerfGitem();
        gi.setId("gi1");
        gi.setGroupid("g4");
        gi.setIndid("ind1");
        when(perfGitemDao.findByGroup("g4")).thenReturn(List.of(gi));
        PerfIndicator ind = new PerfIndicator();
        ind.setIndkey("sales");
        when(perfIndicatorDao.findByIds(any())).thenReturn(List.of(ind));
        PerfIvalue iv = new PerfIvalue();
        iv.setIndid("ind1");
        iv.setValuekey("score");
        iv.setValuetype("3");
        when(perfIvalueDao.findByIndid("ind1")).thenReturn(List.of(iv));
    }

    @Test
    void editSharedGroupFormulaUsesItemScope() {
        stubSharedItemBed();
        //共评组组公式直接引用指标项 {ind.*}：ITEM 域合法
        PerfGroupEditDto ok = new PerfGroupEditDto();
        ok.setName("共评");
        ok.setChildaggr("formula");
        ok.setFormula("{ind.sales}");
        service.editGroup("g4", ok);
        assertEquals("{ind.sales}", perfGroupDao.findById("g4").getFormula());

        //ITEM 域不支持组级坐标 {grp.*}（那是环评组 CHILD 域变量）
        PerfGroupEditDto bad = new PerfGroupEditDto();
        bad.setName("共评");
        bad.setChildaggr("formula");
        bad.setFormula("{grp.other.total}");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.editGroup("g4", bad));
        assertTrue(ex.getMessage().contains("组级坐标"), "实际=" + ex.getMessage());
    }

    @Test
    void editSharedGroupIgnoresRefgroups() {
        stubSharedItemBed();
        //只读他组引用仅环评组可配；共评组即使绕传也强制清空
        PerfGroupEditDto dto = new PerfGroupEditDto();
        dto.setName("共评");
        dto.setRefgroups("[\"somekey\"]");
        service.editGroup("g4", dto);
        assertNull(perfGroupDao.findById("g4").getRefgroups());
    }

    /*---------------- 设计期组公式试编译 checkGroupExpr（2026-11-27 编辑器推广） ----------------*/

    /**CHILD 床：根组（id=rootid）下挂一个聚合型直接子组 g002（有挂接才不会被判纯收集）*/
    private void stubChildBed() {
        PerfGroup child = group("g2", "p1", "rootid", "g002", "业绩组", "1");
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, child));
        PerfGitem gi = new PerfGitem();
        gi.setId("gi9");
        gi.setGroupid("g2");
        gi.setIndid("ind9");
        when(perfGitemDao.findAllByProject("p1")).thenReturn(List.of(gi));
        PerfIvalue iv = new PerfIvalue();
        iv.setIndid("ind9");
        iv.setValuekey("v9");
        iv.setValuetype("3");
        when(perfIvalueDao.findByIndids(any())).thenReturn(List.of(iv));
    }

    @Test
    void checkGroupExprChildAcceptsDirectChildCoordinate() {
        stubChildBed();
        assertNull(service.checkGroupExpr("rootid", "{grp.g002.total}", "CHILD"));
        assertNull(service.checkGroupExpr("rootid", "sum({grp.g002.total}, {grp.g002.weight})", "CHILD"));
    }

    @Test
    void checkGroupExprChildRejectsUnknownAndSelfAndSyntaxGarbage() {
        stubChildBed();
        //跨层/不存在的下级 key
        assertTrue(service.checkGroupExpr("rootid", "{grp.ghost.total}", "CHILD").contains("直接下级"));
        //自环（引用本组 grpkey）
        assertTrue(service.checkGroupExpr("rootid", "{grp.root_aaaaaaaa.total}", "CHILD").contains("本组"));
        //残缺表达式：静态形态闸过后由 Aviator 真编译兜底
        String compileErr = service.checkGroupExpr("rootid", "{grp.g002.total} +", "CHILD");
        assertTrue(compileErr != null && !compileErr.isBlank(), "残缺表达式必须被真编译拦截");
        //空公式走必填消息
        assertTrue(service.checkGroupExpr("rootid", "  ", "CHILD").contains("必填"));
    }

    @Test
    void checkGroupExprChildRejectsNonScorableChild() {
        //直接子组是无计分挂接的评价组（type=2）：子树含评价组且全树无计分挂接=纯收集，引用即拦
        PerfGroup evalChild = group("g2", "p1", "rootid", "g002", "空评价组", "2");
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, evalChild));
        String err = service.checkGroupExpr("rootid", "{grp.g002.total}", "CHILD");
        assertTrue(err.contains("纯收集"), "实际=" + err);
    }

    @Test
    void checkGroupExprItemUsesGroupGitemContext() {
        stubSharedItemBed();
        //共评组/单元票内公式：本组挂接指标 {ind.sales} 合法
        assertNull(service.checkGroupExpr("g4", "{ind.sales} * 0.8", "ITEM"));
        //未挂接指标
        assertTrue(service.checkGroupExpr("g4", "{ind.nope}", "ITEM").contains("未挂接"));
        //ITEM 域出现组级坐标
        assertTrue(service.checkGroupExpr("g4", "{grp.other.total}", "ITEM").contains("组级坐标"));
        //值槽坐标：sales 下无 v404 值槽
        assertTrue(service.checkGroupExpr("g4", "{val.sales.v404}", "ITEM").contains("值槽"));
        //本床存在 score 值槽（数字型），合法
        assertNull(service.checkGroupExpr("g4", "{val.sales.score}", "ITEM"));
    }

    @Test
    void checkGroupExprMissingGroupReturnsMessageNotThrow() {
        //findById 未命中默认 null：回错误消息（保持端点恒 200），不抛异常
        String err = service.checkGroupExpr("gone", "{grp.x.total}", "CHILD");
        assertTrue(err.contains("不存在") || err.contains("刷新"), "实际=" + err);
    }

    @Test
    void checkGroupExprRejectsBadShape() {
        //作用域非法 / groupId 缺失属请求形状问题，直接抛由全局异常处理
        assertThrows(RuntimeException.class, () -> service.checkGroupExpr("rootid", "{ind.sales}", "ENTER"));
        assertThrows(RuntimeException.class, () -> service.checkGroupExpr(" ", "{ind.sales}", "ITEM"));
    }

    @Test
    void checkGroupExprRejectsScopeGroupTypeMismatch() {
        //L5 入口防御：scope 与组型槽位不匹配直接抛，不给异尺子"通过"结论
        stubChildBed();
        //聚合/根组（type=1）只有 CHILD 槽位，ITEM 拒收
        assertThrows(RuntimeException.class,
                () -> service.checkGroupExpr("rootid", "{ind.sales}", "ITEM"));
        //共评组（type=4）只有 ITEM 槽位，CHILD 拒收
        stubSharedItemBed();
        assertThrows(RuntimeException.class,
                () -> service.checkGroupExpr("g4", "{grp.x.total}", "CHILD"));
        //正向：环评组（type=2）两槽位皆可（CHILD=单元汇总；ITEM=单元窗票内公式锚定本组）
        PerfGroup env = group("g5", "p1", "rootid", "env_perf", "环评", "2");
        when(perfGroupDao.findById("g5")).thenReturn(env);
        when(perfGroupDao.findAllByProject("p1")).thenReturn(List.of(root, env));
        when(perfEunitDao.findByGroup("g5")).thenReturn(List.of(unit("u1", "g5", "u005")));
        assertNull(service.checkGroupExpr("g5", "{grp.u005.total}", "CHILD"));
    }
}
