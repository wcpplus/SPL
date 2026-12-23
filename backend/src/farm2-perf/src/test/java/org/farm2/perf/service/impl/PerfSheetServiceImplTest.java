package org.farm2.perf.service.impl;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfCheckinMapper;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.ManagerLine;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.sheet.PerfSheetCoefDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateDto;
import org.farm2.perf.dto.sheet.PerfSheetCreateResult;
import org.farm2.perf.dto.sheet.PerfSheetFlagDto;
import org.farm2.perf.dto.sheet.PerfSheetRemoveDto;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 花名册维护矩阵（P4-F1-5）：真实 planner/resolver/writer 串真实口径（画像快照/冻结组解析/
 * 确定性抽签/台账 fan-out 与启动共用同一内核），mock Dao 层。
 * 覆盖：系数校验、特殊处理状态机（标记 9/手工回流 1/2）、个人说明 SET NULL、
 * 补建（查重/启用闸/已关窗组跳过/默认豁免）、移除（状态闸/零 score 闸/级联七表）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfSheetServiceImplTest {

    @Mock PerfSheetDao perfSheetDao;
    @Mock PerfSheetMapper perfSheetMapper;
    @Mock PerfCycleDao perfCycleDao;
    @Mock PerfCycleWindowMapper perfCycleWindowMapper;
    @Mock PerfRaterListMapper perfRaterListMapper;
    @Mock PerfResolveFailMapper perfResolveFailMapper;
    @Mock PerfEtaskMapper perfEtaskMapper;
    @Mock PerfDynitemMapper perfDynitemMapper;
    @Mock PerfCheckinMapper perfCheckinMapper;
    @Mock PerfKeyeventMapper perfKeyeventMapper;
    @Mock PerfScoreMapper perfScoreMapper;
    @Mock PerfAuditServiceInter perfAuditService;
    @Mock DicEntityServiceInter dicEntityService;
    @Mock DicTypeServiceInter dicTypeService;
    @Mock PerfEtaskReconcileService etaskReconcileService;
    @Mock PerfSharedServiceInter sharedService;
    //P8-2：特殊处理回流/移除自愈的 2→3 收口器（字段注入，手工塞 mock）
    @Mock PerfCycleStageAdvancer stageAdvancer;

    private PerfSheetServiceImpl service;
    private PerfCycle cycle;

    @BeforeEach
    void setUp() {
        //真实内核三件：resolver/planner 手工 new 串真实口径，writer 直建；Dao 层全 mock
        org.farm2.perf.dao.PerfScopeMapper scopeMapper =
                org.mockito.Mockito.mock(org.farm2.perf.dao.PerfScopeMapper.class);
        PerfScopeResolver realResolver = new PerfScopeResolver();
        ReflectionTestUtils.setField(realResolver, "scopeMapper", scopeMapper);
        HrEmpStatusClassifier hrClassifier = org.mockito.Mockito.mock(HrEmpStatusClassifier.class);
        HrEmpStatusClassifier.Snapshot hr =
                org.mockito.Mockito.mock(HrEmpStatusClassifier.Snapshot.class);
        when(hr.statusCodes()).thenReturn(Map.of("x9", "3"));
        when(hrClassifier.load()).thenReturn(hr);
        PerfCyclePlanner realPlanner = new PerfCyclePlanner(scopeMapper, realResolver,
                org.mockito.Mockito.mock(org.farm2.perf.dao.PerfRaterGroupDao.class),
                org.mockito.Mockito.mock(org.farm2.perf.dao.PerfEunitDao.class),
                org.mockito.Mockito.mock(org.farm2.perf.dao.PerfGroupDao.class),
                hrClassifier);
        //补建夹具：u4 画像（orgA/专员/上级 m1）
        when(scopeMapper.findPersonProfiles(anyCollection())).thenAnswer(inv -> {
            PersonProfile p = new PersonProfile();
            p.setUserkey("u4");
            p.setName("甲四");
            p.setOrgid("orgA");
            p.setOrgname("总裁办");
            p.setPostid("post4");
            p.setPostname("专员");
            p.setStartdate("20260601");
            return List.of(p);
        });
        when(scopeMapper.findCurrentManagerLines(anyCollection())).thenAnswer(inv -> {
            ManagerLine line = new ManagerLine();
            line.setUserkey("u4");
            line.setManagerkey("m1");
            line.setStartdate("20260601");
            return List.of(line);
        });
        when(scopeMapper.findNameRows(anyCollection())).thenAnswer(inv -> {
            List<NameRow> rows = new ArrayList<>();
            for (Object o : (java.util.Collection<?>) inv.getArgument(0)) {
                String k = (String) o;
                String name = Map.of("u4", "甲四", "m1", "老大", "u1", "甲一", "u2", "甲二").get(k);
                if (name != null) {
                    NameRow row = new NameRow();
                    row.setUserkey(k);
                    row.setName(name);
                    rows.add(row);
                }
            }
            return rows;
        });
        when(scopeMapper.filterEnabledLoginnames(anyCollection()))
                .thenAnswer(inv -> new ArrayList<>(inv.getArgument(0)));

        PerfRuntimeWriter writer = new PerfRuntimeWriter(perfSheetMapper, perfRaterListMapper,
                perfResolveFailMapper, perfEtaskMapper);
        //特殊处理原因字典：实体 de1 + 字典项 1/2/3（0 正常/4 其他为系统内置键不入库）
        DicEntity exemptDict = new DicEntity();
        exemptDict.setId("de1");
        when(dicEntityService.getDicEntityByKeyId("PERF_EXEMPT_TYPE")).thenReturn(exemptDict);
        when(dicTypeService.getDicTypes(any())).thenReturn(List.of(
                dicType("1", "试用期不定档"), dicType("2", "病事假超半年"),
                dicType("3", "立案未结")));
        //F2b-2：对账默认空摘要，createSheets 挂载行为由专门用例验证
        when(etaskReconcileService.materializeForNewSheets(any(), any(), anyList(), any()))
                .thenReturn(new org.farm2.perf.dto.rater.ReconcileSummary());
        service = new PerfSheetServiceImpl(perfSheetDao, perfSheetMapper, perfCycleDao,
                perfCycleWindowMapper, perfRaterListMapper, perfResolveFailMapper,
                perfEtaskMapper, perfDynitemMapper, perfCheckinMapper, perfKeyeventMapper,
                perfScoreMapper, realResolver, realPlanner, writer, perfAuditService,
                dicEntityService, dicTypeService, etaskReconcileService, sharedService);
        ReflectionTestUtils.setField(service, "stageAdvancer", stageAdvancer);

        cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setProjectid("p1");
        cycle.setName("2026年11月考核");
        cycle.setCstate("3");
        cycle.setState("1");
        cycle.setIslatest("1");
        cycle.setConfjson(confJson());
        when(perfCycleDao.findById("c1")).thenReturn(cycle);
        when(perfCycleDao.lockById(anyString())).thenAnswer(inv -> perfCycleDao.findById(inv.getArgument(0)));
    }

    /*--------------------------------- 系数 ---------------------------------*/

    @Test
    void editCoef_happyAndAudited() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        PerfSheetCoefDto dto = new PerfSheetCoefDto();
        dto.setCycleid("c1");
        PerfSheetCoefDto.CoefItem item = new PerfSheetCoefDto.CoefItem();
        item.setSheetid("s1");
        item.setCoef(new BigDecimal("1.2000"));
        dto.setItems(List.of(item));

        service.editCoef(dto);

        ArgumentCaptor<PerfSheet> cap = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao).update(cap.capture());
        assertEquals(0, new BigDecimal("1.2000").compareTo(cap.getValue().getCoef()));
        assertNullFieldsExcept(cap.getValue());
        verify(perfAuditService).append(eq("SHEET"), eq("s1"), eq("EDIT"), any(), any(), anyString());
    }

    @Test
    void editCoef_validations() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);

        PerfSheetCoefDto neg = dto("s1", new BigDecimal("-1"));
        assertTrue(assertThrows(RuntimeException.class, () -> service.editCoef(neg))
                .getMessage().contains("不能为负"));

        PerfSheetCoefDto big = dto("s1", new BigDecimal("100000"));
        assertTrue(assertThrows(RuntimeException.class, () -> service.editCoef(big))
                .getMessage().contains("99999.9999"));

        //他周期 sheet 拒绝
        PerfSheet foreign = sheet("s9", "u9", "外人", "2");
        foreign.setCycleid("c2");
        when(perfSheetDao.findById("s9")).thenReturn(foreign);
        PerfSheetCoefDto wrong = dto("s9", BigDecimal.ONE);
        assertTrue(assertThrows(RuntimeException.class, () -> service.editCoef(wrong))
                .getMessage().contains("不属于当前周期"));
    }

    /*--------------------------------- 特殊处理 ---------------------------------*/

    @Test
    void setExempt_markThenClear_reflowByCycleState() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);

        //标记：SSTATE 2→9
        PerfSheetFlagDto mark = flag("s1", "2", null);
        service.setExempt(mark);
        ArgumentCaptor<PerfSheet> cap1 = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao).update(cap1.capture());
        assertEquals("9", cap1.getValue().getSstate());
        assertEquals("2", cap1.getValue().getExempttype());

        //取消：周期进行中→回 2
        PerfSheet marked = sheet("s1", "u1", "甲一", "9");
        marked.setExempttype("2");
        when(perfSheetDao.findById("s1")).thenReturn(marked);
        service.setExempt(flag("s1", "0", null));
        ArgumentCaptor<PerfSheet> cap2 = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao, org.mockito.Mockito.times(2)).update(cap2.capture());
        assertEquals("2", cap2.getValue().getSstate());
        assertEquals("0", cap2.getValue().getExempttype());

        //取消：周期目标确认中→回 1
        cycle.setCstate("2");
        PerfSheet marked2 = sheet("s1", "u1", "甲一", "9");
        marked2.setExempttype("1");
        when(perfSheetDao.findById("s1")).thenReturn(marked2);
        service.setExempt(flag("s1", "0", null));
        ArgumentCaptor<PerfSheet> cap3 = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao, org.mockito.Mockito.times(3)).update(cap3.capture());
        assertEquals("1", cap3.getValue().getSstate());

        //F2b-2：每次 setExempt 尾部都条件推进（2→3 由 SQL 自身过滤，回 1/标 9 时 0 行生效）
        verify(perfSheetDao, org.mockito.Mockito.times(3))
                .advanceToPendingEval(eq(List.of("s1")), anyString());
    }

    @Test
    void setExempt_markRejectedOnLateState() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "5");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        assertTrue(assertThrows(RuntimeException.class, () -> service.setExempt(flag("s1", "1", null)))
                .getMessage().contains("不允许标记特殊处理"));
    }

    @Test
    void setExempt_clearReflow_selfHealsWhenBothSigned() {
        //F1b：取消特殊处理回流 1 态，若两签已齐（半态）自愈 1→2 并尝试周期 2→3
        cycle.setCstate("2");
        PerfSheet sheet = sheet("s1", "u1", "甲一", "9");
        sheet.setExempttype("1");
        sheet.setSelfconfirm("1");
        sheet.setMgrconfirm("1");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        when(perfSheetMapper.advanceIfConfirmed(eq("s1"), anyString())).thenReturn(1);

        service.setExempt(flag("s1", "0", null));

        verify(perfSheetMapper).advanceIfConfirmed(eq("s1"), anyString());
        //P8-2：周期 2→3 收口到 stageAdvancer
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed(eq("c1"), anyString());
    }

    @Test
    void setExempt_systemType4ValidEvenWithoutDict() {
        //字典实体缺失：系统兜底键 4（其他）仍放行，0/4 不依赖字典配置
        when(dicEntityService.getDicEntityByKeyId("PERF_EXEMPT_TYPE")).thenReturn(null);
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);

        service.setExempt(flag("s1", "4", null));

        ArgumentCaptor<PerfSheet> cap = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao).update(cap.capture());
        assertEquals("9", cap.getValue().getSstate());
        assertEquals("4", cap.getValue().getExempttype());
    }

    @Test
    void setExempt_unknownRejectedWhenDictMissing() {
        //字典实体缺失 + 非系统键：fail-closed 拒绝且不落库
        when(dicEntityService.getDicEntityByKeyId("PERF_EXEMPT_TYPE")).thenReturn(null);
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.setExempt(flag("s1", "5", null)));
        assertTrue(ex.getMessage().contains("字典"));
        verify(perfSheetDao, never()).update(any());
    }

    @Test
    void setExempt_dictItemAcceptedAndOutsiderRejected() {
        //字典项 3 命中：标记成功
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        service.setExempt(flag("s1", "3", null));
        ArgumentCaptor<PerfSheet> cap = ArgumentCaptor.forClass(PerfSheet.class);
        verify(perfSheetDao).update(cap.capture());
        assertEquals("3", cap.getValue().getExempttype());

        //字典外键 9（非系统键）：拒绝
        PerfSheet another = sheet("s2", "u2", "甲二", "2");
        when(perfSheetDao.findById("s2")).thenReturn(another);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.setExempt(flag("s2", "9", null)));
        assertTrue(ex.getMessage().contains("字典"));
    }

    /*--------------------------------- 个人说明 ---------------------------------*/

    @Test
    void setNote_setAndClear() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        sheet.setNote("原说明");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);

        service.setNote(flag("s1", null, "新说明"));
        verify(perfSheetDao).update(any(PerfSheet.class));

        //清空走专用 SET NULL（通用 update 跳 null 列）
        service.setNote(flag("s1", null, "  "));
        verify(perfSheetMapper).clearNote(eq("s1"), anyString());

        PerfSheetFlagDto tooLong = flag("s1", null, "x".repeat(513));
        assertTrue(assertThrows(RuntimeException.class, () -> service.setNote(tooLong))
                .getMessage().contains("512"));
    }

    /*--------------------------------- 补建 ---------------------------------*/

    @Test
    void createSheets_existingRejected() {
        when(perfSheetMapper.findObjkeysByCycle(eq("c1"), anyList())).thenReturn(List.of("u1"));
        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u1"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.createSheets(dto));
        assertTrue(ex.getMessage().contains("已在"));
    }

    @Test
    void createSheets_happy_withRaterSyncAndFailRows() {
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());
        List<PerfRaterList> raterRows = new ArrayList<>();
        doAnswer(inv -> {
            raterRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfRaterListMapper).batchInsert(anyList());
        List<PerfResolveFail> failRows = new ArrayList<>();
        doAnswer(inv -> {
            failRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfResolveFailMapper).batchInsert(anyList());
        //F2c-2 S2 口径：仅开窗中（WSTATE=2）的单元参与 360 同步；eu1 开窗 → 同步
        PerfCycleWindow open = new PerfCycleWindow();
        open.setUnitid("eu1");
        open.setGroupid("grp_eval2");
        open.setWstate("2");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(open));

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        PerfSheetCreateResult result = service.createSheets(dto);

        assertEquals(1, result.getSheetCount());
        assertEquals(0, result.getSkippedGroups().size());
        //默认 EXEMPTTYPE=1 → SSTATE=9；画像快照与启动同口径
        assertEquals("9", sheets.get(0).getSstate());
        assertEquals("1", sheets.get(0).getExempttype());
        assertEquals("甲四", sheets.get(0).getObjname());
        assertEquals("m1", sheets.get(0).getMgrkey());
        assertEquals(0, new BigDecimal("1.0000").compareTo(sheets.get(0).getCoef()));
        //rg1 候选 u1/u2（x9 离职排除）−u4 全保留；N=1 抽签：1 中签 2/1 未中签 3
        assertEquals(2, raterRows.size());
        assertEquals(1, raterRows.stream().filter(r -> "2".equals(r.getLstate())).count());
        assertEquals(1, raterRows.stream().filter(r -> "3".equals(r.getLstate())).count());
        //有效票 1 < 最少有效票 2 → 台账 fan-out 1 行（eu1 未关窗）
        assertEquals(1, failRows.size());
        assertEquals("4", failRows.get(0).getFailtype());
        verify(perfAuditService).append(eq("SHEET"), eq("c1"), eq("CREATE_BATCH"),
                any(), any(), anyString());
        //F2b-2：补建尾部同事务挂载任务补物化（本夹具无开窗中组，mock 空摘要）
        verify(etaskReconcileService).materializeForNewSheets(
                eq(cycle), any(), anyList(), anyString());
        assertEquals(0, result.getEtaskAdded());
    }

    @Test
    void createSheets_reconcileSummaryPassedThrough() {
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        org.farm2.perf.dto.rater.ReconcileSummary summary =
                new org.farm2.perf.dto.rater.ReconcileSummary();
        summary.setAdded(2);
        summary.setPlaceholderAdded(1);
        when(etaskReconcileService.materializeForNewSheets(any(), any(), anyList(), any()))
                .thenReturn(summary);

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        PerfSheetCreateResult result = service.createSheets(dto);

        //真人 2 + 占位 1 全量计入补建任务数
        assertEquals(3, result.getEtaskAdded());
    }

    @Test
    void createSheets_closedWindowGroupSkipped() {
        List<PerfRaterList> raterRows = new ArrayList<>();
        doAnswer(inv -> {
            raterRows.addAll(inv.getArgument(0));
            return null;
        }).when(perfRaterListMapper).batchInsert(anyList());
        PerfCycleWindow closed = new PerfCycleWindow();
        //F2c-2：关窗行按单元，eu1 WSTATE=3 定格零触碰 → 跳过
        closed.setUnitid("eu1");
        closed.setGroupid("grp_eval2");
        closed.setWstate("3");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of(closed));

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        PerfSheetCreateResult result = service.createSheets(dto);

        //唯一引用单元属已关窗组 → 名单/台账全跳过，组名进 skippedGroups
        assertTrue(result.getSkippedGroups().contains("同事互评组"));
        assertEquals(0, result.getRaterListRows());
        assertEquals(0, result.getResolveFailRows());
        assertTrue(raterRows.isEmpty());
    }

    @Test
    void createSheets_exempt0FollowsCycleState() {
        List<PerfSheet> sheets = new ArrayList<>();
        doAnswer(inv -> {
            sheets.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        cycle.setCstate("2");

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        dto.setExempttype("0");
        service.createSheets(dto);
        assertEquals("1", sheets.get(0).getSstate(), "周期目标确认中+不豁免→SSTATE=1");
        assertEquals("0", sheets.get(0).getExempttype());
    }

    @Test
    void createSheets_selfOnlyMode_marksNoMgrConfirm() {
        //F1b D-70 坑②：仅本人模式补建的待确认表，同事务置上级复核位占位（与启动路径同收口）
        ConfSnapshot snap = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setNeedConfirm(true);
        p.setNeedMgrConfirm(false);
        snap.setProject(p);
        snap.setGroups(List.of());
        snap.setUnits(List.of());
        snap.setGitems(List.of());
        snap.setRefs(List.of());
        snap.setParamDefs(List.of());
        snap.setRaterGroups(List.of());
        cycle.setConfjson(com.alibaba.fastjson2.JSON.toJSONString(snap));
        cycle.setCstate("2");
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        List<PerfSheet> inserted = new ArrayList<>();
        doAnswer(inv -> {
            inserted.addAll(inv.getArgument(0));
            return null;
        }).when(perfSheetMapper).batchInsert(anyList());

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        dto.setExempttype("0");
        service.createSheets(dto);

        assertEquals("1", inserted.get(0).getSstate());
        verify(perfSheetMapper).markNoMgrConfirm(eq("c1"), anyList(), anyString());
    }

    @Test
    void createSheets_dualSignMode_doesNotMarkNoMgrConfirm() {
        //双签（含老快照缺省）模式补建：上级复核位保持 0，不调占位语句
        when(perfCycleWindowMapper.listByCycle("c1")).thenReturn(List.of());
        doAnswer(inv -> null).when(perfSheetMapper).batchInsert(anyList());
        cycle.setCstate("2");

        PerfSheetCreateDto dto = new PerfSheetCreateDto();
        dto.setCycleid("c1");
        dto.setLogins(List.of("u4"));
        dto.setExempttype("0");
        service.createSheets(dto);

        verify(perfSheetMapper, never()).markNoMgrConfirm(anyString(), anyList(), anyString());
    }

    /*--------------------------------- 移除 ---------------------------------*/

    @Test
    void removeSheets_stateAndScoreGuards() {
        PerfSheetRemoveDto dto = new PerfSheetRemoveDto();
        dto.setCycleid("c1");
        dto.setSheetids(List.of("s1"));

        //CSTATE=5 校准中拒绝（新边界：评价窗口期 4 已放行，校准/公示 5/6 仍拦）
        cycle.setCstate("5");
        assertTrue(assertThrows(RuntimeException.class, () -> service.removeSheets(dto))
                .getMessage().contains("周期当前状态不允许调整花名册"));

        //CSTATE=4 评价窗口期 + 零 score：放行并完成级联删除
        cycle.setCstate("4");
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        when(perfScoreMapper.countBySheet("s1")).thenReturn(0);
        service.removeSheets(dto);
        verify(perfSheetDao).deleteById("s1");

        //有 score 拒绝（逐表零评分闸保留）
        when(perfScoreMapper.countBySheet("s1")).thenReturn(2);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.removeSheets(dto));
        assertTrue(ex.getMessage().contains("甲一"));
        assertTrue(ex.getMessage().contains("评分数据"));
    }

    @Test
    void removeSheets_cascadeSevenTables() {
        PerfSheet sheet = sheet("s1", "u1", "甲一", "2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet);
        when(perfScoreMapper.countBySheet("s1")).thenReturn(0);

        PerfSheetRemoveDto dto = new PerfSheetRemoveDto();
        dto.setCycleid("c1");
        dto.setSheetids(List.of("s1"));
        service.removeSheets(dto);

        //F7-S3 刀5c：共评表先销附件后物理删（不计入零评分闸，旁路收口）
        verify(sharedService).cascadeDeleteSheet("s1");
        //六张子表按 SHEETID 物理删 + sheet 本身 + 审计
        verify(perfEtaskMapper).delete(eq("PERF_ETASK"), anyList());
        verify(perfRaterListMapper).delete(eq("PERF_RATER_LIST"), anyList());
        verify(perfDynitemMapper).delete(eq("PERF_DYNITEM"), anyList());
        verify(perfCheckinMapper).delete(eq("PERF_CHECKIN"), anyList());
        verify(perfKeyeventMapper).delete(eq("PERF_KEYEVENT"), anyList());
        verify(perfResolveFailMapper).delete(eq("PERF_RESOLVE_FAIL"), anyList());
        verify(perfSheetDao).deleteById("s1");
        verify(perfAuditService).append(eq("SHEET"), eq("s1"), eq("DELETE"), any(), any(), anyString());
    }

    @Test
    void removeSheets_raterSideDataPreserved() {
        //模型 B（2026-11-07 拍板）：移除只退出被考核人身份——本人七表级联删除，
        //其作为评价人在他人考核表上的任务（全状态）与他人 360 名单候选行全部保留，零跨表清理、零对账
        cycle.setCstate("4");
        when(perfSheetDao.findById("s1")).thenReturn(sheet("s1", "u1", "甲一", "2"));
        when(perfScoreMapper.countBySheet("s1")).thenReturn(0);

        PerfSheetRemoveDto dto = new PerfSheetRemoveDto();
        dto.setCycleid("c1");
        dto.setSheetids(List.of("s1"));
        service.removeSheets(dto);

        //本人七表级联 + 逐表审计照常
        verify(perfSheetDao).deleteById("s1");
        verify(perfAuditService).append(eq("SHEET"), eq("s1"), eq("DELETE"), any(), any(), anyString());
        //评价人侧零触碰：跨表任务删除与对账收敛都不应发生（他人 360 名单行无跨表删除入口，
        //其同 sheet 级联由七表用例锁 SHEETID 作用域，模型 B 下不存在按 ID 跨表清理的调用路径）
        verify(perfEtaskMapper, never()).deleteByIds(anyList());
        verify(etaskReconcileService, never())
                .reconcileRaterGroup(any(), any(), anyString(), anyList(), anyString());
        //周期级汇总审计仍记录，且带评价人侧保留策略标记
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(perfAuditService).append(eq("CYCLE"), eq("c1"), eq("SHEET_REMOVE_BATCH"),
                any(), captor.capture(), anyString());
        assertEquals(1, captor.getValue().get("removed_sheets"));
        assertEquals("PRESERVED", captor.getValue().get("rater_side_policy"));
    }

    @Test
    void removeSheets_inConfirmState_triesCycleAdvance() {
        //F1b：确认中周期移除考核表后，原子尝试周期 2→3（尚有未确认表时 SQL 返 0，幂等不报错）
        cycle.setCstate("2");
        when(perfSheetDao.findById("s1")).thenReturn(sheet("s1", "u1", "甲一", "1"));
        when(perfScoreMapper.countBySheet("s1")).thenReturn(0);

        PerfSheetRemoveDto dto = new PerfSheetRemoveDto();
        dto.setCycleid("c1");
        dto.setSheetids(List.of("s1"));
        service.removeSheets(dto);

        //P8-2：周期 2→3 收口到 stageAdvancer
        verify(stageAdvancer).tryEnterExecutionByAllConfirmed(eq("c1"), anyString());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfSheet sheet(String id, String objkey, String objname, String sstate) {
        PerfSheet sheet = new PerfSheet();
        sheet.setId(id);
        sheet.setCycleid("c1");
        sheet.setObjkey(objkey);
        sheet.setObjname(objname);
        sheet.setSstate(sstate);
        sheet.setCoef(new BigDecimal("1.0000"));
        sheet.setExempttype("0");
        sheet.setState("1");
        return sheet;
    }

    private PerfSheetCoefDto dto(String sheetId, BigDecimal coef) {
        PerfSheetCoefDto dto = new PerfSheetCoefDto();
        dto.setCycleid("c1");
        PerfSheetCoefDto.CoefItem item = new PerfSheetCoefDto.CoefItem();
        item.setSheetid(sheetId);
        item.setCoef(coef);
        dto.setItems(List.of(item));
        return dto;
    }

    private DicType dicType(String keyid, String name) {
        DicType t = new DicType();
        t.setKeyid(keyid);
        t.setName(name);
        return t;
    }

    private PerfSheetFlagDto flag(String sheetId, String exempttype, String note) {
        PerfSheetFlagDto dto = new PerfSheetFlagDto();
        dto.setSheetid(sheetId);
        dto.setExempttype(exempttype);
        dto.setNote(note);
        return dto;
    }

    /** 窄更新防串改：patch 除 id/coef/骨架编辑列外不得携带其他业务列 */
    private void assertNullFieldsExcept(PerfSheet patch) {
        org.junit.jupiter.api.Assertions.assertNull(patch.getObjkey());
        org.junit.jupiter.api.Assertions.assertNull(patch.getSstate());
        org.junit.jupiter.api.Assertions.assertNull(patch.getExempttype());
        org.junit.jupiter.api.Assertions.assertNull(patch.getNote());
    }

    /** CONFJSON v2 夹具：评价组 grp_eval2 被 6 型单元 eu1 引用 rg1（users u1/u2/x9，N=1/MIN=2） */
    private String confJson() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId("p1");
        p.setName("演示考核");
        snapshot.setProject(p);
        Scheme.Group eval = new Scheme.Group();
        eval.setId("grp_eval2");
        eval.setName("同事互评");
        eval.setGrouptype("2");
        eval.setSortcode(1);
        snapshot.setGroups(List.of(eval));
        Scheme.Unit unit = new Scheme.Unit();
        unit.setId("eu1");
        unit.setGroupId("grp_eval2");
        unit.setName("互评单元");
        unit.setEvaltype("6");
        unit.setEvalref("{\"raterGroupId\":\"rg1\",\"name\":\"同事互评组\"}");
        unit.setFailsafe("1");
        snapshot.setUnits(List.of(unit));
        snapshot.setGitems(List.of());
        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        ConfSnapshot.RaterGroup rg = new ConfSnapshot.RaterGroup();
        rg.setId("rg1");
        rg.setName("同事互评组");
        rg.setScopeJson("{\"users\":[\"u1\",\"u2\",\"x9\"]}");
        rg.setPickMode("1");
        rg.setRaterCount(1);
        rg.setMinVotes(2);
        snapshot.setRaterGroups(List.of(rg));
        return com.alibaba.fastjson2.JSON.toJSONString(snapshot);
    }
}
