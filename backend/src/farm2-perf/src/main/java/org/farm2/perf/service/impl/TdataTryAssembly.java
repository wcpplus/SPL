package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 试算装配共享件（F4 抽出）：trycalc（组级算分）与 trygrade（全员算分+定档）
 * 同源产出偏差告警、叶子清单、逐人分数明细视图（字段名对齐 EngineOutput）。
 * 根组场景 subtree=全项目组集，故 trygrade 的分数段与 trycalc 根组结果同形。
 *
 * @author farm2-perf
 */
@Component
public class TdataTryAssembly {

    /*--------------------------------- 叶子/行 ---------------------------------*/

    /** 子树叶子组（环评组/共评组/引用组；按构造恒为叶子） */
    public List<Scheme.Group> leavesOf(Scheme scheme, Set<String> subtree) {
        List<Scheme.Group> leaves = new ArrayList<>();
        for (Scheme.Group g : scheme.getGroups()) {
            if (subtree.contains(g.getId()) && ("2".equals(g.getGrouptype())
                    || "3".equals(g.getGrouptype()) || "4".equals(g.getGrouptype()))) {
                leaves.add(g);
            }
        }
        return leaves;
    }

    public Map<String, PerfTdataGroup> rowsByGroup(List<PerfTdataGroup> rows) {
        Map<String, PerfTdataGroup> map = new LinkedHashMap<>();
        for (PerfTdataGroup row : rows) {
            map.put(row.getGroupid(), row);
        }
        return map;
    }

    /*--------------------------------- 逐人结果 ---------------------------------*/

    /** EngineOutput →子树过滤后的可序列化结果（字段名对齐：groupTotals/unitScores/itemScores/ticketScores…） */
    public Map<String, Object> personResult(Scheme scheme, Set<String> subtree, String objkey,
                                            EngineOutput out, List<EngineInput.DroppedTicket> dropped) {
        //grpkey→groupId 反查（groupTotals 键=grpkey；itemScores 键=groupId）
        Map<String, String> grpkeyToId = new LinkedHashMap<>();
        for (Scheme.Group g : scheme.getGroups()) {
            grpkeyToId.put(g.getGrpkey(), g.getId());
        }
        Map<String, Object> pm = new LinkedHashMap<>();
        pm.put("objkey", objkey);
        pm.put("computable", out.isComputable());
        pm.put("pendingReason", out.getPendingReason());
        Map<String, Object> groupTotals = new LinkedHashMap<>();
        if (out.getGroupTotals() != null) {
            for (Map.Entry<String, EngineOutput.GroupScore> e : out.getGroupTotals().entrySet()) {
                String gid = grpkeyToId.get(e.getKey());
                if (gid != null && subtree.contains(gid)) {
                    groupTotals.put(e.getKey(), e.getValue());
                }
            }
        }
        pm.put("groupTotals", groupTotals);
        Map<String, Object> unitScores = new LinkedHashMap<>();
        if (out.getUnitScores() != null) {
            for (Map.Entry<String, EngineOutput.UnitScore> e : out.getUnitScores().entrySet()) {
                //键=grpkey.unitkey
                int dot = e.getKey().lastIndexOf('.');
                String gk = dot > 0 ? e.getKey().substring(0, dot) : e.getKey();
                String gid = grpkeyToId.get(gk);
                if (gid != null && subtree.contains(gid)) {
                    unitScores.put(e.getKey(), e.getValue());
                }
            }
        }
        pm.put("unitScores", unitScores);
        //R47：算分留痕按子树过滤（组留痕看 groupId；票/单元/指标留痕看 unitId 是否属于子树单元）
        Set<String> subtreeUnitIds = new java.util.HashSet<>();
        for (Scheme.Unit u : scheme.getUnits() == null ? List.<Scheme.Unit>of() : scheme.getUnits()) {
            if (subtree.contains(u.getGroupId())) {
                subtreeUnitIds.add(u.getId());
            }
        }
        List<org.farm2.perf.engine.model.CalcTrace> traces = new ArrayList<>();
        if (out.getTraces() != null) {
            for (org.farm2.perf.engine.model.CalcTrace t : out.getTraces()) {
                if ("group".equals(t.getStage())) {
                    if (t.getGroupId() != null && subtree.contains(t.getGroupId())) {
                        traces.add(t);
                    }
                } else if (t.getUnitId() != null && subtreeUnitIds.contains(t.getUnitId())) {
                    traces.add(t);
                } else if ("NONE".equals(t.getUnitId())
                        && t.getGroupId() != null && subtree.contains(t.getGroupId())) {
                    //F7-S2 共评留痕（unitId=NONE，引擎已补 groupId）按组归属
                    traces.add(t);
                }
            }
        }
        pm.put("traces", traces);
        List<EngineOutput.ItemScoreDetail> itemScores = new ArrayList<>();
        if (out.getItemScores() != null) {
            for (EngineOutput.ItemScoreDetail d : out.getItemScores()) {
                if (subtree.contains(d.getGroupId())) {
                    itemScores.add(d);
                }
            }
        }
        pm.put("itemScores", itemScores);
        List<EngineOutput.TicketScoreDetail> ticketScores = new ArrayList<>();
        if (out.getTicketScores() != null) {
            for (EngineOutput.TicketScoreDetail d : out.getTicketScores()) {
                if (subtreeUnitIds.contains(d.getUnitId())) {
                    ticketScores.add(d);
                }
            }
        }
        pm.put("ticketScores", ticketScores);
        pm.put("totalScore", out.getTotalScore());
        List<EngineOutput.VetoFlag> upstream = new ArrayList<>();
        pm.put("vetoFlags", filterVetoFlags(scheme, subtree, grpkeyToId, out.getVetoFlags(), upstream));
        //作用到上级组（祖先链，如根组总分）的规则：本卡看不到分数变化，给前端显影指引
        pm.put("upstreamVetoFlags", upstream);
        //精准诊断（R23）：指标项分算出来了但样本分缺失→几乎必是该评价组指标权重未配（加权分母为0）
        List<EngineOutput.Warning> warnings = new ArrayList<>(out.getWarnings());
        weightMissingHints(scheme, subtree, itemScores, ticketScores, warnings);
        pm.put("warnings", warnings);
        pm.put("droppedTickets", dropped);
        return pm;
    }

