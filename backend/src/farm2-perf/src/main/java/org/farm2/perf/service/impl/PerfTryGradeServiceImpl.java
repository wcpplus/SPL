package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.PerfScoreEngine;
import org.farm2.perf.engine.TicketNormalizer;
import org.farm2.perf.engine.grade.PerfGradeEngine;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.grade.GradeBranch;
import org.farm2.perf.engine.model.grade.GradeDef;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.perf.engine.model.grade.GradeNode;
import org.farm2.perf.service.PerfTryGradeServiceInter;
import org.farm2.perf.utils.PerfGradeUtils;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 等次试算装配器（P3-F4，详设 §2.3/§11）。复用 F6a 三件套
 * （SchemeSnapshotLoader/TicketNormalizer/TdataRuntimeDataProvider）：
 * 全员算分→（R17 全项目叶子完整性预检）→分段冻结 R0→{@link PerfGradeEngine} 定档。
 * gradeOverride 草稿先过保存闸再解析，不触库；条件运行期错误由引擎包中文（到人到路径）。
 *
 * @author farm2-perf
 */
@Service
public class PerfTryGradeServiceImpl implements PerfTryGradeServiceInter {

    @Autowired
    private PerfTdataDao perfTdataDao;
    @Autowired
    private PerfTdataGroupDao perfTdataGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private SchemeSnapshotLoader schemeSnapshotLoader;
    @Autowired
    private TdataTryAssembly assembly;
    @Autowired
    private LocalOrgDao localOrgDao;
    @Autowired
    private HrPositionServiceInter hrPositionService;

    private final PerfScoreEngine scoreEngine = new PerfScoreEngine();
    private final PerfGradeEngine gradeEngine = new PerfGradeEngine();

