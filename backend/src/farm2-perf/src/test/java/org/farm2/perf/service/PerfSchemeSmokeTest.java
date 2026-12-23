package org.farm2.perf.service;

import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfEunitSaveDto;
import org.farm2.perf.dto.PerfGitemSaveDto;
import org.farm2.perf.dto.PerfGroupAddDto;
import org.farm2.perf.dto.PerfGroupEditDto;
import org.farm2.perf.dto.PerfProjectDto;
import org.farm2.perf.dto.PerfValidateFinding;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.service.impl.PerfEunitServiceImpl;
import org.farm2.perf.service.impl.PerfGitemServiceImpl;
import org.farm2.perf.service.impl.PerfGroupServiceImpl;
import org.farm2.perf.service.impl.PerfProjectServiceImpl;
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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * F6-2 L2 样板冒烟（销售年度 KPI / 360 素质）：经真实服务保存路径
 * （project→group→unit→gitem 服务方法，与界面提交同源校验）构造完整项目，
 * 再调发布前校验器断言<b>零错误</b>。DAO 全 Mock 落内存表，无 DB 依赖。
 * 指标库（indicator+ivalue）按 L2 口径预置（指标定义 UI 不是本批验证对象）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfSchemeSmokeTest {

    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfPtypeDao perfPtypeDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfEunitDao perfEunitDao;
    @Mock
    private PerfGitemDao perfGitemDao;
    @Mock
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock
    private PerfIndicatorDao perfIndicatorDao;
    @Mock
    private PerfIvalueDao perfIvalueDao;
    @Mock
    private org.farm2.perf.dao.PerfRruleDao perfRruleDao;
    @Mock
    private PerfRaterGroupDao perfRaterGroupDao;
    @Mock
    private PerfWindowDependencyValidator windowDependencyValidator;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfProjectServiceImpl projectService;
    @InjectMocks
    private PerfGroupServiceImpl groupService;
    @InjectMocks
    private PerfEunitServiceImpl eunitService;
    @InjectMocks
    private PerfGitemServiceImpl gitemService;
    @InjectMocks
    private PerfProjectValidator validator;

    private final Map<String, PerfProject> projects = new LinkedHashMap<>();
    private final Map<String, PerfGroup> groups = new LinkedHashMap<>();
    private final Map<String, PerfEunit> units = new LinkedHashMap<>();
    private final Map<String, PerfGitem> gitems = new LinkedHashMap<>();
    private final Map<String, PerfIndicator> indicators = new LinkedHashMap<>();
    private final Map<String, PerfIvalue> ivalues = new LinkedHashMap<>();
    private final Map<String, PerfRaterGroup> raterGroups = new LinkedHashMap<>();

    /**合法两档等次（A[80,∞)/D[0,80) 首尾衔接）*/
    private static final String GRADE_OK =
            "{\"grades\":["
                    + "{\"key\":\"A\",\"name\":\"优\",\"sort\":1},"
                    + "{\"key\":\"D\",\"name\":\"差\",\"sort\":2}"
                    + "],\"distScope\":\"1\",\"gradeTree\":[{\"type\":\"score\",\"children\":["
                    + "{\"range\":[null,80],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"D\"}},"
                    + "{\"range\":[80,null],\"node\":{\"type\":\"leaf\",\"gradeKey\":\"A\"}}"
                    + "]}],\"rounding\":{\"quota\":\"HALF_UP\"},\"smallSample\":null}";

    @BeforeEach
    void setUp() {
        projects.clear();
        groups.clear();
        units.clear();
        gitems.clear();
        indicators.clear();
        ivalues.clear();
        raterGroups.clear();

        doAnswer(inv -> {
            org.farm2.tools.db.commons.FarmUUID.to(inv.getArgument(0), "id");
            PerfProject p = inv.getArgument(0);
            projects.put(p.getId(), p);
            return null;
        }).when(perfProjectDao).insert(any());
        when(perfProjectDao.findById(anyString())).thenAnswer(inv -> projects.get(inv.getArgument(0)));
        when(perfProjectDao.findByProkey(anyString())).thenAnswer(inv -> projects.values().stream()
                .filter(p -> inv.getArgument(0).equals(p.getProkey())).findFirst().orElse(null));
        when(perfProjectDao.countEnabledPositions(anyList())).thenAnswer(inv -> inv.getArgument(0, List.class).size());

        doAnswer(inv -> {
            org.farm2.tools.db.commons.FarmUUID.to(inv.getArgument(0), "id");
            PerfGroup g = inv.getArgument(0);
            groups.put(g.getId(), g);
            return null;
        }).when(perfGroupDao).insert(any());
        when(perfGroupDao.findById(anyString())).thenAnswer(inv -> groups.get(inv.getArgument(0)));
        when(perfGroupDao.findByProjectAndGrpKey(anyString(), anyString())).thenAnswer(inv -> groups.values().stream()
                .filter(g -> inv.getArgument(0).equals(g.getProjectid())
                        && inv.getArgument(1).equals(g.getGrpkey()))
                .findFirst().orElse(null));
        when(perfGroupDao.findByParentid(anyString())).thenAnswer(inv -> groups.values().stream()
                .filter(g -> inv.getArgument(0).equals(g.getParentid()))
                .sorted(Comparator.comparing(PerfGroup::getSortcode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList());
        when(perfGroupDao.findAllByProject(anyString())).thenAnswer(inv -> groups.values().stream()
                .filter(g -> inv.getArgument(0).equals(g.getProjectid())).toList());
        when(perfGroupDao.countChildren(anyString())).thenAnswer(inv -> (int) groups.values().stream()
                .filter(g -> inv.getArgument(0).equals(g.getParentid())).count());

        doAnswer(inv -> {
            org.farm2.tools.db.commons.FarmUUID.to(inv.getArgument(0), "id");
            PerfEunit u = inv.getArgument(0);
            units.put(u.getId(), u);
            return null;
        }).when(perfEunitDao).insert(any());
        when(perfEunitDao.findById(anyString())).thenAnswer(inv -> units.get(inv.getArgument(0)));
        when(perfEunitDao.findByProjectAndUnitKey(anyString(), anyString())).thenAnswer(inv -> units.values().stream()
                .filter(u -> inv.getArgument(0).equals(u.getProjectid())
                        && inv.getArgument(1).equals(u.getUnitkey()))
                .findFirst().orElse(null));
        when(perfEunitDao.findByGroup(anyString())).thenAnswer(inv -> units.values().stream()
                .filter(u -> inv.getArgument(0).equals(u.getGroupid()))
                .sorted(Comparator.comparing(PerfEunit::getSortcode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList());
        when(perfEunitDao.findAllByProject(anyString())).thenAnswer(inv -> units.values().stream()
                .filter(u -> inv.getArgument(0).equals(u.getProjectid())).toList());

        //360 评价人组内存表（6 型单元引用勾稽/校验器加载）
        when(perfRaterGroupDao.findById(anyString())).thenAnswer(inv -> raterGroups.get(inv.getArgument(0)));
        when(perfRaterGroupDao.findByProject(anyString())).thenAnswer(inv -> raterGroups.values().stream()
                .filter(rg -> inv.getArgument(0).equals(rg.getProjectid()))
                .sorted(Comparator.comparing(PerfRaterGroup::getSortcode,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList());

        doAnswer(inv -> {
            org.farm2.tools.db.commons.FarmUUID.to(inv.getArgument(0), "id");
            PerfGitem gi = inv.getArgument(0);
            gitems.put(gi.getId(), gi);
            return null;
        }).when(perfGitemDao).insert(any());
        when(perfGitemDao.findByGroupAndInd(anyString(), anyString())).thenAnswer(inv -> gitems.values().stream()
                .filter(gi -> inv.getArgument(0).equals(gi.getGroupid())
                        && inv.getArgument(1).equals(gi.getIndid()))
                .findFirst().orElse(null));
        when(perfGitemDao.findByGroup(anyString())).thenAnswer(inv -> gitems.values().stream()
                .filter(gi -> inv.getArgument(0).equals(gi.getGroupid()))
                .sorted(Comparator.comparing(PerfGitem::getSortcode, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList());
        when(perfGitemDao.findAllByProject(anyString())).thenAnswer(inv -> gitems.values().stream()
                .filter(gi -> inv.getArgument(0).equals(gi.getProjectid())).toList());

        when(perfIndicatorDao.findById(anyString())).thenAnswer(inv -> indicators.get(inv.getArgument(0)));
        when(perfIndicatorDao.findByIds(anyList())).thenAnswer(inv -> {
            List<String> ids = inv.getArgument(0);
            return indicators.values().stream().filter(i -> ids.contains(i.getId())).toList();
        });
        when(perfIvalueDao.findByIndid(anyString())).thenAnswer(inv -> ivalues.values().stream()
                .filter(v -> inv.getArgument(0).equals(v.getIndid())).toList());
        when(perfIvalueDao.findByIndids(anyList())).thenAnswer(inv -> {
            List<String> ids = inv.getArgument(0);
            return ivalues.values().stream().filter(v -> ids.contains(v.getIndid())).toList();
        });
        when(perfGroupRefprojectDao.findAllByProject(anyString())).thenReturn(List.of());
        when(perfGroupRefprojectDao.findRefTargets(anyString())).thenReturn(List.of());
        when(perfRruleDao.findByProject(anyString())).thenReturn(List.of());
    }

    /*--------------------------------- 样板①：销售年度 KPI ---------------------------------*/

    @Test
    void salesYearKpi_zeroErrors() {
        String projectId = createProject("smoke_sales", "销售年度KPI样板", "0", GRADE_OK, "4");
        PerfGroup root = groups.values().stream().filter(g -> "NONE".equals(g.getParentid())).findFirst().orElseThrow();

        //根组→业绩(70)+素质(30) 两评价组
        PerfGroup perf = addEvalGroup(projectId, root.getId(), "g_perf", "业绩考核", new BigDecimal("70"));
        PerfGroup qual = addEvalGroup(projectId, root.getId(), "g_qual", "素质评价", new BigDecimal("30"));

        //业绩组：自评 20%+直属领导 80%
        addUnit(perf.getId(), "u_self", "自评", "1", "NONE", new BigDecimal("20"), "avg");
        addUnit(perf.getId(), "u_mgr", "直属领导评", "2", "NONE", new BigDecimal("80"), "avg");
        //素质组：领导单评
        addUnit(qual.getId(), "u_qmgr", "领导评", "2", "NONE", new BigDecimal("100"), "avg");

        //业绩组 4 个单数字值指标，各 25%，第一个带三级目标值
        String[] kpiInd = {
                prepareNumberIndicator("ind_sales_amt", "ia_amt", "销售额达成", 2),
                prepareNumberIndicator("ind_sales_new", "ia_new", "新客户开发", 0),
                prepareNumberIndicator("ind_sales_back", "ia_back", "回款率", 0),
                prepareNumberIndicator("ind_sales_cost", "ia_cost", "销售费用控制", 0),
        };
        attachGitem(perf.getId(), kpiInd[0], new BigDecimal("25"),
                "{\"score\":{\"base\":60,\"target\":80,\"stretch\":100}}", null, null);
        attachGitem(perf.getId(), kpiInd[1], new BigDecimal("25"), null, null, null);
        attachGitem(perf.getId(), kpiInd[2], new BigDecimal("25"), null, null, null);
        attachGitem(perf.getId(), kpiInd[3], new BigDecimal("25"), null, null, null);

        //素质组：BARS 素养(50)+投诉否决(50)，投诉成立→总分置 0（跨级加减分到根组）
        String barsId = prepareOptionIndicator("ind_bars", "io_bars", "服务行为锚定",
                "[{\"label\":\"1分\",\"value\":\"opt_aaaaaaaa\",\"score\":1},"
                        + "{\"label\":\"2分\",\"value\":\"opt_bbbbbbbb\",\"score\":2},"
                        + "{\"label\":\"3分\",\"value\":\"opt_cccccccc\",\"score\":3},"
                        + "{\"label\":\"4分\",\"value\":\"opt_dddddddd\",\"score\":4},"
                        + "{\"label\":\"5分\",\"value\":\"opt_eeeeeeee\",\"score\":5}]");
        attachGitem(qual.getId(), barsId, new BigDecimal("50"), null, null, null);

        String complaintId = prepareOptionIndicator("ind_complaint", "io_complaint", "重大投诉",
                "[{\"label\":\"投诉成立\",\"value\":\"opt_aaaaaaaa\",\"score\":0},"
                        + "{\"label\":\"无\",\"value\":\"opt_bbbbbbbb\",\"score\":100}]");
        String veto = "{\"trigger\":{\"type\":\"option\",\"valueKey\":\"vc\",\"optValue\":\"opt_aaaaaaaa\"},"
                + "\"action\":{\"scope\":\"" + root.getId() + "\",\"op\":\"setto\",\"value\":0},\"review\":false}";
        attachGitem(qual.getId(), complaintId, new BigDecimal("50"), null, "1", veto);

        PerfValidateReport report = validator.validate(projectId);
        assertZeroErrors(report, "销售年度 KPI 样板");
    }

    /*--------------------------------- 样板②：360 素质（不定档） ---------------------------------*/

    @Test
    void degree360_zeroErrors() {
        String projectId = createProject("smoke_360", "360素质评价样板", "1", null, "3");
        PerfGroup root = groups.values().stream().filter(g -> "NONE".equals(g.getParentid())).findFirst().orElseThrow();

        PerfGroup g360 = addEvalGroup(projectId, root.getId(), "g_360", "管理素质360", new BigDecimal("100"));

        //四评价人单元：上级40（指定人）/平级30（360组匿名）/下级20（360组匿名）/自评10；trimmean 票间聚合
        String peerGroup = addRaterGroup(projectId, "平级互评组", 3, 8);
        String subGroup = addRaterGroup(projectId, "下级评价组", 3, 8);
        addUnit(g360.getId(), "u_boss", "上级评", "5",
                "{\"users\":[\"boss001\",\"boss002\"]}", new BigDecimal("40"),
                "{\"fn\":\"trimmean\",\"n\":1}", "3", "0");
        addUnit(g360.getId(), "u_peer", "平级评", "6",
                "{\"raterGroupId\":\"" + peerGroup + "\",\"name\":\"平级互评组\"}",
                new BigDecimal("30"), "{\"fn\":\"trimmean\",\"n\":1}", "1", "1");
        addUnit(g360.getId(), "u_sub", "下级评", "6",
                "{\"raterGroupId\":\"" + subGroup + "\",\"name\":\"下级评价组\"}",
                new BigDecimal("20"), "{\"fn\":\"trimmean\",\"n\":1}", "1", "1");
        addUnit(g360.getId(), "u_self", "自评", "1", "NONE", new BigDecimal("10"),
                "{\"fn\":\"trimmean\",\"n\":1}", "2", "0");

        //3 个 BARS 五档选项指标，权重 40/30/30
        String i1 = prepareOptionIndicator("ind_360_1", "io_strategy", "战略思维", barsOptions());
        String i2 = prepareOptionIndicator("ind_360_2", "io_coach", "辅导下属", barsOptions());
        String i3 = prepareOptionIndicator("ind_360_3", "io_team", "团队建设", barsOptions());
        attachGitem(g360.getId(), i1, new BigDecimal("40"), null, null, null);
        attachGitem(g360.getId(), i2, new BigDecimal("30"), null, null, null);
        attachGitem(g360.getId(), i3, new BigDecimal("30"), null, null, null);

        //佐证用开放题（文本值，不计分）
        String iOpen = prepareTextIndicator("ind_360_open", "io_open", "最需改进的行为");
        attachGitem(g360.getId(), iOpen, null, null, null, null);

        PerfValidateReport report = validator.validate(projectId);
        assertZeroErrors(report, "360 素质样板");
    }

    /*--------------------------------- 构造助手 ---------------------------------*/

    private void assertZeroErrors(PerfValidateReport report, String label) {
        List<String> lines = new ArrayList<>();
        for (PerfValidateFinding f : report.getErrors()) {
            lines.add(f.getCode() + " " + f.getMessage()
                    + (f.getLoc() == null ? "" : " @" + f.getLoc().getType() + ":" + f.getLoc().getName()));
        }
        assertEquals(0, report.getErrorCount(),
                label + "应零错误，实际:\n" + String.join("\n", lines));
        assertTrue(report.getWarnings().size() >= 0);
    }

    private String createProject(String prokey, String name, String nograde, String gradejson, String cycletype) {
        PerfProjectDto dto = new PerfProjectDto();
        dto.setProkey(prokey);
        dto.setName(name);
        dto.setCycletype(cycletype);
        dto.setNograde(nograde);
        dto.setNeedconfirm("0");
        if ("0".equals(nograde)) {
            dto.setGradejson(gradejson);
        }
        return projectService.insertProject(dto).getId();
    }

    private PerfGroup addEvalGroup(String projectId, String parentId, String key, String name, BigDecimal weight) {
        PerfGroupAddDto add = new PerfGroupAddDto();
        add.setProjectid(projectId);
        add.setParentid(parentId);
        add.setGrpkey(key);
        add.setName(name);
        add.setGrouptype("2");
        PerfGroup g = groupService.addGroup(add);

        PerfGroupEditDto edit = new PerfGroupEditDto();
        edit.setName(name);
        edit.setWeight(weight);
        edit.setMaxscore(new BigDecimal("100"));
        edit.setInitscore(BigDecimal.ZERO);
        edit.setChildaggr("weighted_sum");
        groupService.editGroup(g.getId(), edit);
        return groups.get(g.getId());
    }

    /** 直接构造 360 评价人组入内存表（组保存链路由其自身单测覆盖） */
    private String addRaterGroup(String projectId, String name, Integer minrater, Integer maxrater) {
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId("rg_" + raterGroups.size());
        rg.setState("1");
        rg.setProjectid(projectId);
        rg.setName(name);
        rg.setScopejson("{\"users\":[\"u_dummy\"]}");
        rg.setPickmode("1");
        //360样板：评价人数 N=8、最少有效票 3（候选 8 人全员，下限闸由 Loader 回填验证）
        rg.setRatercount(maxrater);
        rg.setMinrater(minrater);
        rg.setSortcode(raterGroups.size() + 1);
        raterGroups.put(rg.getId(), rg);
        return rg.getId();
    }

    private void addUnit(String groupId, String key, String name, String evaltype, String evalref,
                         BigDecimal weight, String unitaggr) {
        addUnit(groupId, key, name, evaltype, evalref, weight, unitaggr, "2", "0");
    }

    private void addUnit(String groupId, String key, String name, String evaltype, String evalref,
                         BigDecimal weight, String unitaggr, String failsafe, String anonymous) {
        PerfEunitSaveDto dto = new PerfEunitSaveDto();
        dto.setGroupid(groupId);
        dto.setUnitkey(key);
        dto.setName(name);
        dto.setEvaltype(evaltype);
        dto.setEvalref(evalref);
        dto.setFailsafe(failsafe);
        dto.setAnonymous(anonymous);
        dto.setUnitaggr(unitaggr);
        dto.setWeight(weight);
        eunitService.addUnit(dto);
    }

    private String prepareNumberIndicator(String id, String indkey, String name, int scale) {
        PerfIndicator ind = newIndicator(id, indkey, name);
        PerfIvalue v = new PerfIvalue();
        v.setId("iv_" + id);
        v.setState("1");
        v.setIndid(id);
        v.setValuekey("score");
        v.setName("得分");
        v.setValuetype("3");
        v.setScale(scale);
        ivalues.put(v.getId(), v);
        indicators.put(id, ind);
        return id;
    }

    private String prepareOptionIndicator(String id, String indkey, String name, String optionsJson) {
        PerfIndicator ind = newIndicator(id, indkey, name);
        PerfIvalue v = new PerfIvalue();
        v.setId("iv_" + id);
        v.setState("1");
        v.setIndid(id);
        v.setValuekey("vc");
        v.setName("评级");
        v.setValuetype("11");
        v.setScale(2);
        v.setOptions(optionsJson);
        ivalues.put(v.getId(), v);
        indicators.put(id, ind);
        return id;
    }

    private String prepareTextIndicator(String id, String indkey, String name) {
        PerfIndicator ind = newIndicator(id, indkey, name);
        PerfIvalue v = new PerfIvalue();
        v.setId("iv_" + id);
        v.setState("1");
        v.setIndid(id);
        v.setValuekey("text");
        v.setName("开放题");
        v.setValuetype("2");
        v.setScale(0);
        ivalues.put(v.getId(), v);
        indicators.put(id, ind);
        return id;
    }

    private PerfIndicator newIndicator(String id, String indkey, String name) {
        PerfIndicator ind = new PerfIndicator();
        ind.setId(id);
        ind.setState("1");
        ind.setIndkey(indkey);
        ind.setName(name);
        ind.setScoreformula(null);
        return ind;
    }

    private String barsOptions() {
        return "[{\"label\":\"显著不足\",\"value\":\"opt_aaaaaaaa\",\"score\":1},"
                + "{\"label\":\"待提升\",\"value\":\"opt_bbbbbbbb\",\"score\":2},"
                + "{\"label\":\"基本符合\",\"value\":\"opt_cccccccc\",\"score\":3},"
                + "{\"label\":\"良好示范\",\"value\":\"opt_dddddddd\",\"score\":4},"
                + "{\"label\":\"行为标杆\",\"value\":\"opt_eeeeeeee\",\"score\":5}]";
    }

    private void attachGitem(String groupId, String indicatorId, BigDecimal weight,
                             String targetjson, String veto, String vetojson) {
        PerfGitemSaveDto dto = new PerfGitemSaveDto();
        dto.setGroupid(groupId);
        dto.setIndid(indicatorId);
        dto.setWeight(weight);
        dto.setDynamicadd("0");
        dto.setVeto(veto == null ? "0" : veto);
        dto.setVetojson(vetojson);
        dto.setTargetjson(targetjson);
        gitemService.addItem(dto);
    }
}
