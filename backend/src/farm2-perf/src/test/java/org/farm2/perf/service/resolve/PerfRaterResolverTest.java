package org.farm2.perf.service.resolve;

import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.UpChainView;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.PerfScopeResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2a-2a 评价人解析器黄金例：七型解析 + FAILSAFE 三档 + 启用双闸 + 去重/缓存。
 * 对齐 P4 详设 §十五测试矩阵（3 型链上第 2 级/环/断裂/4/5 停用/6 两档/7 无任务）。
 */
@ExtendWith(MockitoExtension.class)
class PerfRaterResolverTest {

    @Mock
    private HrEmpManagerServiceInter hrEmpManagerService;
    @Mock
    private HrEmpPositionServiceInter hrEmpPositionService;
    @Mock
    private HrPositionServiceInter hrPositionService;
    @Mock
    private PerfScopeResolver scopeResolver;
    @Mock
    private HrEmpStatusClassifier.Snapshot hrSnapshot;
    @InjectMocks
    private PerfRaterResolver resolver;

    /** 停用账号集合（账号闸）；HR 离职态走 hrStatusMap */
    private final Set<String> disabledLogins = new LinkedHashSet<>();
    private final Map<String, String> hrStatusMap = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        disabledLogins.clear();
        hrStatusMap.clear();
        lenient().when(hrSnapshot.statusCodes()).thenReturn(hrStatusMap);
        //默认全员启用；用例往 disabledLogins 加人即模拟账号停用
        lenient().when(scopeResolver.enabledOnly(any())).thenAnswer(inv -> {
            Collection<String> in = inv.getArgument(0);
            Set<String> out = new LinkedHashSet<>();
            for (String k : in) {
                if (!disabledLogins.contains(k)) {
                    out.add(k);
                }
            }
            return out;
        });
    }

    /*--------------------------------- helpers ---------------------------------*/

    private Scheme.Unit unit(String type, String evalref, String failsafe) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId("u-" + type);
        u.setGroupId("g1");
        u.setEvaltype(type);
        u.setEvalref(evalref);
        u.setFailsafe(failsafe);
        return u;
    }

    private PerfSheet sheet(String objkey) {
        PerfSheet s = new PerfSheet();
        s.setId("sheet-" + objkey);
        s.setObjkey(objkey);
        return s;
    }

    private ResolveContext ctx() {
        return new ResolveContext("c1", hrSnapshot, new LinkedHashMap<>(), new LinkedHashMap<>());
    }

    /** 默认圈定档（PICKMODE=2）：只取 LSTATE=2 */
    private ResolveContext ctxWithRaters(String sheetId, String rgid, List<PerfRaterList> rows) {
        Map<String, List<PerfRaterList>> map = new LinkedHashMap<>();
        map.put(ResolveContext.raterKey(sheetId, rgid), rows);
        ConfSnapshot.RaterGroup cfg = new ConfSnapshot.RaterGroup();
        cfg.setId(rgid);
        cfg.setPickMode("2");
        return new ResolveContext("c1", hrSnapshot, map, Map.of(rgid, cfg));
    }

    /** 自定义发卷模式的 6 型上下文 */
    private ResolveContext ctxWithRaters(String sheetId, String rgid, List<PerfRaterList> rows,
                                        ConfSnapshot.RaterGroup cfg) {
        Map<String, List<PerfRaterList>> map = new LinkedHashMap<>();
        map.put(ResolveContext.raterKey(sheetId, rgid), rows);
        return new ResolveContext("c1", hrSnapshot, map, Map.of(rgid, cfg));
    }

    private ConfSnapshot.RaterGroup raterGroupCfg(String rgid, String pickMode, Integer raterCount) {
        ConfSnapshot.RaterGroup cfg = new ConfSnapshot.RaterGroup();
        cfg.setId(rgid);
        cfg.setPickMode(pickMode);
        cfg.setRaterCount(raterCount);
        return cfg;
    }

    private UpChainView chain(String reason, String... logins) {
        UpChainView v = new UpChainView();
        v.setReason(reason);
        v.setChain(new java.util.ArrayList<>(List.of(logins)));
        return v;
    }

    private HrEmpManager managerLine(String mgr) {
        HrEmpManager m = new HrEmpManager();
        m.setUserkey("anchor");
        m.setManagerkey(mgr);
        return m;
    }

    private HrEmpPosition post(String userkey, String positionId) {
        HrEmpPosition p = new HrEmpPosition();
        p.setUserkey(userkey);
        p.setPositionid(positionId);
        p.setIsmain("1");
        return p;
    }

    private HrPosition position(String id, String dutyId) {
        HrPosition p = new HrPosition();
        p.setId(id);
        p.setDutyid(dutyId);
        return p;
    }

    private PerfRaterList raterRow(String candidate) {
        return raterRowWithState(candidate, "2");
    }

    private PerfRaterList raterRowWithState(String candidate, String lstate) {
        PerfRaterList r = new PerfRaterList();
        r.setCandidatekey(candidate);
        r.setLstate(lstate);
        return r;
    }

    private Map<String, List<HrEmpPosition>> postMapOf(HrEmpPosition... posts) {
        Map<String, List<HrEmpPosition>> map = new LinkedHashMap<>();
        for (HrEmpPosition p : posts) {
            map.computeIfAbsent(p.getUserkey(), k -> new java.util.ArrayList<>()).add(p);
        }
        return map;
    }

    /*--------------------------------- 1/2 型 ---------------------------------*/

    @Test
    void type1_selfActive_buildSelf() {
        RaterResolveResult r = resolver.resolve(unit("1", "NONE", "2"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("A"), r.getRaterKeys());
    }

    @Test
    void type1_selfHrLeave_failsafe3_manual() {
        hrStatusMap.put("A", "3");
        RaterResolveResult r = resolver.resolve(unit("1", "NONE", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.MANUAL, r.getAction());
        assertEquals(RaterResolveResult.FAIL_DISABLED, r.getFailType());
    }

    @Test
    void type2_directManager_buildManager() {
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(managerLine("B"));
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", "2"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("B"), r.getRaterKeys());
    }

    @Test
    void type2_noLine_failNoManager() {
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(null);
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.MANUAL, r.getAction());
        assertEquals(RaterResolveResult.FAIL_NO_MANAGER, r.getFailType());
    }

    @Test
    void type2_noneSentinel_failNoManager() {
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(managerLine("NONE"));
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_NO_MANAGER, r.getFailType());
    }

    @Test
    void type2_managerDisabled_failDisabled() {
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(managerLine("B"));
        disabledLogins.add("B");
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_DISABLED, r.getFailType());
    }

    /*--------------------------------- 3/4 型链上匹配 ---------------------------------*/

    @Test
    void type3_secondLevelPostHit() {
        //A→B→C 到顶；B 任 p1、C 任 p2；配置要 p2 → 命中第二级 C
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "B", "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("B", "p1"), post("C", "p2")));

        Scheme.Unit u = unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"总监岗\"}]}", "3");
        RaterResolveResult r = resolver.resolve(u, sheet("A"), ctx());

        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("C"), r.getRaterKeys());
    }

    @Test
    void type3_ring_failChain() {
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_RING, "B", "C"));
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.MANUAL, r.getAction());
        assertEquals(RaterResolveResult.FAIL_CHAIN, r.getFailType());
        verify(hrEmpPositionService, never()).findCurrentPostsByUserKeys(any());
    }

    @Test
    void type3_broken_failChain() {
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_BROKEN, "B"));
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_CHAIN, r.getFailType());
    }

    @Test
    void type3_noHit_failVacancy() {
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "B", "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("B", "p1"), post("C", "p2")));
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p9\",\"name\":\"空缺岗\"}]}", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_VACANCY, r.getFailType());
    }

    @Test
    void type3_hitButAllDisabled_failDisabled() {
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "B", "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("C", "p2")));
        disabledLogins.add("C");
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_DISABLED, r.getFailType());
    }

    @Test
    void type3_concurrentPostsDedup() {
        //C 兼岗两条任职都挂目标岗位，只产出一个 C
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("C", "p2"), post("C", "p2")));
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "2"), sheet("A"), ctx());
        assertEquals(List.of("C"), r.getRaterKeys());
    }

    @Test
    void type4_dutyHitViaPosition() {
        //链上 C 的岗位 p2 挂职务 d1 → 4 型命中 C
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "B", "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("B", "p1"), post("C", "p2")));
        when(hrPositionService.findPositionsByIds(any()))
                .thenReturn(Map.of("p1", position("p1", "d9"), "p2", position("p2", "d1")));

        Scheme.Unit u = unit("4", "{\"duties\":[{\"id\":\"d1\",\"name\":\"总监职务\"}]}", "3");
        RaterResolveResult r = resolver.resolve(u, sheet("A"), ctx());

        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("C"), r.getRaterKeys());
    }

    /*--------------------------------- 5/6/7 型 ---------------------------------*/

    @Test
    void type5_partialDisabled_buildActiveOnly() {
        disabledLogins.add("u2");
        Scheme.Unit u = unit("5", "{\"users\":[\"u1\",\"u2\"]}", "3");
        RaterResolveResult r = resolver.resolve(u, sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("u1"), r.getRaterKeys());
    }

    @Test
    void type5_allDisabled_failDisabled() {
        disabledLogins.add("u1");
        disabledLogins.add("u2");
        RaterResolveResult r = resolver.resolve(
                unit("5", "{\"users\":[\"u1\",\"u2\"]}", "3"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.FAIL_DISABLED, r.getFailType());
    }

    @Test
    void type6_twoSelected_buildBoth() {
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1", List.of(raterRow("u1"), raterRow("u2")));
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "1"), s, ctx);
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("u1", "u2"), r.getRaterKeys());
    }

    @Test
    void type6_noSelected_failNotEnough() {
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1", List.of());
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "3"), s, ctx);
        assertEquals(RaterResolveResult.FAIL_NOT_ENOUGH, r.getFailType());
    }

    @Test
    void type6_allMemberMode_lstate1AlsoBuilds() {
        //PICKMODE=1 无抽样全员档：LSTATE=1 候选也发卷，回避 LSTATE=3 已在 SQL 层排除（不入参）
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1",
                List.of(raterRowWithState("u1", "1"), raterRowWithState("u2", "1")),
                raterGroupCfg("rg1", "1", null));
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "1"), s, ctx);
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("u1", "u2"), r.getRaterKeys());
    }

    @Test
    void type6_directDrawMode_lstate1BuildsAsPending() {
        //PICKMODE=1 抽样档（RATERCOUNT=2）：候选≤N 未抽签/撤销回避回退的态 1=待发卷，
        //直发档非回避即发卷（详设 §6.3.1，2026-11-06 引擎对齐），两态 1 行均 BUILD
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1",
                List.of(raterRowWithState("u1", "1"), raterRowWithState("u2", "1")),
                raterGroupCfg("rg1", "1", 2));
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "3"), s, ctx);
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("u1", "u2"), r.getRaterKeys());
    }

    @Test
    void type6_directMode_mixedLstate1And2_buildsAll() {
        //直发档态 1（待发卷）与态 2（中签）并存：两者都发卷；回避态 3 已在 SQL 层排除不入参
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1",
                List.of(raterRowWithState("u1", "1"), raterRowWithState("u2", "2")),
                raterGroupCfg("rg1", "1", 2));
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "1"), s, ctx);
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("u1", "u2"), r.getRaterKeys());
    }

    @Test
    void type6_hrPickMode_lstate1NotSelected() {
        //PICKMODE=2 HR 圈定档：态 1=未圈定候选不发卷，无态 2 → 不足失败（转人工，FAILSAFE=3）
        PerfSheet s = sheet("A");
        ResolveContext ctx = ctxWithRaters(s.getId(), "rg1",
                List.of(raterRowWithState("u1", "1"), raterRowWithState("u2", "1")),
                raterGroupCfg("rg1", "2", null));
        RaterResolveResult r = resolver.resolve(
                unit("6", "{\"raterGroupId\":\"rg1\",\"name\":\"互评组\"}", "3"), s, ctx);
        assertEquals(RaterResolveResult.FAIL_NOT_ENOUGH, r.getFailType());
    }

    @Test
    void type7_extractNoTask() {
        RaterResolveResult r = resolver.resolve(
                unit("7", "{\"name\":\"CRM 回款数据\"}", "1"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.EXTRACT, r.getAction());
        assertTrue(r.getRaterKeys().isEmpty());
    }

    /*--------------------------------- FAILSAFE 三档 ---------------------------------*/

    @Test
    void failsafe1_skipAction() {
        //2 型无上级 + 跳过档 → SKIP（开窗服务建 NONE 占位任务+自动台账）
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(null);
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", "1"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.SKIP, r.getAction());
        assertEquals(RaterResolveResult.FAIL_NO_MANAGER, r.getFailType());
    }

    @Test
    void failsafe2_fallbackDirectSuccess() {
        //3 型汇报环失败，回退直属 B 成功 → BUILD 且标记 fallbackDirect
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_RING, "B"));
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(managerLine("B"));
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "2"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("B"), r.getRaterKeys());
        assertTrue(r.isFallbackDirect());
    }

    @Test
    void failsafe2_fallbackAgainFail_manual() {
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_RING, "B"));
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(null);
        RaterResolveResult r = resolver.resolve(
                unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "2"), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.MANUAL, r.getAction());
        assertEquals(RaterResolveResult.FAIL_CHAIN, r.getFailType());
        assertTrue(r.getReason().contains("回退直属上级也失败"));
    }

    @Test
    void blankFailsafe_defaultsToFallback() {
        //failsafe 空串按默认 2 回退直属
        when(hrEmpManagerService.getCurrentManager("A")).thenReturn(managerLine("B"));
        RaterResolveResult r = resolver.resolve(unit("2", "NONE", " "), sheet("A"), ctx());
        assertEquals(RaterResolveResult.Action.BUILD, r.getAction());
        assertEquals(List.of("B"), r.getRaterKeys());
    }

    /*--------------------------------- 缓存 ---------------------------------*/

    @Test
    void chainCachedAcrossUnits() {
        //同一被评人两个 3 型单元：走查只调一次，任职批量查也只调一次
        when(hrEmpManagerService.findFirstUpChain("A"))
                .thenReturn(chain(UpChainView.REASON_TOP, "B", "C"));
        when(hrEmpPositionService.findCurrentPostsByUserKeys(any()))
                .thenReturn(postMapOf(post("B", "p1"), post("C", "p2")));
        ResolveContext ctx = ctx();
        PerfSheet s = sheet("A");
        resolver.resolve(unit("3", "{\"posts\":[{\"id\":\"p2\",\"name\":\"x\"}]}", "3"), s, ctx);
        resolver.resolve(unit("3", "{\"posts\":[{\"id\":\"p1\",\"name\":\"y\"}]}", "3"), s, ctx);
        verify(hrEmpManagerService, times(1)).findFirstUpChain("A");
        verify(hrEmpPositionService, times(1)).findCurrentPostsByUserKeys(any());
    }
}