    @Override
    public Map<String, Object> trygrade(String projectId, String tdataId,
                                        String gradeOverride, boolean force) {
        //①套归属校验
        PerfTdata set = perfTdataDao.findById(tdataId);
        if (set == null || "9".equals(set.getState()) || !set.getProjectid().equals(projectId)) {
            throw new RuntimeException("测试数据套不存在或不属于该项目:" + tdataId);
        }
        List<PerfTdataGroup> rows = perfTdataGroupDao.findByTdataId(tdataId);

        //②P4 同源装配
        TdataRuntimeDataProvider provider = new TdataRuntimeDataProvider(set, rows);
        Scheme scheme = schemeSnapshotLoader.load(projectId, provider.skippedUnitIds());
        Map<String, Map<String, java.util.Set<String>>> universe =
                schemeSnapshotLoader.buildUniverse(scheme);
        //F7-S2：4 型组有效宇宙（通道 ratablejson 合并），供 N20 完整性闸
        Map<String, Map<String, java.util.Set<String>>> sharedUniverse =
                schemeSnapshotLoader.buildSharedUniverse(scheme, universe);
        //偏差告警（与 trycalc 同源；根组子树=全项目）
        List<EngineOutput.Warning> drift = assembly.driftWarnings(scheme, universe, rows);
        //根组子树=全项目组集：分数明细视图与 trycalc 根组结果同形
        Scheme.Group root = scheme.getGroups().stream().filter(Scheme::isRootGroup).findFirst()
                .orElseThrow(() -> new RuntimeException("项目缺少根组（总分），结构已损坏"));
        java.util.Set<String> wholeTree = SchemeSnapshotLoader.subtreeGroupIds(scheme, root.getId());

        //③信封：临编覆盖先过保存闸；空=已保存配置（不定档项目拒）
        String normalized;
        if (StringUtils.isNotBlank(gradeOverride)) {
            normalized = PerfGradeUtils.normalize(gradeOverride, "0");
        } else {
            PerfProject project = perfProjectDao.findById(projectId);
            if (project == null || "9".equals(project.getState())) {
                throw new RuntimeException("考核项目不存在:" + projectId);
            }
            if ("1".equals(project.getNograde())) {
                throw new RuntimeException("该项目为不定档项目；请在等次规则窗配置分档树后再运算");
            }
            normalized = PerfGradeUtils.normalize(project.getGradejson(), "0");
        }
        GradeEnvelope envelope = GradeTreeParser.parse(normalized);
        //权威 treecode 重算互斥+展开子树成员（防直调 API/陈旧前端数据；引擎零 DAO 纪律）
        expandSegmentOrgs(envelope);

        //④R17 全项目叶子完整性预检（force=强制运算逃生门）
        List<Scheme.Group> leaves = assembly.leavesOf(scheme, wholeTree);
        Map<String, PerfTdataGroup> rowsByGroup = assembly.rowsByGroup(rows);
        int leafWithData = 0;
        for (Scheme.Group leaf : leaves) {
            PerfTdataGroup row = rowsByGroup.get(leaf.getId());
            if (row != null && StringUtils.isNotBlank(row.getDatajson())) {
                leafWithData++;
            }
        }
        if (!force) {
            TdataCompleteness.check(leaves, rowsByGroup, provider.roster());
        }

        //⑤逐人算分（trycalc 同款：refs 按人回填、共享 Scheme）
        List<RosterGradeContext.Member> members = new ArrayList<>();
        TicketNormalizer normalizer = new TicketNormalizer(scheme, universe);
        for (EngineInput.Person person : provider.roster()) {
            for (Scheme.RefLine line : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
                line.setResolvedScores(provider.refScoresOf(person.getObjkey())
                        .getOrDefault(line.getProkey(), List.of()));
            }
            TicketNormalizer.Result nr = normalizer.normalize(provider.votesOf(person.getObjkey()));
            //F7-S2：共评合成票归一（GradeExprEnv 的 opt_value 消费归一后 Vote）
            List<org.farm2.perf.engine.model.Vote> sharedVotes =
                    new org.farm2.perf.engine.SharedTicketNormalizer(scheme)
                            .normalize(provider.sharedVotesOf(person.getObjkey()));
            EngineInput input = new EngineInput();
            input.setScheme(scheme);
            input.setPerson(person);
            input.setParamValues(provider.paramValues(person.getObjkey()));
            input.setVotes(nr.votes());
            input.setDroppedTickets(nr.dropped());
            input.setSharedTickets(provider.sharedVotesOf(person.getObjkey()));
            input.setSharedUniverse(sharedUniverse);
            input.setEvents(provider.eventsOf(person.getObjkey()));
            input.setTraceEnabled(true);//R47：试算逐节点留痕，供测试抽屉点分数下钻
            EngineOutput out = scoreEngine.evaluate(input);

            RosterGradeContext.Member member = new RosterGradeContext.Member();
            member.setPerson(person);
            member.setVotes(nr.votes());
            member.setSharedVotes(sharedVotes);
            member.setEvents(provider.eventsOf(person.getObjkey()));
            member.setParamValues(provider.paramValues(person.getObjkey()));
            member.setOutput(out);
            members.add(member);
        }

        //⑥定档（分段属性缺失/条件运行期错误在此抛中文）
        RosterGradeContext ctx = new RosterGradeContext();
        ctx.setScheme(scheme);
        ctx.setEnvelope(envelope);
        ctx.setMembers(members);
        gradeEngine.derive(ctx);

        //⑦返回体：trycalc 根组同款分数明细（整树）+偏差/覆盖+定档段（一次请求①~⑨全出）
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("tdataId", tdataId);
        resp.put("setName", set.getSetname());
        resp.put("distScope", envelope.getDistScope());
        //R43：比例名额取整口径回显（台账标注用；缺省四舍五入）
        resp.put("quotaRounding",
                envelope.getQuotaRounding() == null ? "HALF_UP" : envelope.getQuotaRounding());
        resp.put("coverage", Map.of("leafTotal", leaves.size(), "leafWithData", leafWithData));
        resp.put("driftWarnings", drift);
        List<Map<String, Object>> gradeList = new ArrayList<>();
        envelope.getGrades().values().stream()
                .sorted(java.util.Comparator.comparingInt(GradeDef::getSort))
                .forEach(g -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("key", g.getKey());
                    m.put("name", g.getName());
                    m.put("color", g.getColor());
                    gradeList.add(m);
                });
        resp.put("grades", gradeList);
        //R43：分档树实际引用到的档（段台账按档字典列全时区分"0 人"与"规则未引用"）
        resp.put("usedGradeKeys", usedGradeKeys(envelope));
        List<Map<String, Object>> persons = new ArrayList<>();
        for (RosterGradeContext.Member m : members) {
            //分数段=trycalc 根组视图（整树），定档段 merge 进同一 map
            Map<String, Object> v = assembly.personResult(scheme, wholeTree,
                    m.getPerson().getObjkey(), m.getOutput(), null);
            mergeGradeView(v, m);
            persons.add(v);
        }
        resp.put("persons", persons);
        //F6b：实际跑出的段视图（段名解析/R0 人数/入档数/名额台账；TreeMap=段键自然序确定）
        resp.put("segments", segmentViews(envelope, members));
        List<EngineOutput.Warning> notices = new ArrayList<>();
        if (provider.roster().isEmpty()) {
            EngineOutput.Warning w = new EngineOutput.Warning();
            w.setCode("TDATA_NO_PERSON");
            w.setMessage("本套还没有建档任何被评人；请先在测试绿卡「被评人」中添加");
            notices.add(w);
        }
        resp.put("warnings", notices);
        return resp;
    }

    /**
     * 段机构权威化：按 DAO treecode 重算互斥（防直调/陈旧），成员集=子树（含自身）全部机构 ID。
     */
    private void expandSegmentOrgs(GradeEnvelope envelope) {
        GradeSegmentOrgExpander.expand(envelope, localOrgDao);
    }

    /**分档树实际引用到的档 key（递归叶节点；段台账按档字典列全时区分"0 人"与"规则未引用"）*/
    private List<String> usedGradeKeys(GradeEnvelope envelope) {
        Set<String> keys = new LinkedHashSet<>();
        if (envelope.getRoots() != null) {
            for (GradeNode root : envelope.getRoots()) {
                collectGradeKeys(root, keys);
            }
        }
        return new ArrayList<>(keys);
    }

    private void collectGradeKeys(GradeNode node, Set<String> keys) {
        if (node == null) {
            return;
        }
        if (node.isLeaf()) {
            if (node.getGradeKey() != null) {
                keys.add(node.getGradeKey());
            }
            return;
        }
        if (node.getChildren() != null) {
            for (GradeBranch b : node.getChildren()) {
                collectGradeKeys(b.getNode(), keys);
            }
        }
    }

    /**
     * F6b 段视图：按引擎实际跑出的段（R0 人员 output.segmentKey）聚合——
     * key/name（机构名+岗位名 DAO 解析）/rosterSize（R0 冻结人头）/entered（入档数）/
     * quotaRows（排序槽名额台账，段内每人同源取首人即可）。
     * 纯分数线方案 quotaRows 为空数组；配置了但 R0=0 的段不出现（段键 TreeMap 自然序确定）。
     */
    private List<Map<String, Object>> segmentViews(GradeEnvelope envelope,
                                                   List<RosterGradeContext.Member> members) {
        String distScope = envelope.getDistScope();
        Map<String, List<RosterGradeContext.Member>> bySeg = new TreeMap<>();
        for (RosterGradeContext.Member m : members) {
            EngineOutput.GradeResult g = m.getOutput().getGrade();
            if (g == null) {
                continue;
            }
            bySeg.computeIfAbsent(m.getOutput().getSegmentKey(), k -> new ArrayList<>()).add(m);
        }
        Map<String, String> orgNames = new LinkedHashMap<>();
        Map<String, String> postNames = new LinkedHashMap<>();
        List<Map<String, Object>> views = new ArrayList<>();
        for (Map.Entry<String, List<RosterGradeContext.Member>> e : bySeg.entrySet()) {
            List<RosterGradeContext.Member> ms = e.getValue();
            EngineOutput.GradeResult first = ms.get(0).getOutput().getGrade();
            int entered = 0;
            for (RosterGradeContext.Member x : ms) {
                if (x.getOutput().getGrade().getFinalGrade() != null) {
                    entered++;
                }
            }
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("key", e.getKey());
            v.put("name", segmentName(distScope, e.getKey(), envelope, orgNames, postNames));
            v.put("rosterSize", first.getRosterSize());
            v.put("entered", entered);
            v.put("quotaRows", first.getQuotaRows());
            views.add(v);
        }
        return views;
    }

    private String segmentName(String distScope, String key, GradeEnvelope envelope,
                               Map<String, String> orgNames, Map<String, String> postNames) {
        switch (distScope) {
            case "2":
                return orgName(key, envelope, orgNames);
            case "3":
                return postName(key, postNames);
            case "4":
                int bar = key.indexOf('|');
                return orgName(key.substring(0, bar), envelope, orgNames)
                        + " · " + postName(key.substring(bar + 1), postNames);
            default:
                return "全体";
        }
    }

    /**段机构名：信封配置名优先（expandSegmentOrgs 已 DAO 权威化），兜底直查（人挂子树自动上卷段）*/
    private String orgName(String orgId, GradeEnvelope envelope, Map<String, String> cache) {
        return cache.computeIfAbsent(orgId, k -> {
            if (envelope.getSegmentOrgs() != null) {
                for (org.farm2.perf.engine.model.grade.GradeSegmentOrg s : envelope.getSegmentOrgs()) {
                    if (s.getId().equals(k)) {
                        return s.getName();
                    }
                }
            }
            LocalOrg org = localOrgDao.findById(k);
            return org == null || "9".equals(org.getState()) ? k : org.getName();
        });
    }

    private String postName(String postId, Map<String, String> cache) {
        return cache.computeIfAbsent(postId, k -> {
            HrPosition post = hrPositionService.getPositionById(k);
            return post == null || "9".equals(post.getState()) ? k : post.getName();
        });
    }

    /**定档段 merge 进 trycalc 同形 person 视图（非 R0 人补原因位：免考/离职/分段属性）*/
    private void mergeGradeView(Map<String, Object> v, RosterGradeContext.Member m) {
        EngineOutput out = m.getOutput();
        EngineInput.Person p = m.getPerson();
        v.put("exempttype", p.getExempttype());
        v.put("resigned", p.isResigned());
        v.put("orgid", p.getOrgid());
        v.put("postid", p.getPostid());
        EngineOutput.GradeResult g = out.getGrade();
        if (g != null) {
            v.put("segmentKey", out.getSegmentKey());
            v.put("rankNo", g.getRankNo());
            v.put("rosterSize", g.getRosterSize());
            v.put("finalGrade", g.getFinalGrade());
            v.put("gradeByScoreOnly", g.getGradeByScoreOnly());
            v.put("notEntered", g.isNotEntered());
            v.put("notEnteredPath", g.getNotEnteredPath());
            //F6b：timeline 逐人保留；名额台账（quotaRows）是段级视图，统一上收响应 segments
            v.put("timeline", g.getTimeline());
        } else {
            //非 R0（未出分/免考/离职）：不进定档，卡上凭 computable/exempttype/resigned 显影
            v.put("segmentKey", out.getSegmentKey());
            v.put("rankNo", null);
            v.put("rosterSize", null);
            v.put("finalGrade", null);
            v.put("gradeByScoreOnly", null);
            v.put("notEntered", false);
            v.put("notEnteredPath", null);
            v.put("timeline", null);
            v.put("quotaRows", null);
        }
    }
}
