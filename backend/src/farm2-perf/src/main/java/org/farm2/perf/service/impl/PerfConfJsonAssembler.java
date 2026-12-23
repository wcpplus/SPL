package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.grade.GradeEnvelope;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * CONFJSON v4 装配器（P4 结构快照 + P5 公示/申诉天数、结果规则与机构分段成员）。
 *
 * <p>委托 {@link SchemeSnapshotLoader#loadCycleScheme} 取结构方案（不改试算 load() 形状），
 * 补项目名称段、360 组段、窗口段和 P5 结果规则段，产出 {@link ConfSnapshot} 九段快照。
 * 挂接 SNAPJSON 复用 gitem 段同形 DTO（最近一次启动留档，历史以各周期 CONFJSON 为准）。
 *
 * @author farm2-perf
 */
@Component
public class PerfConfJsonAssembler {

    private final SchemeSnapshotLoader loader;
    private final PerfProjectDao perfProjectDao;
    private final PerfRaterGroupDao perfRaterGroupDao;
    private final PerfRruleDao perfRruleDao;
    private final LocalOrgDao localOrgDao;

    public PerfConfJsonAssembler(SchemeSnapshotLoader loader,
                                 PerfProjectDao perfProjectDao,
                                 PerfRaterGroupDao perfRaterGroupDao,
                                 PerfRruleDao perfRruleDao,
                                 LocalOrgDao localOrgDao) {
        this.loader = loader;
        this.perfProjectDao = perfProjectDao;
        this.perfRaterGroupDao = perfRaterGroupDao;
        this.perfRruleDao = perfRruleDao;
        this.localOrgDao = localOrgDao;
    }

    /**
     * 装配周期快照。
     *
     * @param projectId 考核项目 ID
     * @param windows   已物化窗口（只应含 WINDJSON 非空的评价组；null 按空列表）
     */
    public ConfSnapshot build(String projectId, List<ConfSnapshot.Window> windows) {
        Scheme scheme = loader.loadCycleScheme(projectId);
        PerfProject project = perfProjectDao.findById(projectId);
        if (project == null) {
            throw new RuntimeException("考核项目不存在:" + projectId);
        }
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setFrozenAt(FarmTimeTool.getTimeDate14());

        ConfSnapshot.Project p = new ConfSnapshot.Project();
        p.setId(project.getId());
        p.setProkey(project.getProkey());
        p.setName(project.getName());
        p.setNoGrade("1".equals(project.getNograde()));
        p.setGradeJson(freezeSegmentOrgs(project.getGradejson()));
        p.setPublishDays(project.getPublishdays());
        p.setAppealDays(project.getAppealdays());
        //F1b 两确认开关随快照冻结；needmgrconfirm 实体 NOT NULL DEFAULT '1'，防御性按 "1" 判真
        p.setNeedConfirm("1".equals(project.getNeedconfirm()));
        p.setNeedMgrConfirm(!"0".equals(project.getNeedmgrconfirm()));
        //R4F：自动安排配置随周期快照冻结，快照版本仍为4，不影响既有公示/校准入口
        p.setInterviewMode(project.getInterviewmode() == null ? "0" : project.getInterviewmode());
        p.setInterviewKey(project.getInterviewkey());
        p.setInterviewName(project.getInterviewname());
        snapshot.setProject(p);

        snapshot.setGroups(scheme.getGroups());
        snapshot.setUnits(scheme.getUnits());
        snapshot.setGitems(scheme.getGitems());
        snapshot.setRefs(scheme.getRefs());
        snapshot.setParamDefs(scheme.getParamDefs());
        snapshot.setRaterGroups(loadRaterGroups(projectId));
        snapshot.setWindows(windows == null ? List.of() : windows);
        snapshot.setRrules(loadResultRules(projectId));
        return snapshot;
    }

    /** 序列化为 CONFJSON 落库字符串 */
    public String toJson(ConfSnapshot snapshot) {
        return JSON.toJSONString(snapshot);
    }

    /**
     * 挂接口径快照（perf_gitem.SNAPJSON）：gitemId → 与 CONFJSON gitems 段同形 JSON。
     * 项目级共享行被多次周期启动覆盖，语义=最近一次启动留档（详设 §5.4）。
     */
    public LinkedHashMap<String, String> gitemSnapshots(ConfSnapshot snapshot) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (Scheme.Gitem gitem : snapshot.getGitems() == null ? List.<Scheme.Gitem>of() : snapshot.getGitems()) {
            out.put(gitem.getId(), JSON.toJSONString(gitem));
        }
        return out;
    }

    /** 保留原等次信封全部字段，只把机构段的权威名称、treecode 与子树成员写回快照。 */
    private String freezeSegmentOrgs(String gradeJson) {
        if (gradeJson == null || gradeJson.isBlank()) {
            return gradeJson;
        }
        GradeEnvelope envelope = GradeTreeParser.parse(gradeJson);
        if (!"2".equals(envelope.getDistScope()) && !"4".equals(envelope.getDistScope())) {
            return gradeJson;
        }
        GradeSegmentOrgExpander.expand(envelope, localOrgDao);
        JSONObject raw = JSON.parseObject(gradeJson);
        raw.put("segmentOrgs", envelope.getSegmentOrgs());
        return raw.toJSONString();
    }

    private List<ConfSnapshot.ResultRule> loadResultRules(String projectId) {
        List<ConfSnapshot.ResultRule> out = new ArrayList<>();
        for (PerfRrule rule : perfRruleDao.findByProject(projectId)) {
            ConfSnapshot.ResultRule shot = new ConfSnapshot.ResultRule();
            shot.setId(rule.getId());
            shot.setGrade(rule.getGrade());
            shot.setTriggerType(rule.getTriggertype());
            shot.setTrigNum(rule.getTrignum());
            shot.setActionType(rule.getActiontype());
            shot.setParasJson(rule.getParasjson());
            shot.setSortCode(rule.getSortcode());
            out.add(shot);
        }
        return out;
    }

    private List<ConfSnapshot.RaterGroup> loadRaterGroups(String projectId) {
        List<ConfSnapshot.RaterGroup> out = new ArrayList<>();
        for (PerfRaterGroup rg : perfRaterGroupDao.findByProject(projectId)) {
            ConfSnapshot.RaterGroup shot = new ConfSnapshot.RaterGroup();
            shot.setId(rg.getId());
            shot.setName(rg.getName());
            shot.setScopeJson(rg.getScopejson());
            shot.setPickMode(rg.getPickmode());
            shot.setRaterCount(rg.getRatercount());
            shot.setMinVotes(rg.getMinrater());
            out.add(shot);
        }
        return out;
    }
}
