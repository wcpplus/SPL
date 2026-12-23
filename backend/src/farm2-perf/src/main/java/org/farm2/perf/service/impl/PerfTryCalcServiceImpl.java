package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.PerfScoreEngine;
import org.farm2.perf.engine.TicketNormalizer;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfRuntimeDataProvider;
import org.farm2.perf.service.PerfTryCalcServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 编辑现场测试·运算装配器（P3-F6a，详设 §2.3/R17+R19）。
 * <ul>
 *   <li>装配=P4 同源三件套：SchemeSnapshotLoader（快照）+TicketNormalizer（票规范化，静默
 *       行为不动）+TdataRuntimeDataProvider（人侧数据）；</li>
 *   <li>偏差告警（结构漂移治理）：trycalc 装配期对测试数据与当前方案逐条中文告警（已删挂接/
 *       值key/单元、值出可评宇宙外、未配置的引用项目）——TicketNormalizer 的 P4 同源静默
 *       行为不受影响，检查点在本类；</li>
 *   <li>完整性预检（R17）：聚合组/根组运算前校验子树叶子组×已建档人全覆盖，缺则中文报错列
 *       明细，force=1 走「强制运算（预演缺值场景）」；叶子组自身运算不设闸；</li>
 *   <li>分段方案（DISTSCOPE=2/3/4）需机构/岗位：档案缺失时中文提示补选（不阻断，本批
 *       segmentKey 恒 ALL）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Service
public class PerfTryCalcServiceImpl implements PerfTryCalcServiceInter {

    @Autowired
    private PerfTdataDao perfTdataDao;
    @Autowired
    private PerfTdataGroupDao perfTdataGroupDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private SchemeSnapshotLoader schemeSnapshotLoader;
    @Autowired
    private TdataTryAssembly assembly;

    private final PerfScoreEngine engine = new PerfScoreEngine();

    @Override
    public Map<String, Object> trycalc(String projectId, String tdataId, String groupId, boolean force) {
        //①套与组的归属校验（防跨项目直调）
        PerfTdata set = perfTdataDao.findById(tdataId);
        if (set == null || "9".equals(set.getState()) || !set.getProjectid().equals(projectId)) {
            throw new RuntimeException("测试数据套不存在或不属于该项目:" + tdataId);
        }
        PerfGroup group = perfGroupDao.findById(groupId);
        if (group == null || "9".equals(group.getState()) || !group.getProjectid().equals(projectId)) {
            throw new RuntimeException("分组不存在或不属于该项目:" + groupId);
        }
        List<PerfTdataGroup> rows = perfTdataGroupDao.findByTdataId(tdataId);

        //②P4 同源装配：Provider（人侧）→Scheme（快照，skipped 物化）→可评宇宙
        TdataRuntimeDataProvider provider = new TdataRuntimeDataProvider(set, rows);
        Scheme scheme = schemeSnapshotLoader.load(projectId, provider.skippedUnitIds());
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);
        //F7-S2：4 型组有效宇宙（通道 ratablejson 合并），供 N20 完整性闸
        Map<String, Map<String, Set<String>>> sharedUniverse =
                schemeSnapshotLoader.buildSharedUniverse(scheme, universe);

        //③偏差告警（装配期检查点；不影响引擎执行，仅黄条提示）
        List<EngineOutput.Warning> drift = assembly.driftWarnings(scheme, universe, rows);

        //④子树与覆盖（聚合卡常显 n/m 的数据源）
        Set<String> subtree = SchemeSnapshotLoader.subtreeGroupIds(scheme, groupId);
        List<Scheme.Group> leaves = assembly.leavesOf(scheme, subtree);
        Map<String, PerfTdataGroup> rowsByGroup = assembly.rowsByGroup(rows);
        int leafWithData = 0;
        for (Scheme.Group leaf : leaves) {
            PerfTdataGroup row = rowsByGroup.get(leaf.getId());
            if (row != null && StringUtils.isNotBlank(row.getDatajson())) {
                leafWithData++;
            }
        }

        //⑤完整性预检（R17）：仅聚合组/根组设闸；force=强制运算逃生门
        boolean aggregate = "1".equals(group.getGrouptype());
        if (aggregate && !force) {
            TdataCompleteness.check(leaves, rowsByGroup, provider.roster());
        }

        //⑥逐人装配+求值（refs.resolvedScores 按人回填共享 Scheme——refs 不进 ensureIndexes 缓存，安全）
        List<Map<String, Object>> persons = new ArrayList<>();
        TicketNormalizer normalizer = new TicketNormalizer(scheme, universe);
        for (EngineInput.Person person : provider.roster()) {
            for (Scheme.RefLine line : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
                line.setResolvedScores(provider.refScoresOf(person.getObjkey())
                        .getOrDefault(line.getProkey(), List.of()));
            }
            TicketNormalizer.Result nr = normalizer.normalize(provider.votesOf(person.getObjkey()));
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
            EngineOutput out = engine.evaluate(input);
            persons.add(assembly.personResult(scheme, subtree, person.getObjkey(), out, nr.dropped()));
        }

        //⑦返回体（字段名对齐 EngineOutput）
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("tdataId", tdataId);
        resp.put("setName", set.getSetname());
        resp.put("groupId", groupId);
        resp.put("groupName", group.getName());
        resp.put("grouptype", group.getGrouptype());
        resp.put("coverage", Map.of("leafTotal", leaves.size(), "leafWithData", leafWithData));
        resp.put("driftWarnings", drift);
        resp.put("persons", persons);
        List<EngineOutput.Warning> notices = new ArrayList<>();
        if (provider.roster().isEmpty()) {
            EngineOutput.Warning w = new EngineOutput.Warning();
            w.setCode("TDATA_NO_PERSON");
            w.setMessage("本套还没有建档任何被评人；请先在绿卡「被评人」中添加（任意标签名即可）");
            notices.add(w);
        }
        resp.put("warnings", notices);
        return resp;
    }

}