    /**
     * VETO 命中按子树过滤（与 groupTotals/itemScores 同口径）：执行类（含 pending 未执行）
     * 只保留作用组在当前子树内的——作用在祖先组（如根组总分）的规则不在评价组卡显影，
     * 避免"账本说置 0、卡上却看不到 0"的错位（结果在根组卡看）；review 纯打标无作用域，
     * 按规则所在挂接组归属。
     */
    private List<EngineOutput.VetoFlag> filterVetoFlags(
            Scheme scheme, Set<String> subtree, Map<String, String> grpkeyToId,
            List<EngineOutput.VetoFlag> flags, List<EngineOutput.VetoFlag> upstreamSink) {
        if (flags == null || flags.isEmpty()) {
            return List.of();
        }
        List<EngineOutput.VetoFlag> kept = new ArrayList<>();
        for (EngineOutput.VetoFlag f : flags) {
            if (f.getScopeGrpkey() != null) {
                String gid = grpkeyToId.get(f.getScopeGrpkey());
                if (gid != null && subtree.contains(gid)) {
                    kept.add(f);
                } else if (gid != null) {
                    //作用组不在本子树=作用在祖先组（scope 只能选祖先链）：本卡分数不变
                    upstreamSink.add(f);
                }
            } else {
                Scheme.Gitem gi = scheme.gitemById.get(f.getGitemId());
                if (gi != null && subtree.contains(gi.getGroupId())) {
                    kept.add(f);
                }
            }
        }
        return kept;
    }

    /**
     * 权重缺失诊断：某评价组存在非空指标项分、但子树内没有任何样本分产出，
     * 且该组确有挂接指标权重为 null → 提示"配权重"，避免笼统的"无有效样本"误导（样本其实已录）。
     */
    private void weightMissingHints(Scheme scheme, Set<String> subtree,
                                    List<EngineOutput.ItemScoreDetail> itemScores,
                                    List<EngineOutput.TicketScoreDetail> ticketScores,
                                    List<EngineOutput.Warning> warnings) {
        if (!itemScores.isEmpty() && !ticketScores.isEmpty()) {
            return;
        }
        Set<String> hintedGroups = new java.util.LinkedHashSet<>();
        for (EngineOutput.ItemScoreDetail d : itemScores) {
            if (d.getScore() == null || hintedGroups.contains(d.getGroupId())) {
                continue;
            }
            Scheme.Gitem gi = scheme.gitemById.get(d.getGitemId());
            //F7-S2 共评组本就不产样本票分（ticketScores 恒空），不适用此诊断
            Scheme.Group owner = gi == null ? null : scheme.groupById.get(gi.getGroupId());
            if (owner != null && "4".equals(owner.getGrouptype())) {
                continue;
            }
            if (gi != null && subtree.contains(gi.getGroupId()) && gi.getWeight() == null) {
                Scheme.Group grp = scheme.groupById.get(gi.getGroupId());
                hintedGroups.add(gi.getGroupId());
                EngineOutput.Warning w = new EngineOutput.Warning();
                w.setCode("WEIGHT_MISSING");
                w.setMessage("「" + (grp == null ? gi.getGroupId() : grp.getName()) + "」的指标项权重未配，"
                        + "样本分无法按权重合成（显示无有效样本）；请在指标项卡配置权重后重算");
                warnings.add(w);
            }
        }
    }

