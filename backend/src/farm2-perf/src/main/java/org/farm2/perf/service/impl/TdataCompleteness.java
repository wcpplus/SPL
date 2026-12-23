package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.Scheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 测试数据完整性预检（R17；trycalc 子树版与 trygrade 全项目版共用）：
 * 每个叶子组（评价/引用）必须有本套数据行，且套内已建档每个人必须在每个叶子有票/引用分；
 * 缺则整体中文报错列明细，调用方提供 force 逃生门（预演缺值场景，缺值者逐人 pending）。
 *
 * @author farm2-perf
 */
final class TdataCompleteness {

    private TdataCompleteness() {
    }

    static void check(List<Scheme.Group> leaves, Map<String, PerfTdataGroup> rowsByGroup,
                      List<EngineInput.Person> roster) {
        if (leaves.isEmpty()) {
            throw new RuntimeException("方案下还没有评价组/引用组，先搭建分组并录入测试数据再运算");
        }
        List<String> errors = new ArrayList<>();
        for (Scheme.Group leaf : leaves) {
            PerfTdataGroup row = rowsByGroup.get(leaf.getId());
            if (row == null || org.apache.commons.lang3.StringUtils.isBlank(row.getDatajson())) {
                errors.add("【" + leaf.getName() + "】组还没有测试数据");
            }
        }
        for (EngineInput.Person p : roster) {
            List<String> missing = new ArrayList<>();
            for (Scheme.Group leaf : leaves) {
                PerfTdataGroup row = rowsByGroup.get(leaf.getId());
                if (row == null || org.apache.commons.lang3.StringUtils.isBlank(row.getDatajson())) {
                    continue;//组级缺失已在上面报，不重复计人级
                }
                if (!personHasLeafData(row.getDatajson(), p.getObjkey())) {
                    missing.add("【" + leaf.getName() + "】" + ("3".equals(leaf.getGrouptype())
                            ? "引用分" : "4".equals(leaf.getGrouptype()) ? "共评票" : "评价票"));
                }
            }
            if (!missing.isEmpty()) {
                errors.add(p.getObjkey() + "：缺 " + String.join("、", missing));
            }
        }
        if (!errors.isEmpty()) {
            throw new RuntimeException("测试数据不完整，无法运算：" + String.join("；", errors)
                    + "。可回绿卡补数，或用「强制运算」预演缺值场景（缺值者将标 pending、不进定档分母）");
        }
    }

    /** 某人在某叶子组是否有数据（评价组=有任一票；引用组=refScores 有该人条目） */
    static boolean personHasLeafData(String dataJson, String objkey) {
        try {
            JSONObject obj = JSON.parseObject(dataJson);
            if (obj == null) {
                return false;
            }
            if (obj.containsKey("refScores")) {
                JSONObject refScores = obj.getJSONObject("refScores");
                return refScores != null && refScores.containsKey(objkey);
            }
            //F7-S2 共评票（sharedTickets）与环评票（tickets）同按 objkey 判定
            JSONArray tickets = obj.containsKey("sharedTickets")
                    ? obj.getJSONArray("sharedTickets") : obj.getJSONArray("tickets");
            for (Object o : tickets == null ? List.of() : tickets) {
                if (o instanceof JSONObject t && objkey.equals(t.getString("objkey"))) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}
