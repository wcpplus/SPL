package org.farm2.perf.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.package_dto.PerfPackageFormat;
import org.farm2.perf.service.impl.PerfProjectPackageService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 纯模板口径综合测试：v1 去环境化后，验证所有环境绑定字段不出现在包内、
 * 项目内引用（组/挂接/单元/参数/加减分/闭包）正确翻译且零 32 位 ID 泄漏。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfProjectPackageFullShapeTest {

    private static final Pattern HEX32 = Pattern.compile("(?<![0-9a-f])[0-9a-f]{32}(?![0-9a-f])");

    private static final String PID = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String G_ROOT = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final String G_EVAL = "cccccccccccccccccccccccccccccccc";
    private static final String GI1 = "dddddddddddddddddddddddddddddddd";
    private static final String IND1 = "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee";
    private static final String RG1 = "ffffffffffffffffffffffffffffffff";
    private static final String REFPID = "44444444444444444444444444444444";
    private static final String ITYPE1 = "55555555555555555555555555555555";
    private static final String TARGET1 = "66666666666666666666666666666666";
    private static final String PTYPE1 = "77777777777777777777777777777777";

    @Mock private PerfProjectDao perfProjectDao;
    @Mock private PerfPtypeDao perfPtypeDao;
    @Mock private PerfGroupDao perfGroupDao;
    @Mock private PerfRaterGroupDao perfRaterGroupDao;
    @Mock private PerfGitemDao perfGitemDao;
    @Mock private PerfEunitDao perfEunitDao;
    @Mock private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock private PerfRruleDao perfRruleDao;
    @Mock private PerfIndicatorDao perfIndicatorDao;
    @Mock private PerfIvalueDao perfIvalueDao;
    @Mock private PerfItypeDao perfItypeDao;
    @Mock private PerfTargetDao perfTargetDao;

    @InjectMocks
    private PerfProjectPackageService service;

    @Test
    void pureTemplatePackageContainsNoEnvironmentBinding() {
        PerfProject project = new PerfProject();
        project.setId(PID);
        project.setState("1");
        project.setProkey("full_shape");
        project.setName("全形状项目");
        project.setCategoryid(PTYPE1);
        project.setCycletype("2");
        project.setNograde("1");
        project.setInterviewmode("0");
        //环境绑定字段全部给值，验证被剥离
        project.setPostscope("{\"orgs\":[{\"id\":\"o100000000000000000000000000001\",\"name\":\"销售部\"}]}");
        when(perfProjectDao.findById(PID)).thenReturn(project);

        PerfProject refProject = new PerfProject();
        refProject.setId(REFPID);
        refProject.setState("1");
        refProject.setProkey("external_pro");
        when(perfProjectDao.findById(REFPID)).thenReturn(refProject);

        PerfGroup root = group(G_ROOT, "NONE", "g001", "总分", "1");
        PerfGroup eval = group(G_EVAL, G_ROOT, "g002", "评价组", "2");
        eval.setParamjson("[{\"key\":\"external_pro\",\"prokey\":\"external_pro\",\"refprojectid\":\""
                + REFPID + "\",\"instaggr\":\"avg\",\"missingpolicy\":\"zero\"}]");
        when(perfGroupDao.findAllByProject(PID)).thenReturn(List.of(root, eval));

        //360 组：候选范围给四维满配，验证 scopejson 不进包
        PerfRaterGroup rg = new PerfRaterGroup();
        rg.setId(RG1);
        rg.setState("1");
        rg.setProjectid(PID);
        rg.setName("互评组");
        rg.setScopejson("{\"posts\":[{\"id\":\"p1\",\"name\":\"岗\"}],\"orgs\":[{\"id\":\"o1\",\"name\":\"部\"}],"
                + "\"roles\":[{\"id\":\"r1\",\"name\":\"角\"}],\"users\":[\"lisi\"]}");
        rg.setPickmode("1");
        rg.setSortcode(1);
        when(perfRaterGroupDao.findByProject(PID)).thenReturn(List.of(rg));

        PerfGitem gi = new PerfGitem();
        gi.setId(GI1);
        gi.setState("1");
        gi.setProjectid(PID);
        gi.setGroupid(G_EVAL);
        gi.setIndid(IND1);
        gi.setVeto("1");
        gi.setVetojson("{\"trigger\":{\"type\":\"option\",\"valueKey\":\"v1\",\"optValue\":\"opt1\"},"
                + "\"action\":{\"scope\":\"" + G_ROOT + "\",\"op\":\"setto\",\"value\":0},\"review\":false}");
        gi.setSortcode(1);
        when(perfGitemDao.findAllByProject(PID)).thenReturn(List.of(gi));

        PerfIndicator ind = new PerfIndicator();
        ind.setId(IND1);
        ind.setState("1");
        ind.setIndkey("i001");
        ind.setName("服务态度");
        ind.setTargetid(TARGET1);
        when(perfIndicatorDao.findById(IND1)).thenReturn(ind);
        when(perfIndicatorDao.findByIndkey("i001")).thenReturn(ind);
        when(perfIndicatorDao.findRelTypeids(IND1)).thenReturn(List.of(ITYPE1));
        PerfIvalue iv = new PerfIvalue();
        iv.setValuekey("v1");
        iv.setName("满意度档");
        iv.setValuetype("11");
        //设计器保存口径：选项型必带 {label,value,score} 选项数组，导出包结构校验据此拦截坏形态
        iv.setOptions("[{\"label\":\"满意\",\"value\":\"opt_abcd1234\",\"score\":100},"
                + "{\"label\":\"不满意\",\"value\":\"opt_wxyz5678\",\"score\":0}]");
        iv.setSortcode(1);
        when(perfIvalueDao.findByIndid(IND1)).thenReturn(List.of(iv));

        PerfItype itype = new PerfItype();
        itype.setId(ITYPE1);
        itype.setState("1");
        itype.setParentid("NONE");
        itype.setName("服务类");
        when(perfItypeDao.findAllEnabled()).thenReturn(List.of(itype));
        PerfTarget target = new PerfTarget();
        target.setId(TARGET1);
        target.setState("1");
        target.setParentid("NONE");
        target.setName("客户满意战略");
        when(perfTargetDao.findAllForMap()).thenReturn(List.of(target));
        PerfPtype ptype = new PerfPtype();
        ptype.setId(PTYPE1);
        ptype.setState("1");
        ptype.setParentid("NONE");
        ptype.setName("常规考核");
        when(perfPtypeDao.findAllEnabled()).thenReturn(List.of(ptype));

        //白名单三型
        when(perfEunitDao.findAllByProject(PID)).thenReturn(List.of(
                unit("u1", "u001", "1", "NONE"),
                unit("u2", "u002", "2", "NONE"),
                unit("u3", "u003", "6",
                        "{\"raterGroupId\":\"" + RG1 + "\",\"name\":\"互评组\"}")));

        PerfGroupRefproject refLine = new PerfGroupRefproject();
        refLine.setId("refline00000000000000000000000001");
        refLine.setState("1");
        refLine.setProjectid(PID);
        refLine.setGroupid(G_EVAL);
        refLine.setRefprojectid(REFPID);
        refLine.setInstaggr("avg");
        refLine.setMissingpolicy("skip");
        refLine.setSortcode(1);
        when(perfGroupRefprojectDao.findAllByProject(PID)).thenReturn(List.of(refLine));

        PerfRrule rule = new PerfRrule();
        rule.setId("rule0000000000000000000000000001");
        rule.setState("1");
        rule.setProjectid(PID);
        rule.setGrade("A");
        rule.setTriggertype("1");
        rule.setActiontype("SYSTEM.NOTIFY");
        rule.setSortcode(1);
        when(perfRruleDao.findByProject(PID)).thenReturn(List.of(rule));

        Map<String, Object> pkg = service.assemble(PID);
        String serialized = JSON.toJSONString(pkg);

        //1) 零库 ID 泄漏
        assertFalse(HEX32.matcher(serialized).find(), "方案包残留库内 ID:" + serialized);
        //2) 环境绑定段与字段不存在
        assertFalse(pkg.containsKey("externalRefs"));
        assertFalse(serialized.contains("scopejson") || serialized.contains("postscope"));
        Map<String, Object> pj = (Map<String, Object>) pkg.get(PerfPackageFormat.PROJECT);
        assertNull(pj.get("postscope"));
        List<Map<String, Object>> rgs = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.RATER_GROUPS);
        assertFalse(rgs.get(0).containsKey("scopejson"));
        //3) 项目内引用正确翻译
        JSONObject veto = JSON.parseObject((String) ((Map<?, ?>) ((List<?>) pkg.get(PerfPackageFormat.GITEMS)).get(0))
                .get("vetojson"));
        assertEquals("g001", veto.getJSONObject("action").getString("scope"));
        List<Map<String, Object>> units = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.UNITS);
        Map<String, Object> u6 = units.stream().filter(u -> "u003".equals(u.get("unitkey"))).findFirst().orElseThrow();
        assertEquals("互评组", JSON.parseObject((String) u6.get("evalref")).getString("raterGroupName"));
        assertEquals("external_pro",
                ((List<Map<String, Object>>) pkg.get(PerfPackageFormat.REF_LINES)).get(0).get("refProkey"));
        //4) 指标分类/目标名称路径与项目分类保留（绩效自有树，非 HR 数据）
        List<Map<String, Object>> indicators = (List<Map<String, Object>>) pkg.get(PerfPackageFormat.INDICATORS);
        assertEquals("客户满意战略", indicators.get(0).get("targetPath"));
        assertEquals(List.of("服务类"), indicators.get(0).get("itypePaths"));
        assertEquals("常规考核", pkg.get(PerfPackageFormat.PTYPE_PATH));
        //5) 无警告（未配面谈人、无分段机构、被引项目存在）
        Map<String, Object> diag = (Map<String, Object>) pkg.get(PerfPackageFormat.DIAGNOSTICS);
        assertTrue(((List<?>) diag.get("warnings")).isEmpty());
    }

    private PerfGroup group(String id, String parent, String grpkey, String name, String type) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setState("1");
        g.setProjectid(PID);
        g.setParentid(parent);
        g.setTreecode(id);
        g.setGrpkey(grpkey);
        g.setName(name);
        g.setGrouptype(type);
        g.setInitscore(java.math.BigDecimal.ZERO);
        g.setChildaggr("weighted_sum");
        g.setSortcode(1);
        return g;
    }

    private PerfEunit unit(String id, String unitkey, String evaltype, String evalref) {
        PerfEunit u = new PerfEunit();
        u.setId(id);
        u.setState("1");
        u.setProjectid(PID);
        u.setGroupid(G_EVAL);
        u.setUnitkey(unitkey);
        u.setName("单元" + unitkey);
        u.setEvaltype(evaltype);
        u.setEvalref(evalref);
        u.setFailsafe("1");
        u.setUnitaggr("avg");
        u.setItemagg("weighted_sum");
        u.setAnonymous("0");
        u.setSortcode(1);
        return u;
    }
}