    /*--------------------------------- 偏差告警 ---------------------------------*/

    /**
     * 偏差告警（结构漂移治理）：trycalc/trygrade 装配期逐条中文告警，同文案合并计数。
     * 检查面：已删挂接/值key/单元、值出可评宇宙外（将被剔除）、单元不评该挂接、
     * 引用分行 prokey 未配置、skippedUnitIds 悬空。TicketNormalizer 本身不动。
     */
    public List<EngineOutput.Warning> driftWarnings(Scheme scheme,
                                                    Map<String, Map<String, Set<String>>> universe,
                                                    List<PerfTdataGroup> rows) {
        Map<String, Integer> merged = new LinkedHashMap<>();
        for (PerfTdataGroup row : rows) {
            Scheme.Group group = scheme.groupById == null ? null : scheme.groupById.get(row.getGroupid());
            if (group == null) {
                merged.merge("存在属于已删除分组的测试数据行（groupId=" + row.getGroupid() + "）", 1, Integer::sum);
                continue;
            }
            if (StringUtils.isBlank(row.getDatajson())) {
                continue;
            }
            JSONObject obj;
            try {
                obj = JSON.parseObject(row.getDatajson());
            } catch (Exception e) {
                merged.merge("【" + group.getName() + "】的测试数据不是合法 JSON（按空数据处理）", 1, Integer::sum);
                continue;
            }
            if (obj == null) {
                continue;
            }
            Set<String> unitIds = new java.util.LinkedHashSet<>();
            Map<String, String> unitNames = new LinkedHashMap<>();
            for (Scheme.Unit u : scheme.unitsByGroup.getOrDefault(group.getId(), List.of())) {
                unitIds.add(u.getId());
                unitNames.put(u.getId(), u.getName());
            }
            Map<String, Scheme.Gitem> gitems = new LinkedHashMap<>();
            for (Scheme.Gitem gi : scheme.gitemsByGroup.getOrDefault(group.getId(), List.of())) {
                gitems.put(gi.getId(), gi);
            }
            //引用组：prokey 对齐
            if ("3".equals(group.getGrouptype())) {
                Set<String> lineKeys = new java.util.LinkedHashSet<>();
                for (Scheme.RefLine r : scheme.getRefs() == null ? List.<Scheme.RefLine>of() : scheme.getRefs()) {
                    if (r.getGroupId().equals(group.getId())) {
                        lineKeys.add(r.getProkey());
                    }
                }
                JSONObject refScores = obj.getJSONObject("refScores");
                for (String objkey : refScores == null ? Set.<String>of() : refScores.keySet()) {
                    JSONObject lines = refScores.getJSONObject(objkey);
                    for (String prokey : lines == null ? Set.<String>of() : lines.keySet()) {
                        if (!lineKeys.contains(prokey)) {
                            merged.merge("【" + group.getName() + "】" + objkey + " 的引用分指向未配置的引用项目（"
                                    + prokey + "）", 1, Integer::sum);
                        }
                    }
                }
                continue;
            }
            //F7-S2 共评组：结构漂移检查（无单元维度；可写宇宙外的值由 N20 完整性闸承接）
            if ("4".equals(group.getGrouptype())) {
                JSONArray sharedTickets = obj.getJSONArray("sharedTickets");
                for (Object o : sharedTickets == null ? List.of() : sharedTickets) {
                    if (!(o instanceof JSONObject t)) {
                        continue;
                    }
                    String objkey = StringUtils.trimToEmpty(t.getString("objkey"));
                    JSONArray items = t.getJSONArray("items");
                    for (Object io : items == null ? List.of() : items) {
                        if (!(io instanceof JSONObject it)) {
                            continue;
                        }
                        String gitemId = StringUtils.trimToEmpty(it.getString("gitemId"));
                        Scheme.Gitem gitem = gitems.get(gitemId);
                        if (gitem == null) {
                            merged.merge("【" + group.getName() + "】" + objkey
                                    + " 的共评票引用了已删除的挂接指标（" + gitemId + "）", 1, Integer::sum);
                            continue;
                        }
                        Set<String> valueKeys = new java.util.LinkedHashSet<>();
                        for (Scheme.ValueDef v : gitem.getValues() == null
                                ? List.<Scheme.ValueDef>of() : gitem.getValues()) {
                            valueKeys.add(v.getValuekey());
                        }
                        JSONArray rowsArr = it.getJSONArray("rows");
                        for (Object ro : rowsArr == null ? List.of() : rowsArr) {
                            if (!(ro instanceof JSONObject rowObj)) {
                                continue;
                            }
                            JSONObject vals = rowObj.getJSONObject("values");
                            for (String vk : vals == null ? Set.<String>of() : vals.keySet()) {
                                if (!valueKeys.contains(vk)) {
                                    merged.merge("【" + group.getName() + "】" + objkey + " 的共评票含有已删除的值项（"
                                            + gitem.getIndname() + " / " + vk + "）", 1, Integer::sum);
                                }
                            }
                        }
                    }
                }
                continue;
            }
            //评价组
            JSONArray skippedArr = obj.getJSONArray("skippedUnitIds");
            for (Object s : skippedArr == null ? List.of() : skippedArr) {
                if (!unitIds.contains(String.valueOf(s))) {
                    merged.merge("【" + group.getName() + "】的废弃单元 " + s + " 不存在（可能已删除）", 1, Integer::sum);
                }
            }
            JSONArray tickets = obj.getJSONArray("tickets");
            for (Object o : tickets == null ? List.of() : tickets) {
                if (!(o instanceof JSONObject t)) {
                    continue;
                }
                String objkey = StringUtils.trimToEmpty(t.getString("objkey"));
                String unitId = StringUtils.trimToEmpty(t.getString("unitId"));
                String unitLabel = unitNames.getOrDefault(unitId, unitId);
                if (!unitIds.contains(unitId)) {
                    merged.merge("【" + group.getName() + "】" + objkey + " 的票引用了不存在的评价单元（"
                            + unitId + "）", 1, Integer::sum);
                    continue;
                }
                Map<String, Set<String>> unitUni = universe.getOrDefault(unitId, Map.of());
                JSONArray items = t.getJSONArray("items");
                for (Object io : items == null ? List.of() : items) {
                    if (!(io instanceof JSONObject it)) {
                        continue;
                    }
                    String gitemId = StringUtils.trimToEmpty(it.getString("gitemId"));
                    Scheme.Gitem gitem = gitems.get(gitemId);
                    if (gitem == null) {
                        merged.merge("【" + group.getName() + "】" + objkey + " 的票引用了已删除的挂接指标（"
                                + gitemId + "）", 1, Integer::sum);
                        continue;
                    }
                    Set<String> allowed = unitUni.get(gitemId);
                    if (allowed != null && allowed.isEmpty()) {
                        merged.merge("【" + group.getName() + "】单元「" + unitLabel + "」不评指标「"
                                + gitem.getIndname() + "」，" + objkey + " 票内该指标值将被忽略", 1, Integer::sum);
                    }
                    Set<String> valueKeys = new java.util.LinkedHashSet<>();
                    for (Scheme.ValueDef v : gitem.getValues() == null ? List.<Scheme.ValueDef>of() : gitem.getValues()) {
                        valueKeys.add(v.getValuekey());
                    }
                    JSONArray rowsArr = it.getJSONArray("rows");
                    for (Object ro : rowsArr == null ? List.of() : rowsArr) {
                        if (!(ro instanceof JSONObject rowObj)) {
                            continue;
                        }
                        JSONObject vals = rowObj.getJSONObject("values");
                        for (String vk : vals == null ? Set.<String>of() : vals.keySet()) {
                            if (!valueKeys.contains(vk)) {
                                merged.merge("【" + group.getName() + "】" + objkey + " 的票含有已删除的值项（"
                                        + gitem.getIndname() + " / " + vk + "）", 1, Integer::sum);
                            } else if (allowed != null && !allowed.contains(vk)) {
                                merged.merge("【" + group.getName() + "】" + objkey + " 票内值「" + vk
                                        + "」不在单元「" + unitLabel + "」对指标「" + gitem.getIndname()
                                        + "」的可评范围内（将被剔除）", 1, Integer::sum);
                            }
                        }
                    }
                }
            }
        }
        List<EngineOutput.Warning> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : merged.entrySet()) {
            EngineOutput.Warning w = new EngineOutput.Warning();
            w.setCode("TDATA_DRIFT");
            w.setMessage(e.getValue() > 1 ? e.getKey() + "（共 " + e.getValue() + " 处）" : e.getKey());
            out.add(w);
        }
        return out;
    }

    /** 某人在某叶子组是否有数据（评价组=有任一票；引用组=refScores 有该人条目） */
    public boolean personHasLeafData(String dataJson, String objkey) {
        return TdataCompleteness.personHasLeafData(dataJson, objkey);
    }
}
