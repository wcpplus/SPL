package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * 方案包引用翻译器（导出 v1 纯模板口径）：把配置 JSON 内嵌的库内 32 位 ID 翻译为跨库业务键。
 * <p>
 * v1 定稿去环境化：考核范围/360 组候选范围/分段机构/面谈指定人整体不导出，
 * 评价单元仅支持本人(1)/直属上级(2)/360 评价组(6) 三型，故本类不再处理 HR 跨域引用，
 * 只保留项目内引用翻译：6 型组 ID→组名、7 型/共填/回显的挂接 ID→INDKEY、
 * 加减分作用域组 ID→grpkey、引用参数的项目 ID→PROKEY。
 * 克隆（ID→ID）/导出（ID→业务键）/将来导入（业务键→ID）共用同一份引用位置认知。
 *
 * @author farm2-perf
 */
public final class PerfPackageRefTranslator {

    private static final String NONE = "NONE";

    private PerfPackageRefTranslator() {
    }

    /*--------------------------------- 单元 EVALREF（仅 1/2/6 型可入包） ---------------------------------*/

    /**
     * 白名单三型翻译：1/2=NONE 原样；6 型 raterGroupId→组名锚。
     * 3/4/5/7 型在装配器入口已硬阻断，到此若出现非白名单类型直接报错（防御纵深）。
     */
    public static String rewriteEvalRef(String evaltype, String raw,
                                        Function<String, String> raterGroupName,
                                        Function<String, String> gitemIndkey) {
        if (StringUtils.isBlank(raw) || NONE.equals(raw.trim())) {
            return raw;
        }
        JSONObject o = parseObject(raw, "评价人引用配置");
        switch (evaltype) {
            case "1", "2" -> {
                return NONE;
            }
            case "6" -> {
                String oldGroupId = o.getString("raterGroupId");
                String groupName = oldGroupId == null ? null : raterGroupName.apply(oldGroupId);
                JSONObject out = new JSONObject(new LinkedHashMap<>());
                out.put("raterGroupName", groupName);
                if (groupName == null) {
                    throw new RuntimeException("360 评价人组在项目内不存在（ID:" + oldGroupId + "），源数据可能已损坏");
                }
                if (o.getString("name") != null) {
                    out.put("name", o.getString("name"));
                }
                return JSON.toJSONString(out);
            }
            default -> throw new RuntimeException(
                    "方案包 v1 仅支持本人/直属上级/360 评价组三类评价单元，遇到类型 " + evaltype + " 应在装配入口阻断");
        }
    }

    /*--------------------------------- 挂接键 JSON（RATABLEJSON/SHOWVALUEJSON） ---------------------------------*/

