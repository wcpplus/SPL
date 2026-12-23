package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.dto.confirm.ConfirmSchemeView;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.resolve.PerfRaterResolver;
import org.farm2.perf.service.resolve.RaterResolveResult;
import org.farm2.perf.service.resolve.ResolveContext;
import org.farm2.perf.service.resolve.ResolveContextFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * ConfirmSchemeAssembler 单测（F1b M3，Mockito 无 DB）：
 * 锁 D-74 目标反推树、七型评价人解析出口、匿名脱敏、无目标空态与头部模式。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConfirmSchemeAssemblerTest {

    @Mock ConfSnapshotParser snapshotParser;
    @Mock CycleSchemeAssembler cycleSchemeAssembler;
    @Mock SchemeSnapshotLoader schemeSnapshotLoader;
    @Mock ResolveContextFactory resolveContextFactory;
    @Mock PerfRaterResolver raterResolver;
    @Mock PerfIndicatorDao indicatorDao;
    @Mock PerfIvalueDao ivalueDao;
    @Mock PerfTargetDao targetDao;
    @Mock PerfTtagDao ttagDao;
    @Mock PerfScopeResolver scopeResolver;
    @Mock PerfCycleDao cycleDao;
    @Mock ResolveContext resolveCtx;

    private ConfirmSchemeAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new ConfirmSchemeAssembler(snapshotParser, cycleSchemeAssembler, schemeSnapshotLoader,
                resolveContextFactory, raterResolver, indicatorDao, ivalueDao,
                targetDao, ttagDao, scopeResolver, cycleDao);
    }

    private PerfSheet sheet(String mgrKey) {
        PerfSheet s = new PerfSheet();
        s.setId("s1");
        s.setState("1");
        s.setCycleid("c1");
        s.setObjkey("emp1");
        s.setObjname("员工甲");
        s.setMgrkey(mgrKey);
        s.setSstate("1");
        s.setSelfconfirm("0");
        s.setMgrconfirm("0");
        return s;
    }

    private PerfCycle cycle(String deadline, String cstate) {
        PerfCycle c = new PerfCycle();
        c.setId("c1");
        c.setState("1");
        c.setName("2026 考核");
        c.setBegindate("20260101");
        c.setEnddate("20261231");
        c.setCstate(cstate);
        c.setConfirmdeadline(deadline);
        return c;
    }

    private ConfSnapshot snapshot(boolean mgrMode) {
        ConfSnapshot snap = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setName("绩效项目甲");
        p.setNeedConfirm(true);
        p.setNeedMgrConfirm(mgrMode);
        snap.setProject(p);
        snap.setGroups(List.of());
        snap.setUnits(List.of());
        snap.setGitems(List.of());
        return snap;
    }

    private Scheme schemeWithOneEvalGroup(Scheme.Unit unit, Scheme.Gitem gitem) {
        Scheme scheme = new Scheme();
        Scheme.Group group = new Scheme.Group();
        group.setId("g1");
        group.setGrouptype("2");
        group.setName("评价组");
        group.setParentId("g0");
        group.setSortcode(1);
        Scheme.Group root = new Scheme.Group();
        root.setId("g0");
        root.setGrouptype("1");
        root.setParentId("NONE");
        root.setName("综合");
        root.setSortcode(1);
        scheme.setGroups(List.of(root, group));
        unit.setGroupId("g1");
        scheme.setUnits(List.of(unit));
        gitem.setGroupId("g1");
        scheme.setGitems(List.of(gitem));
        scheme.ensureIndexes();
        return scheme;
    }

    /** 递归找分区树里第一个评价组（grouptype=2） */
    private ConfirmSchemeView.GroupNode firstEvalGroup(List<ConfirmSchemeView.GroupNode> nodes) {
        for (ConfirmSchemeView.GroupNode n : nodes) {
            if ("2".equals(n.getGrouptype())) {
                return n;
            }
            if (n.getChildren() != null) {
                ConfirmSchemeView.GroupNode hit = firstEvalGroup(n.getChildren());
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    @Test
    void assemble_headerReflectsDualModeAndDeadline() {
        PerfCycle c = cycle("20990101", "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(new Scheme());
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(scopeResolver.nameMap(any())).thenReturn(Map.of());

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        assertTrue(view.getHeader().isMgrMode(), "双签模式");
        assertEquals("绩效项目甲", view.getHeader().getProjectName(), "确认信息透出冻结项目名称");
        assertEquals("20990101", view.getHeader().getConfirmDeadline());
        assertFalse(view.getHeader().isOverdue(), "未来截止日不算超期");
        assertEquals("20990101", view.getHeader().getConfirmDeadline());
    }

    @Test
    void assemble_overdueFlagSetWhenDeadlinePast() {
        PerfCycle c = cycle("20200101", "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(false));
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(new Scheme());
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);

        ConfirmSchemeView view = assembler.assemble(sheet("NONE"));

        assertTrue(view.getHeader().isOverdue());
        assertFalse(view.getHeader().isMgrMode(), "仅本人模式");
        assertNull(view.getHeader().getMgrName(), "NONE 上级不解析姓名");
    }

    @Test
    void assemble_noTargetHintWhenIndicatorsUnbound() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        ConfSnapshot snap = snapshot(true);
        when(snapshotParser.parse(c)).thenReturn(snap);
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setEvaltype("1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndid("ind1");
        Scheme scheme = schemeWithOneEvalGroup(unit, gitem);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("NONE");
        when(indicatorDao.findByIds(List.of("ind1"))).thenReturn(List.of(ind));
        when(raterResolver.resolve(eq(unit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("emp1")));
        when(scopeResolver.nameMap(any())).thenReturn(Map.of("emp1", "员工甲"));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        assertEquals("本方案指标未关联战略目标", view.getTargetHint());
        assertTrue(view.getTargets().isEmpty());
    }

    @Test
    void assemble_targetTreeIncludesAncestorsAndTags() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndid("ind1");
        gitem.setGroupId("g1");
        Scheme schemeWithGitem = new Scheme();
        schemeWithGitem.setGroups(List.of());
        schemeWithGitem.setUnits(List.of());
        schemeWithGitem.setGitems(List.of(gitem));
        schemeWithGitem.ensureIndexes();
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(schemeWithGitem);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("t_child");
        when(indicatorDao.findByIds(any())).thenReturn(List.of(ind));
        PerfTarget root = new PerfTarget();
        root.setId("t_root");
        root.setName("企业目标");
        root.setTgtlevel("1");
        root.setParentid("NONE");
        root.setSortcode(1);
        PerfTarget child = new PerfTarget();
        child.setId("t_child");
        child.setName("个人目标");
        child.setTgtlevel("4");
        child.setParentid("t_root");
        child.setTags("tag_a");
        child.setSortcode(2);
        when(targetDao.findAllForMap()).thenReturn(List.of(root, child));
        when(ttagDao.findAll()).thenReturn(List.of(tag("tag_a", "重点")));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        assertNull(view.getTargetHint());
        assertEquals(1, view.getTargets().size(), "森林只保留一个根");
        ConfirmSchemeView.TargetNode rootNode = view.getTargets().get(0);
        assertEquals("企业目标", rootNode.getName());
        assertEquals(1, rootNode.getChildren().size());
        ConfirmSchemeView.TargetNode childNode = rootNode.getChildren().get(0);
        assertEquals("个人目标", childNode.getName());
        assertEquals(List.of("重点"), childNode.getTags());
    }

    @Test
    void assemble_anonymousRaterHidesIdentity() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setEvaltype("5");
        unit.setAnonymous("1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        Scheme scheme = schemeWithOneEvalGroup(unit, gitem);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(raterResolver.resolve(eq(unit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("secret_boss")));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        ConfirmSchemeView.RaterView rv = firstEvalGroup(view.getSections()).getUnits().get(0).getRater();
        assertEquals("BUILD", rv.getStatus());
        assertEquals("匿名评价人", rv.getDisplayText());
        assertTrue(rv.getNames().isEmpty(), "匿名单元不吐评价人身份");
    }

    @Test
    void assemble_namedRaterResolvedToDisplayNameAndSkipText() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        //实名单元 u1=本人，跳过单元 u2
        Scheme.Unit self = new Scheme.Unit();
        self.setId("u1");
        self.setEvaltype("1");
        self.setAnonymous("0");
        Scheme.Unit skipUnit = new Scheme.Unit();
        skipUnit.setId("u2");
        skipUnit.setEvaltype("6");
        skipUnit.setAnonymous("0");
        skipUnit.setFailsafe("1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setGroupId("g1");
        Scheme scheme = schemeWithOneEvalGroup(self, gitem);
        scheme.setUnits(new java.util.ArrayList<>(scheme.getUnits()));
        scheme.getUnits().add(skipUnit);
        skipUnit.setGroupId("g1");
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(raterResolver.resolve(eq(self), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("emp1")));
        when(raterResolver.resolve(eq(skipUnit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.failed(RaterResolveResult.Action.SKIP, "4", "候选不足"));
        when(scopeResolver.nameMap(any())).thenReturn(Map.of("emp1", "员工甲"));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        List<ConfirmSchemeView.UnitBlock> units = firstEvalGroup(view.getSections()).getUnits();
        ConfirmSchemeView.RaterView selfRv = units.stream().filter(u -> "u1".equals(u.getUnitId())).findFirst().orElseThrow().getRater();
        assertEquals(List.of("员工甲"), selfRv.getNames());
        ConfirmSchemeView.RaterView skipRv = units.stream().filter(u -> "u2".equals(u.getUnitId())).findFirst().orElseThrow().getRater();
        assertEquals("SKIP", skipRv.getStatus());
        assertTrue(skipRv.getDisplayText().contains("跳过"));
        assertTrue(skipRv.getDisplayText().contains("候选不足"));
    }

    @Test
    void assemble_onlyEvalGroupsEmitted() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(new Scheme());
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        //空 Scheme 无评价组，sections 为空且不报错；notices 恒带在职提示
        assertTrue(view.getSections().isEmpty());
        assertTrue(view.getNotices().stream().anyMatch(n -> n.contains("在职")));
    }

    @Test
    void assemble_sectionsKeepAggregationTreeAndHoistGitems() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setEvaltype("1");
        unit.setUnitaggr("trimmean");
        unit.setItemagg("weighted_sum");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndkey("i_work");
        gitem.setIndname("指标甲");
        gitem.setGroupId("g1");
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("评分");
        gitem.setValues(List.of(score));
        Scheme.Indicator snapshotIndicator = new Scheme.Indicator();
        snapshotIndicator.setScoreformula("{grp.unit.item.i_work.score} + 1");
        gitem.setIndicator(snapshotIndicator);
        Scheme scheme = schemeWithOneEvalGroup(unit, gitem);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(raterResolver.resolve(eq(unit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("emp1")));
        when(scopeResolver.nameMap(any())).thenReturn(Map.of("emp1", "员工甲"));
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("NONE");
        ind.setScoreformula("{base} + 1");
        when(indicatorDao.findByIds(any())).thenReturn(List.of(ind));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        //根=聚合组，评价组作为其子节点（树形层级保留）
        assertEquals(1, view.getSections().size());
        ConfirmSchemeView.GroupNode root = view.getSections().get(0);
        assertEquals("1", root.getGrouptype());
        assertEquals("综合", root.getGroupName());
        assertEquals(1, root.getChildren().size());
        ConfirmSchemeView.GroupNode eval = root.getChildren().get(0);
        assertEquals("2", eval.getGrouptype());
        assertEquals("评价组", eval.getGroupName());
        //指标随评价单元出库，值定义可在单元维度独立过滤
        assertEquals(1, eval.getUnits().size());
        assertEquals(1, eval.getUnits().get(0).getGitems().size());
        assertEquals("指标甲", eval.getUnits().get(0).getGitems().get(0).getIndname());
        ConfirmSchemeView.RuleBlock rule = eval.getUnits().get(0).getGitems().get(0).getRule();
        assertEquals("指标库", rule.getScoreFormulaSource());
        assertEquals("【指标甲 · 评分】 + 1", rule.getScoreFormula(),
                "无挂接覆盖时使用冻结指标库公式，并把坐标替换为中文标题");
        //单元两类汇总机制中文出库（评价人→单元、指标→评价人票）
        assertEquals("截尾平均", eval.getUnits().get(0).getUnitAggrText());
        assertEquals("加权求和", eval.getUnits().get(0).getItemAggrText());
    }

    @Test
    void assemble_valueAttrLabelsUseGoalNaming() {
        //三级目标值属性坐标中文化：底线值/目标值/挑战值（baseval 历史曾误写"基准值"，钉住统一口径）
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setEvaltype("1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndkey("i_work");
        gitem.setIndname("指标甲");
        gitem.setGroupId("g1");
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("评分");
        gitem.setValues(List.of(score));
        Scheme.Indicator snapshotIndicator = new Scheme.Indicator();
        snapshotIndicator.setScoreformula("{grp.unit.item.i_work.score.baseval} "
                + "+ {grp.unit.item.i_work.score.targetval} "
                + "+ {grp.unit.item.i_work.score.stretchval}");
        gitem.setIndicator(snapshotIndicator);
        Scheme scheme = schemeWithOneEvalGroup(unit, gitem);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(raterResolver.resolve(eq(unit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("emp1")));
        when(scopeResolver.nameMap(any())).thenReturn(Map.of("emp1", "员工甲"));
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("NONE");
        when(indicatorDao.findByIds(any())).thenReturn(List.of(ind));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        String shown = view.getSections().get(0).getChildren().get(0).getUnits().get(0)
                .getGitems().get(0).getRule().getScoreFormula();
        assertEquals("【指标甲 · 评分 · 底线值】 + 【指标甲 · 评分 · 目标值】 + 【指标甲 · 评分 · 挑战值】",
                shown);
        assertFalse(shown.contains("基准值"), "baseval 统一叫底线值");
    }

    @Test
    void assemble_unitFillModesFilterValuesIndependently() {
        //同一挂接指标：自评只填 v_self、领导只填 v_mgr；知情卡按当前单元分别收窄
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit self = new Scheme.Unit();
        self.setId("u_self");
        self.setName("自评");
        self.setEvaltype("1");
        Scheme.Unit manager = new Scheme.Unit();
        manager.setId("u_mgr");
        manager.setName("领导点评");
        manager.setEvaltype("2");
        manager.setGroupId("g1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndid("ind1");
        gitem.setIndkey("i_work");
        gitem.setIndname("工作完成评价");
        gitem.setScoreFormulaOverride("{grp.unit.item.i_work.v_mgr} * 2");
        Scheme.Indicator snapshotIndicator = new Scheme.Indicator();
        snapshotIndicator.setScoreformula("{grp.unit.item.i_work.v_self}");
        gitem.setIndicator(snapshotIndicator);
        Scheme.ValueDef selfValue = new Scheme.ValueDef();
        selfValue.setValuekey("v_self");
        selfValue.setName("自评内容");
        selfValue.setValuetype("1");
        Scheme.ValueDef managerValue = new Scheme.ValueDef();
        managerValue.setValuekey("v_mgr");
        managerValue.setName("领导评分");
        managerValue.setValuetype("3");
        gitem.setValues(List.of(selfValue, managerValue));
        Scheme scheme = schemeWithOneEvalGroup(self, gitem);
        scheme.setUnits(new java.util.ArrayList<>(scheme.getUnits()));
        scheme.getUnits().add(manager);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(schemeSnapshotLoader.buildUniverse(scheme)).thenReturn(Map.of(
                "u_self", Map.of("gi1", Set.of("v_self")),
                "u_mgr", Map.of("gi1", Set.of("v_mgr"))));
        when(raterResolver.resolve(any(), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of()));
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("NONE");
        ind.setScoreformula("{base}");
        when(indicatorDao.findByIds(any())).thenReturn(List.of(ind));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        List<ConfirmSchemeView.UnitBlock> units = view.getSections().get(0).getChildren().get(0).getUnits();
        ConfirmSchemeView.UnitBlock selfBlock = units.stream()
                .filter(u -> "u_self".equals(u.getUnitId())).findFirst().orElseThrow();
        ConfirmSchemeView.UnitBlock managerBlock = units.stream()
                .filter(u -> "u_mgr".equals(u.getUnitId())).findFirst().orElseThrow();
        assertEquals(List.of("v_self"), selfBlock.getGitems().get(0).getValues().stream()
                .map(ConfirmSchemeView.ValueBlock::getValuekey).toList());
        assertEquals(List.of("v_mgr"), managerBlock.getGitems().get(0).getValues().stream()
                .map(ConfirmSchemeView.ValueBlock::getValuekey).toList());
        assertEquals("挂接覆盖", managerBlock.getGitems().get(0).getRule().getScoreFormulaSource());
        assertEquals("【工作完成评价 · 领导评分】 * 2",
                managerBlock.getGitems().get(0).getRule().getScoreFormula(),
                "公式取挂接属性覆盖值并中文化，不取指标库通用公式");
    }

    @Test
    void assemble_sharedGroupHoistGitemsAndMarkValueEditors() {
        //共评直接挂指标；自评与领导分别填写不同值，授权标签必须精确到指标和值两层
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit self = new Scheme.Unit();
        self.setId("u_self");
        self.setName("自评");
        self.setEvaltype("1");
        Scheme.Unit manager = new Scheme.Unit();
        manager.setId("u_mgr");
        manager.setName("领导点评");
        manager.setEvaltype("2");
        manager.setGroupId("g1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi_shared");
        gitem.setIndkey("i_shared");
        gitem.setIndname("协作指标");
        gitem.setDynamicadd("1");
        gitem.setAggrfunc("{\"fn\":\"expr\",\"aggr\":\"sum\","
                + "\"tpl\":\"{row.v_mgr} * {row.v_self}\"}");
        Scheme.ValueDef selfValue = new Scheme.ValueDef();
        selfValue.setValuekey("v_self");
        selfValue.setName("工作内容");
        Scheme.ValueDef managerValue = new Scheme.ValueDef();
        managerValue.setValuekey("v_mgr");
        managerValue.setName("领导评分");
        gitem.setValues(List.of(selfValue, managerValue));
        Scheme scheme = schemeWithOneEvalGroup(self, gitem);
        scheme.setUnits(new java.util.ArrayList<>(scheme.getUnits()));
        scheme.getUnits().add(manager);
        Scheme.Group shared = scheme.getGroups().get(1);
        shared.setGrouptype("4");
        shared.setName("协同工作");
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(schemeSnapshotLoader.buildUniverse(scheme)).thenReturn(Map.of(
                "u_self", Map.of("gi_shared", Set.of("v_self")),
                "u_mgr", Map.of("gi_shared", Set.of("v_mgr"))));
        when(raterResolver.resolve(any(), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of()));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        ConfirmSchemeView.GroupNode node = view.getSections().get(0).getChildren().get(0);
        assertEquals("4", node.getGrouptype());
        assertEquals("协同工作", node.getGroupName());
        assertNull(node.getUnits(), "共评不再向知情卡暴露评价人中间层");
        assertEquals(1, node.getGitems().size());
        ConfirmSchemeView.GitemBlock item = node.getGitems().get(0);
        assertEquals("协作指标", item.getIndname());
        assertEquals(List.of("自评", "领导点评"), item.getEditors());
        assertEquals(List.of("自评"), item.getValues().get(0).getEditors());
        assertEquals(List.of("领导点评"), item.getValues().get(1).getEditors());
        assertEquals("逐行计算 【当前行 · 领导评分】 * 【当前行 · 工作内容】，再对各行结果累加",
                item.getRule().getDynamicAggrText());
        assertEquals("动态行聚合结果直接作为指标得分", item.getRule().getDefaultScoreText());
    }

    @Test
    void assemble_blankRichTextTipNormalizedToNull() {
        PerfCycle c = cycle(null, "2");
        when(cycleDao.findById("c1")).thenReturn(c);
        when(snapshotParser.parse(c)).thenReturn(snapshot(true));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("u1");
        unit.setEvaltype("1");
        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setIndid("ind1");
        Scheme scheme = schemeWithOneEvalGroup(unit, gitem);
        when(cycleSchemeAssembler.assemble(any(ConfSnapshot.class), any())).thenReturn(scheme);
        when(resolveContextFactory.create(eq("c1"), any())).thenReturn(resolveCtx);
        when(raterResolver.resolve(eq(unit), any(), eq(resolveCtx)))
                .thenReturn(RaterResolveResult.build(List.of("emp1")));
        when(scopeResolver.nameMap(any())).thenReturn(Map.of("emp1", "员工甲"));
        //指标富文本只有空标签/空白，应归一为 null，前端不展示"指标说明"
        PerfIndicator ind = new PerfIndicator();
        ind.setId("ind1");
        ind.setTargetid("NONE");
        ind.setContent("<p><br></p><p>&nbsp;</p>");
        when(indicatorDao.findByIds(any())).thenReturn(List.of(ind));

        ConfirmSchemeView view = assembler.assemble(sheet("mgr1"));

        ConfirmSchemeView.GroupNode eval = firstEvalGroup(view.getSections());
        assertNull(eval.getUnits().get(0).getGitems().get(0).getTipHtml());
    }

    private PerfTtag tag(String key, String name) {
        PerfTtag t = new PerfTtag();
        t.setTagkey(key);
        t.setName(name);
        return t;
    }
}
