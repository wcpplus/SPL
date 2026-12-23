package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F3-2a M2：SchemeViewAssembler 装配单测。
 * 锁 D-39 快照权威+活表补展示件、可评宇宙三态、回显无身份/字段裁剪/CTIME,ID 首票序。
 * SQL 文本与真机字段归冒烟清单；本类不依赖数据库。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SchemeViewAssemblerTest {

    private static final String ETASK = "etask1";
    private static final String CYCLE = "cyc1";
    private static final String SHEET = "sheet1";
    private static final String GROUP = "g1";
    private static final String UNIT = "u1";
    private static final String SRC_UNIT = "u2";
    private static final String UK2 = "uk2";
    private static final String GI1 = "gi1";
    private static final String GI2 = "gi2";
    private static final String IND1 = "ind1";
    private static final String IND2 = "ind2";

    @Mock private PerfIndicatorDao indicatorDao;
    @Mock private PerfIvalueDao ivalueDao;
    @Mock private PerfScoreMapper scoreMapper;
    @Mock private PerfCycleWindowMapper windowMapper;
    @Mock private PerfAttachmentService attachmentService;
    @Mock private PerfProjectDao projectDao;

    private SchemeViewAssembler assembler;

    @BeforeEach
    void setUp() {
        assembler = new SchemeViewAssembler(indicatorDao, ivalueDao, scoreMapper, windowMapper,
                attachmentService, projectDao);
    }

    /*--------------------------------- 挂接定义：快照+活表展示件 ---------------------------------*/

    @Test
    void assemble_gitems_snapshotFieldsPlusLiveDisplayParts() {
        Scheme scheme = scheme(false, null, null);
        when(indicatorDao.findByIds(anyList())).thenReturn(List.of(indicator(IND1, "<p>指标说明</p>")));
        PerfIvalue live = new PerfIvalue();
        live.setIndid(IND1);
        live.setValuekey("score");
        live.setInputtip("请填写本季度得分");
        live.setValidlen(10);
        when(ivalueDao.findByIndids(anyList())).thenReturn(List.of(live));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        //sortcode 升序：gi2(1) 在前 gi1(2) 在后
        assertEquals(GI2, view.getGitems().get(0).getGitemId());
        SchemeView.GitemView g1 = view.getGitems().get(1);
        assertEquals(GI1, g1.getGitemId());
        assertEquals(IND1, g1.getIndid());
        assertEquals(IND1, g1.getIndkey());
        assertEquals("指标一", g1.getIndname());
        assertEquals("<p>指标说明</p>", g1.getTipHtml());//活表 tipHtml
        assertEquals("0", g1.getDynamicadd());//gi1 是静态指标，动态加行在 gi2
        assertEquals("1", view.getGitems().get(0).getDynamicadd());

        SchemeView.ValueView scoreDef = g1.getValues().stream()
                .filter(v -> "score".equals(v.getValuekey())).findFirst().orElseThrow();
        assertEquals("3", scoreDef.getValuetype());
        assertEquals(new BigDecimal("100"), scoreDef.getMaxval());
        assertEquals(2, scoreDef.getScale());
        assertTrue(scoreDef.isAssist() == false);
        assertEquals(1, scoreDef.getOptions().size());
        assertEquals("优", scoreDef.getOptions().get(0).getLabel());
        //D-39 活表两展示件；isrequired 不下发（DTO 无该字段，编译期保证）
        assertEquals("请填写本季度得分", scoreDef.getInputtip());
        assertEquals(10, scoreDef.getValidlen());

        SchemeView.ValueView evidence = g1.getValues().stream()
                .filter(v -> "evidence".equals(v.getValuekey())).findFirst().orElseThrow();
        assertTrue(evidence.isAssist());//佐证值快照面保留
    }

    @Test
    void assemble_liveTablesMissing_displayPartsNullButSnapshotIntact() {
        //活表行被删/查空不阻断装配，展示件为 null、快照字段完整
        Scheme scheme = scheme(false, null, null);
        when(indicatorDao.findByIds(anyList())).thenReturn(List.of());
        when(ivalueDao.findByIndids(anyList())).thenReturn(List.of());

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.GitemView g1 = view.getGitems().stream()
                .filter(g -> GI1.equals(g.getGitemId())).findFirst().orElseThrow();
        assertNull(g1.getTipHtml());
        SchemeView.ValueView scoreDef = g1.getValues().get(0);
        assertNull(scoreDef.getInputtip());
        assertNull(scoreDef.getValidlen());
        assertEquals("3", scoreDef.getValuetype());
    }

    /*--------------------------------- 可评宇宙三态 ---------------------------------*/

    @Test
    void assemble_universe_noRatableJson_renderedNull() {
        SchemeView view = assembler.assemble(etask("0"), scheme(false, null, null), Map.of());
        assertNull(view.getUnit().getUniverse());
    }

    @Test
    void assemble_universe_whitelist_renderedAsList() {
        Map<String, Map<String, Set<String>>> universe = new LinkedHashMap<>();
        universe.put(UNIT, Map.of(GI1, Set.of("score")));

        SchemeView view = assembler.assemble(etask("0"), scheme(false, null, null), universe);

        assertEquals(List.of("score"), view.getUnit().getUniverse().get(GI1));
    }

    @Test
    void assemble_universe_emptyArray_viewOnlyRetained() {
        Map<String, Map<String, Set<String>>> universe = new LinkedHashMap<>();
        universe.put(UNIT, Map.of(GI2, Set.of()));

        SchemeView view = assembler.assemble(etask("0"), scheme(false, null, null), universe);

        assertTrue(view.getUnit().getUniverse().containsKey(GI2));
        assertEquals(0, view.getUnit().getUniverse().get(GI2).size());
    }

    /*--------------------------------- 单元配置面 ---------------------------------*/

    @Test
    void assemble_unitConf_snapshotFieldsAndAnonymousPassthrough() {
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));

        SchemeView view = assembler.assemble(etask("1"), scheme, Map.of());

        assertEquals("1", view.getAnonymous());
        SchemeView.UnitConf conf = view.getUnit();
        assertEquals("6", conf.getEvaltype());
        assertEquals(3, conf.getMinrater());
        assertTrue(conf.isShowRowLock());
        assertEquals(List.of(UK2), conf.getShowUnits());
        assertEquals(List.of("score"), conf.getShowValues().get(GI1));
    }

    /*--------------------------------- 方案名富化 ---------------------------------*/

    @Test
    void assemble_projectName_resolvedFromSnapshotProjectId() {
        Scheme scheme = scheme(false, null, null);
        scheme.setProjectId("proj1");
        PerfProject project = new PerfProject();
        project.setId("proj1");
        project.setName("2026年度绩效方案");
        when(projectDao.findBriefByIds(any())).thenReturn(List.of(project));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        assertEquals("2026年度绩效方案", view.getProjectName());
    }

    @Test
    void assemble_projectName_softDeletedOrMissing_renderedNull() {
        //快照带项目 ID 但窄行查询落空（项目软删 STATE≠1）：出库 null，前端横幅兜底"—"
        Scheme scheme = scheme(false, null, null);
        scheme.setProjectId("proj-gone");
        when(projectDao.findBriefByIds(any())).thenReturn(List.of());

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        assertNull(view.getProjectName());
    }

    @Test
    void assemble_projectIdBlank_daoSkippedAndNameNull() {
        //快照缺项目 ID：短路免查（防 IN 空集/无效调用），名称出库 null
        SchemeView view = assembler.assemble(etask("0"), scheme(false, null, null), Map.of());

        assertNull(view.getProjectName());
        verify(projectDao, never()).findBriefByIds(any());
    }

    /*--------------------------------- 前排回显 ---------------------------------*/

    @Test
    void assemble_echo_fieldsTrimmed_noIdentity_andFirstVoteOrder() {
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "3")));
        //SQL 固定 CTIME,ID 序：rater-B 票行先出现=引擎 putIfAbsent 首票
        PerfScore first = score("rater-b", GI1, "NONE", "{\"score\":77,\"secret\":\"B\"}");
        PerfScore second = score("rater-a", GI1, "NONE", "{\"score\":88,\"secret\":\"A\"}");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(first, second));

        SchemeView view = assembler.assemble(etask("1"), scheme, Map.of());

        assertEquals(1, view.getEchoUnits().size());
        SchemeView.EchoUnit eu = view.getEchoUnits().get(0);
        assertEquals(SRC_UNIT, eu.getUnitId());
        assertEquals("前排单元", eu.getUnitName());
        assertNull(eu.getEvaltype());//人工源单元未设型，F6-5 新字段默认 null（前端不打系统采集标）
        assertEquals("3", eu.getWstate());//源窗已关第二态
        assertEquals(2, eu.getTickets().size());//同单元两评价人两张票，身份不外吐
        SchemeView.EchoRow firstRow = eu.getTickets().get(0).getItems().get(0).getRows().get(0);
        //首票序=CTIME,ID 首次出现序，与引擎 TicketNormalizer putIfAbsent 同口径
        assertEquals(new BigDecimal("77"), firstRow.getValues().get("score"));
        //SHOWVALUES 外字段被剥
        assertNull(firstRow.getValues().get("secret"));
        assertEquals(1, firstRow.getValues().size());
    }

    @Test
    void assemble_echo_extractSource_evaltype7_passedForSystemBadge() {
        //F6-5：回显源是 7 型数据提取单元时，EchoUnit 带 evaltype=7 供前端标"系统采集"；
        //系统票（RATERKEY=NONE）随 listSubmittedBySheet 同口径取回，回显装配路径与人工票完全一致
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        scheme.getUnits().stream().filter(u -> SRC_UNIT.equals(u.getId())).findFirst()
                .orElseThrow().setEvaltype("7");
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of());
        PerfScore system = score("NONE", GI1, "NONE", "{\"score\":80}");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(system));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.EchoUnit eu = view.getEchoUnits().get(0);
        assertEquals("7", eu.getEvaltype());
        assertNull(eu.getWstate());//7 型无人工窗口，窗口态恒 null
        assertEquals(new BigDecimal("80"),
                eu.getTickets().get(0).getItems().get(0).getRows().get(0).getValues().get("score"));
    }

    @Test
    void assemble_echo_orphanGitemSkipped() {
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        PerfScore orphan = score("rater-a", "g-ghost|ind-x", "ghost-gi", "NONE",
                "{\"score\":1}");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(orphan));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        assertEquals(1, view.getEchoUnits().size());
        assertEquals(1, view.getEchoUnits().get(0).getTickets().size());
        assertEquals(0, view.getEchoUnits().get(0).getTickets().get(0).getItems().size());
    }

    @Test
    void assemble_echo_showValuesEmptyForGitem_itemSkipped() {
        //当前单元未配 gi2 回显字段：源票含 gi2 行也不产出
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        PerfScore gi2Row = score("rater-a", GROUP + "|" + IND2, GI2, "NONE", "{\"v\":1}");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(gi2Row));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.EchoTicket ticket = view.getEchoUnits().get(0).getTickets().get(0);
        assertTrue(ticket.getItems().isEmpty());
    }

    @Test
    void assemble_echo_blankDynId_normalizedNone() {
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        when(scoreMapper.listSubmittedBySheet(SHEET))
                .thenReturn(List.of(score("rater-a", GI1, "  ", "{\"score\":90}")));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.EchoRow row = view.getEchoUnits().get(0).getTickets().get(0)
                .getItems().get(0).getRows().get(0);
        assertEquals("NONE", row.getDynId());
    }

    @Test
    void assemble_echo_sourceWithoutTickets_unitStillListedWithWindowState() {
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "1")));
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of());

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.EchoUnit eu = view.getEchoUnits().get(0);
        assertEquals("1", eu.getWstate());
        assertTrue(eu.getTickets().isEmpty());
    }

    @Test
    void assemble_noShowUnits_echoEmptyAndNoVoteQuery() {
        Scheme scheme = scheme(false, null, null);

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        assertTrue(view.getEchoUnits().isEmpty());
        verify(scoreMapper, never()).listSubmittedBySheet(anyString());
        verify(windowMapper, never()).listByCycle(anyString());
        //无回显面：附件收集/反解整条链零交互
        verify(attachmentService, never()).collectFileValueKeys(any());
        verify(attachmentService, never()).resolveRowMetas(anyList(), anySet());
    }

    /*--------------------------------- 前排回显附件（A 切片） ---------------------------------*/

    @Test
    void assemble_echo_attachmentFileMetas_trimmedByShowValues() {
        //快照 gi1 补附件型值槽 attach；SHOWVALUES 允许 score+attach，不允许 attach2/secret
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score", "attach")));
        Scheme.Gitem gi1 = scheme.getGitemsByGroup().get(GROUP).stream()
                .filter(g -> GI1.equals(g.getId())).findFirst().orElseThrow();
        Scheme.ValueDef attach = new Scheme.ValueDef();
        attach.setValuekey("attach");
        attach.setName("工作总结");
        attach.setValuetype("7");
        gi1.setValues(new ArrayList<>(gi1.getValues()));
        gi1.getValues().add(attach);

        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        PerfScore row = score("rater-a", GI1, "NONE",
                "{\"score\":80,\"attach\":[\"fid1\",\"fid2\"],\"secret\":\"x\"}");
        row.setId("row1");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(row));
        when(attachmentService.collectFileValueKeys(scheme)).thenReturn(Set.of("attach"));
        //反解结果故意带白名单外的 attach2 槽，装配器必须二次剔除
        AttachmentView f1 = attachment("fid1", "周报.pdf");
        AttachmentView f2 = attachment("fid2", "总结.docx");
        AttachmentView ghost = attachment("fid9", "不该出现.txt");
        when(attachmentService.resolveRowMetas(anyList(), anySet()))
                .thenReturn(Map.of("row1", Map.of("attach", List.of(f1, f2),
                        "attach2", List.of(ghost))));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.EchoRow er = view.getEchoUnits().get(0).getTickets().get(0)
                .getItems().get(0).getRows().get(0);
        //values 同守白名单：secret 被剥，附件 ID 数组原样保留（前端不直接渲染 ID）
        assertEquals(2, er.getValues().size());
        //fileMetas 仅白名单内 attach 槽，顺序跟随票值 JSON 数组
        assertEquals(Set.of("attach"), er.getFileMetas().keySet());
        assertEquals(List.of("fid1", "fid2"),
                er.getFileMetas().get("attach").stream().map(AttachmentView::getId).toList());
    }

    @Test
    void assemble_echo_attachmentDynamicRows_metasAlignedByDynId() {
        //动态指标两行票（dyn-1/dyn-2）：各行附件元数据按评分行 ID 分别挂载，dynId 透传不串槽
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("attach")));
        Scheme.Gitem gi1 = scheme.getGitemsByGroup().get(GROUP).stream()
                .filter(g -> GI1.equals(g.getId())).findFirst().orElseThrow();
        gi1.setDynamicadd("1");
        Scheme.ValueDef attach = new Scheme.ValueDef();
        attach.setValuekey("attach");
        attach.setName("过程材料");
        attach.setValuetype("7");
        gi1.setValues(new ArrayList<>(gi1.getValues()));
        gi1.getValues().add(attach);

        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        PerfScore row1 = score("rater-a", GI1, "dyn-1", "{\"attach\":[\"f1\"]}");
        row1.setId("row1");
        PerfScore row2 = score("rater-a", GI1, "dyn-2", "{\"attach\":[\"f2\"]}");
        row2.setId("row2");
        when(scoreMapper.listSubmittedBySheet(SHEET)).thenReturn(List.of(row1, row2));
        when(attachmentService.collectFileValueKeys(scheme)).thenReturn(Set.of("attach"));
        when(attachmentService.resolveRowMetas(anyList(), anySet())).thenReturn(Map.of(
                "row1", Map.of("attach", List.of(attachment("f1", "第一行.pdf"))),
                "row2", Map.of("attach", List.of(attachment("f2", "第二行.docx")))));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        List<SchemeView.EchoRow> rows = view.getEchoUnits().get(0).getTickets().get(0)
                .getItems().get(0).getRows();
        assertEquals(2, rows.size());
        assertEquals("dyn-1", rows.get(0).getDynId());
        assertEquals("f1", rows.get(0).getFileMetas().get("attach").get(0).getId());
        assertEquals("dyn-2", rows.get(1).getDynId());
        assertEquals("f2", rows.get(1).getFileMetas().get("attach").get(0).getId());
    }

    @Test
    void assemble_echo_showValuesWithoutFileSlot_resolveSkipped() {
        //N1 退化配置：快照存在附件型值槽，但当前单元 SHOWVALUES 只放行了非附件槽 → 不白调 files 反解
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        Scheme.Gitem gi1 = scheme.getGitemsByGroup().get(GROUP).stream()
                .filter(g -> GI1.equals(g.getId())).findFirst().orElseThrow();
        Scheme.ValueDef attach = new Scheme.ValueDef();
        attach.setValuekey("attach");
        attach.setName("材料");
        attach.setValuetype("7");
        gi1.setValues(new ArrayList<>(gi1.getValues()));
        gi1.getValues().add(attach);

        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        when(scoreMapper.listSubmittedBySheet(SHEET))
                .thenReturn(List.of(score("rater-a", GI1, "NONE", "{\"score\":90,\"attach\":[\"f1\"]}")));
        when(attachmentService.collectFileValueKeys(scheme)).thenReturn(Set.of("attach"));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        verify(attachmentService, never()).resolveRowMetas(anyList(), anySet());
        SchemeView.EchoRow row = view.getEchoUnits().get(0).getTickets().get(0)
                .getItems().get(0).getRows().get(0);
        assertNull(row.getFileMetas());
    }

    @Test
    void assemble_echo_noFileValueKeys_attachmentResolveSkippedAndMetasNull() {
        //快照无附件型值槽：收集结果为空集 → 不触发反解，EchoRow.fileMetas 保持 null
        Scheme scheme = scheme(true, List.of(UK2), Map.of(GI1, Set.of("score")));
        when(windowMapper.listByCycle(CYCLE)).thenReturn(List.of(window(SRC_UNIT, "2")));
        when(scoreMapper.listSubmittedBySheet(SHEET))
                .thenReturn(List.of(score("rater-a", GI1, "NONE", "{\"score\":90}")));
        when(attachmentService.collectFileValueKeys(scheme)).thenReturn(Set.of());

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        verify(attachmentService, never()).resolveRowMetas(anyList(), anySet());
        SchemeView.EchoRow row = view.getEchoUnits().get(0).getTickets().get(0)
                .getItems().get(0).getRows().get(0);
        assertNull(row.getFileMetas());
    }

    @Test
    void assemble_currentUnitMissing_throws() {
        Scheme scheme = scheme(false, null, null);
        PerfEtask etask = etask("0");
        etask.setUnitid("u-ghost");
        assertThrows(RuntimeException.class, () -> assembler.assemble(etask, scheme, Map.of()));
    }

    @Test
    void assemble_fileValueDefinition_exnamesPassedThrough() {
        //F3-3 附件型（7）值定义：活表 perf_ivalue.EXNAMES 白名单随 SchemeView 下发（快照无此列）
        Scheme scheme = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId(GROUP);
        scheme.setGroups(List.of(g));
        Scheme.Unit u = new Scheme.Unit();
        u.setId(UNIT);
        u.setGroupId(GROUP);
        u.setShowUnits(List.of());
        u.setShowValues(Map.of());
        scheme.setUnits(List.of(u));
        Scheme.ValueDef fileDef = new Scheme.ValueDef();
        fileDef.setValuekey("attach");
        fileDef.setName("工作总结");
        fileDef.setValuetype("7");
        Scheme.Gitem gi = new Scheme.Gitem();
        gi.setId("gi-f");
        gi.setGroupId(GROUP);
        gi.setIndid("ind-f");
        gi.setIndkey("indF");
        gi.setSortcode(1);
        gi.setDynamicadd("0");
        gi.setValues(List.of(fileDef));
        scheme.setGitems(List.of(gi));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();

        when(indicatorDao.findByIds(anyList())).thenReturn(List.of());
        PerfIvalue live = new PerfIvalue();
        live.setIndid("ind-f");
        live.setValuekey("attach");
        live.setExnames("pdf,doc");
        when(ivalueDao.findByIndids(anyList())).thenReturn(List.of(live));

        SchemeView view = assembler.assemble(etask("0"), scheme, Map.of());

        SchemeView.ValueView vv = view.getGitems().get(0).getValues().get(0);
        assertEquals("7", vv.getValuetype());
        assertEquals("pdf,doc", vv.getExnames());
    }

    /*--------------------------------- 夹具 ---------------------------------*/

    private PerfEtask etask(String anonymous) {
        PerfEtask e = new PerfEtask();
        e.setId(ETASK);
        e.setCycleid(CYCLE);
        e.setSheetid(SHEET);
        e.setGroupid(GROUP);
        e.setUnitid(UNIT);
        e.setRaterkey("user001");
        e.setAnonymous(anonymous);
        return e;
    }

    private PerfCycleWindow window(String unitId, String wstate) {
        PerfCycleWindow w = new PerfCycleWindow();
        w.setUnitid(unitId);
        w.setWstate(wstate);
        return w;
    }

    private PerfIndicator indicator(String indid, String content) {
        PerfIndicator ind = new PerfIndicator();
        ind.setId(indid);
        ind.setContent(content);
        return ind;
    }

    private AttachmentView attachment(String id, String title) {
        AttachmentView a = new AttachmentView();
        a.setId(id);
        a.setTitle(title);
        a.setFilename(title);
        a.setExname("pdf");
        a.setFilesize(1024L);
        return a;
    }

    private PerfScore score(String raterKey, String gitemId, String dynId, String valuesJson) {
        String groupId;
        String indkey;
        if (GI1.equals(gitemId)) {
            groupId = GROUP;
            indkey = IND1;
        } else if (GI2.equals(gitemId)) {
            groupId = GROUP;
            indkey = IND2;
        } else {
            groupId = "g-ghost";
            indkey = "ind-x";
        }
        return score(raterKey, groupId + "|" + indkey, gitemId, dynId, valuesJson);
    }

    private PerfScore score(String raterKey, String groupIndKey, String gitemId,
                            String dynId, String valuesJson) {
        PerfScore s = new PerfScore();
        s.setRaterkey(raterKey);
        s.setUnitid(SRC_UNIT);
        s.setGroupid(groupIndKey.substring(0, groupIndKey.indexOf('|')));
        s.setIndkey(groupIndKey.substring(groupIndKey.indexOf('|') + 1));
        s.setDynid(dynId);
        s.setValuesjson(valuesJson);
        return s;
    }

    /**
     * @param withEcho   当前单元是否挂前排回显（showUnits/showValues/锁行/下限/6 型）
     */
    private Scheme scheme(boolean withEcho, List<String> showUnits,
                          Map<String, Set<String>> showValues) {
        Scheme scheme = new Scheme();
        Scheme.Group g = new Scheme.Group();
        g.setId(GROUP);
        scheme.setGroups(List.of(g));

        Scheme.Unit u1 = new Scheme.Unit();
        u1.setId(UNIT);
        u1.setGroupId(GROUP);
        u1.setUnitkey("uk1");
        u1.setName("主管评价");
        Scheme.Unit u2 = new Scheme.Unit();
        u2.setId(SRC_UNIT);
        u2.setGroupId(GROUP);
        u2.setUnitkey(UK2);
        u2.setName("前排单元");
        if (withEcho) {
            u1.setEvaltype("6");
            u1.setMinrater(3);
            u1.setShowRowLock(true);
            u1.setShowUnits(showUnits);
            u1.setShowValues(showValues);
        } else {
            u1.setShowUnits(List.of());
            u1.setShowValues(Map.of());
        }
        scheme.setUnits(List.of(u1, u2));

        Scheme.Gitem gi1 = new Scheme.Gitem();
        gi1.setId(GI1);
        gi1.setGroupId(GROUP);
        gi1.setIndid(IND1);
        gi1.setIndkey(IND1);
        gi1.setIndname("指标一");
        gi1.setDynamicadd("0");
        gi1.setSortcode(2);
        Scheme.ValueDef score = new Scheme.ValueDef();
        score.setValuekey("score");
        score.setName("得分");
        score.setValuetype("3");
        score.setAssist(false);
        score.setMaxval(new BigDecimal("100"));
        score.setScale(2);
        Scheme.OptionDef opt = new Scheme.OptionDef();
        opt.setLabel("优");
        opt.setValue("a");
        opt.setScore(new BigDecimal("90"));
        score.setOptions(List.of(opt));
        Scheme.ValueDef evidence = new Scheme.ValueDef();
        evidence.setValuekey("evidence");
        evidence.setName("完成证据");
        evidence.setValuetype("1");
        evidence.setAssist(true);
        gi1.setValues(List.of(score, evidence));

        Scheme.Gitem gi2 = new Scheme.Gitem();
        gi2.setId(GI2);
        gi2.setGroupId(GROUP);
        gi2.setIndid(IND2);
        gi2.setIndkey(IND2);
        gi2.setIndname("动态指标");
        gi2.setDynamicadd("1");
        gi2.setSortcode(1);
        gi2.setValues(List.of());

        scheme.setGitems(List.of(gi1, gi2));
        scheme.setRefs(List.of());
        scheme.setParamDefs(List.of());
        scheme.ensureIndexes();
        return scheme;
    }
}