    /** 顶层键=挂接行 ID，翻译为 INDKEY（同组内唯一）；值结构原样 */
    public static String rewriteGitemKeyedJson(String raw, Function<String, String> gitemIndkey, String label) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject o = parseObject(raw, label);
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String oldGitemId : o.keySet()) {
            String indkey = gitemIndkey.apply(oldGitemId);
            if (indkey == null) {
                throw new RuntimeException(label + "引用了项目内不存在的挂接指标（ID:" + oldGitemId + "）");
            }
            out.put(indkey, o.get(oldGitemId));
        }
        return JSON.toJSONString(out);
    }

    /*--------------------------------- VETOJSON 加减分作用域 ---------------------------------*/

    /** action.scope=祖先链组 ID，翻译为 grpkey；review 纯打标无 action 时原样 */
    public static String rewriteVetojson(String raw, Function<String, String> groupGrpkey) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject o = parseObject(raw, "跨级加减分规则");
        JSONObject action = o.getJSONObject("action");
        if (action != null && !action.isEmpty()) {
            String oldScope = action.getString("scope");
            if (StringUtils.isNotBlank(oldScope)) {
                String grpkey = groupGrpkey.apply(oldScope);
                if (grpkey == null) {
                    throw new RuntimeException("加减分作用域分组在项目内不存在（ID:" + oldScope + "）");
                }
                action.put("scope", grpkey);
            }
        }
        return JSON.toJSONString(o);
    }

    /*--------------------------------- PARAMJSON 引用参数 ---------------------------------*/

    /**
     * 每项 {key,prokey,refprojectid,...}：refprojectid 翻译为 PROKEY；
     * 自引（=本项目 ID）翻译为 manifest 自身 PROKEY；被引项目已删除时 refProkey=null+missing。
     */
    public static String rewriteParamJson(String raw, Function<String, String> refProjectProkey,
                                          String selfProjectId, String selfProkey) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONArray arr;
        try {
            arr = JSON.parseArray(raw);
        } catch (Exception e) {
            throw new RuntimeException("引用参数不是合法 JSON 数组");
        }
        if (arr == null || arr.isEmpty()) {
            return null;
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            String refProjectId = item.getString("refprojectid");
            JSONObject norm = new JSONObject(new LinkedHashMap<>());
            norm.put("key", item.getString("key"));
            norm.put("prokey", item.getString("prokey"));
            if (selfProjectId.equals(refProjectId)) {
                norm.put("refProkey", selfProkey);
                norm.put("selfReference", true);
            } else {
                String refProkey = refProjectId == null ? null : refProjectProkey.apply(refProjectId);
                norm.put("refProkey", refProkey);
                if (refProkey == null) {
                    norm.put("missing", true);
                }
            }
            norm.put("instaggr", item.getString("instaggr"));
            norm.put("missingpolicy", item.getString("missingpolicy"));
            out.add(norm);
        }
        return JSON.toJSONString(out);
    }

    /*--------------------------------- 试算测试数据（可选段） ---------------------------------*/

    private static final String NONE_KEY = "NONE";

    /**
     * 导出向：试算组行 DATAJSON 的库 ID→业务键。三种组形状：
     * 评价组 tickets+skippedUnitIds、共评组 sharedTickets、引用组 refScores（键为 PROKEY 原样）。
     * 映射缺失保留原值（试算偏差告警本就容忍漂移残票，不阻断导出）。
     */
    public static String rewriteTdataForExport(String datajson,
                                               Map<String, String> groupIdToGrpkey,
                                               Map<String, String> unitIdToUnitkey,
                                               Map<String, String> gitemIdToIndkey) {
        if (StringUtils.isBlank(datajson)) {
            return datajson;
        }
        JSONObject o = JSON.parseObject(datajson);
        JSONArray skipped = o.getJSONArray("skippedUnitIds");
        if (skipped != null) {
            JSONArray out = new JSONArray();
            for (int i = 0; i < skipped.size(); i++) {
                out.add(mapOrKeep(unitIdToUnitkey, skipped.getString(i)));
            }
            o.put("skippedUnitIds", out);
        }
        remapTickets(o.getJSONArray("tickets"), groupIdToGrpkey, unitIdToUnitkey, gitemIdToIndkey, true);
        remapTickets(o.getJSONArray("sharedTickets"), groupIdToGrpkey, unitIdToUnitkey, gitemIdToIndkey, true);
        //refScores 键=被引项目 PROKEY，业务键不动
        return JSON.toJSONString(o);
    }

    /**
     * 导入向：试算组行 DATAJSON 的业务键→新库 ID。ownerGrpkey 为该行所属组，
     * 挂接 indkey 需与组 grpkey 复合定位新挂接行；映射缺失保留原值（漂移由试算偏差告警承接）。
     */
    public static String rewriteTdataForImport(String datajson, String ownerGrpkey,
                                               Map<String, String> grpkeyToId,
                                               Map<String, String> unitkeyToId,
                                               Map<String, String> gitemCompositeKeyToId) {
        if (StringUtils.isBlank(datajson)) {
            return datajson;
        }
        JSONObject o = JSON.parseObject(datajson);
        JSONArray skipped = o.getJSONArray("skippedUnitIds");
        if (skipped != null) {
            JSONArray out = new JSONArray();
            for (int i = 0; i < skipped.size(); i++) {
                out.add(mapOrKeep(unitkeyToId, skipped.getString(i)));
            }
            o.put("skippedUnitIds", out);
        }
        remapTickets(o.getJSONArray("tickets"), grpkeyToId, unitkeyToId, gitemCompositeKeyToId, false);
        remapTickets(o.getJSONArray("sharedTickets"), grpkeyToId, unitkeyToId, gitemCompositeKeyToId, false);
        return JSON.toJSONString(o);
    }

    /** 票数组通用重写：groupId/unitId/items[].gitemId；export 与 import 仅映射方向不同 */
    private static void remapTickets(JSONArray tickets, Map<String, String> groupMap,
                                     Map<String, String> unitMap, Map<String, String> gitemMap,
                                     boolean exportDirection) {
        if (tickets == null) {
            return;
        }
        for (int i = 0; i < tickets.size(); i++) {
            JSONObject ticket = tickets.getJSONObject(i);
            String groupRef = ticket.getString("groupId");
            String unitId = ticket.getString("unitId");
            JSONArray items = ticket.getJSONArray("items");
            if (items != null) {
                for (int j = 0; j < items.size(); j++) {
                    JSONObject item = items.getJSONObject(j);
                    String gitemRef = item.getString("gitemId");
                    if (gitemRef == null) {
                        continue;
                    }
                    if (exportDirection) {
                        item.put("gitemId", mapOrKeep(gitemMap, gitemRef));
                    } else {
                        //导入向：包内 groupId 即 grpkey，与 indkey 复合定位新挂接 ID（须在 groupId 替换前取键）
                        item.put("gitemId", mapOrKeep(gitemMap, groupRef + "/" + gitemRef));
                    }
                }
            }
            if (groupRef != null) {
                ticket.put("groupId", mapOrKeep(groupMap, groupRef));
            }
            if (unitId != null && !NONE_KEY.equals(unitId)) {
                ticket.put("unitId", mapOrKeep(unitMap, unitId));
            }
        }
    }

    private static String mapOrKeep(Map<String, String> map, String key) {
        if (key == null) {
            return null;
        }
        return map.getOrDefault(key, key);
    }

    /**
     * 导出向：套级人员档案剥离 HR 环境字段（orgid/postid），保留 objkey/coef 等标签属性；
     * 项目级分段机构已剥离（distScope 重置全体），这些字段在目标库不再被消费。
     */
    public static String stripPersonHrFields(String personjson) {
        if (StringUtils.isBlank(personjson)) {
            return personjson;
        }
        JSONObject o = JSON.parseObject(personjson);
        JSONArray persons = o.getJSONArray("persons");
        if (persons != null) {
            for (int i = 0; i < persons.size(); i++) {
                JSONObject p = persons.getJSONObject(i);
                p.remove("orgid");
                p.remove("postid");
            }
        }
        return JSON.toJSONString(o);
    }

    /*--------------------------------- 内部小工具 ---------------------------------*/

    private static JSONObject parseObject(String json, String label) {
        JSONObject o;
        try {
            o = JSON.parseObject(json);
        } catch (Exception e) {
            throw new RuntimeException(label + "不是合法 JSON 对象，源数据可能已损坏");
        }
        if (o == null) {
            throw new RuntimeException(label + "内容为空，源数据可能已损坏");
        }
        return o;
    }
}
