package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.constant.PerfAggrEnum;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.dto.extract.PerfExtractConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评分单元 EVALREF 七型结构校验与归一化（P2-F3；P4-F1 重构 6 型，详设 §5.2/§1.3）。
 * <pre>
 * 1 本人 / 2 直属上级：固定 "NONE"（入参忽略，统一落 NONE）
 * 3 上级某岗位：{"posts":[{"id","name"}]} 1~N
 * 4 上级某职务：{"duties":[{"id","name"}]} 1~N
 * 5 指定人：{"users":["loginname"]} 1~N，只存登录名（姓名前端反查）
 * 6 360评价人组（P4-F1）：{"raterGroupId":"perf_rater_group.ID","name":"组名冗余"}
 *   ——旧内联三圈（roles/randomPick/pickCount）形态废止；人数上下限/抽签归组定义，
 *   引擎 Scheme.Unit.minrater 由 Loader 按 raterGroupId 回填
 * 7 数据提取（F6-4 EVALREF v3；F6-5 起 name 隐藏采集，前端自动取单元名称、空白服务端兜底）：
 *   {"name":"规则名称（自动）","items":{gitemId:{"values":{valuekey:{"aggr","missing","defval"}}}}}
 *   值级提取配置全量透传；语义校验（注册行/类型相容/区间/默认值）在 service 与启动校验器
 * </pre>
 * 岗位/职务仅做形状与非空校验；6 型同项目存在性由 service 层校验（有项目上下文）；
 * 归一化重写 JSON，去未知键/去重/去空白，保证落库形状稳定。
 *
 * @author farm2-perf
 */
public class PerfEvalRefUtils {

    /** 6/7 型 FAILSAFE 只许跳过/转人工（回退直属上级语义不成立） */
    public static final Set<String> NO_FALLBACK_TYPES = Set.of("6", "7");
    /** F6-5：7 型 name 输入已从设计器隐藏，空白时的服务端兜底名（API 直调防御） */
    public static final String DEFAULT_EXTRACT_NAME = "数据提取";
    /** 身份确定、匿名无意义的型（1本人 2直属上级 5指定人） */
    public static final Set<String> ANONYMOUS_FORBIDDEN_TYPES = Set.of("1", "2", "5");
    /** 无参单元内聚合（裸枚举）；带参 trimmean/count_ratio 存 JSON */
    public static final Set<String> NO_PARAM_UNIT_AGGRS = Set.of("avg", "median");
    /** trimmean 允许去掉的最高/最低各 N 个（候选 1/2） */
    public static final Set<Integer> TRIMMEAN_N = Set.of(1, 2);
    /** 达标率得分率阈值精度（小数位 ≤2，如 0.8=80%） */
    private static final int RATE_SCALE = 2;

    private PerfEvalRefUtils() {
    }

    /**
     * 按评价型校验并归一化 EVALREF。
     *
     * @param raw      前端提交的 JSON 串（1/2 型传 null/空/任意均落 NONE）
     * @param evaltype 评价人解析型 1~7
     * @return 归一化后的 JSON 串（1/2 型返回 "NONE"）
     */
    public static String normalize(String raw, String evaltype) {
        switch (evaltype) {
            case "1" -> {
                return "NONE";
            }
            case "2" -> {
                return "NONE";
            }
            case "3" -> {
                return normalizeIdNameList(raw, "posts", "岗位");
            }
            case "4" -> {
                return normalizeIdNameList(raw, "duties", "职务");
            }
            case "5" -> {
                JSONObject o = parseObject(raw, "指定人");
                JSONArray users = o.getJSONArray("users");
                if (users == null || users.isEmpty()) {
                    throw new RuntimeException("指定人至少选择 1 人");
                }
                List<String> logins = new ArrayList<>();
                Set<String> seen = new LinkedHashSet<>();
                for (int i = 0; i < users.size(); i++) {
                    String login = users.getString(i);
                    if (login == null || login.isBlank()) {
                        throw new RuntimeException("指定人第 " + (i + 1) + " 项登录名为空");
                    }
                    login = login.trim();
                    if (login.length() > 64) {
                        throw new RuntimeException("指定人第 " + (i + 1) + " 项登录名超长");
                    }
                    if (seen.add(login)) {
                        logins.add(login);
                    }
                }
                return JSON.toJSONString(Map.of("users", logins));
            }
            case "6" -> {
                JSONObject o = parseObject(raw, "360评价人组");
                String groupId = o.getString("raterGroupId");
                if (groupId == null || groupId.isBlank()) {
                    throw new RuntimeException("360评价人单元必须选择一个评价人组");
                }
                groupId = groupId.trim();
                if (groupId.length() > 32) {
                    throw new RuntimeException("360评价人组引用 id 超长");
                }
                String gname = o.getString("name");
                if (gname == null || gname.isBlank()) {
                    throw new RuntimeException("360评价人组引用缺少名称");
                }
                gname = gname.trim();
                if (gname.length() > 128) {
                    throw new RuntimeException("360评价人组名称不能超过 128 字");
                }
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("raterGroupId", groupId);
                out.put("name", gname);
                return JSON.toJSONString(out);
            }
            case "7" -> {
                return normalizeExtract(raw);
            }
            default -> throw new RuntimeException("评价人类型非法（1~7）:" + evaltype);
        }
    }

    /*--------------------------------- 7 型 EVALREF v3 值级提取配置（F6-4） ---------------------------------*/

    /**
     * 7 型 EVALREF v3 归一：{@code {name, items:{gitemId:{values:{valuekey:{aggr,missing,defval}}}}}}。
     * 纯结构/词汇校验（不查库）：未知键剔除、键序稳定、缺省补齐；
     * 注册行存在性/值类型相容/区间/默认值同型等语义校验在 service 层与启动校验器。
     */
    private static String normalizeExtract(String raw) {
        JSONObject o = parseObject(raw, "数据提取");
        //F6-5：规则名称输入已从设计器隐藏（真机拍板），name 由前端自动取单元名称；
        //空白时给固定兜底（API 直调防御），不再报错；items 仍是硬必填
        String name = o.getString("name");
        if (name == null || name.isBlank()) {
            name = DEFAULT_EXTRACT_NAME;
        }
        name = name.trim();
        if (name.length() > 128) {
            throw new RuntimeException("数据提取规则名称不能超过 128 字");
        }
        JSONObject items = o.getJSONObject("items");
        if (items == null || items.isEmpty()) {
            throw new RuntimeException("数据提取至少接管一个计分值（items 不能为空）");
        }
        Map<String, Object> outItems = new LinkedHashMap<>();
        int valueCount = 0;
        for (String gitemId : items.keySet()) {
            if (gitemId == null || gitemId.isBlank()) {
                throw new RuntimeException("数据提取配置的挂接指标 ID 不能为空");
            }
            Object rawEntry = items.get(gitemId);
            if (!(rawEntry instanceof Map)) {
                throw new RuntimeException("数据提取配置格式不合法（挂接「" + gitemId + "」应为 {values:{...}}）");
            }
            JSONObject values = items.getJSONObject(gitemId).getJSONObject("values");
            if (values == null || values.isEmpty()) {
                throw new RuntimeException("数据提取挂接「" + gitemId + "」至少配置一个计分值");
            }
            Map<String, Object> outValues = new LinkedHashMap<>();
            for (String valuekey : values.keySet()) {
                if (valuekey == null || valuekey.isBlank()) {
                    throw new RuntimeException("数据提取配置的值 key 不能为空");
                }
                Object rawConf = values.get(valuekey);
                if (!(rawConf instanceof Map)) {
                    throw new RuntimeException("计分值「" + valuekey + "」的提取配置格式不合法");
                }
                JSONObject conf = values.getJSONObject(valuekey);
                String aggr;
                try {
                    aggr = PerfAggrEnum.normalize(conf.getString("aggr"));
                } catch (RuntimeException e) {
                    throw new RuntimeException("计分值「" + valuekey + "」聚合方式：" + e.getMessage());
                }
                PerfMissingPolicyEnum missing;
                try {
                    missing = PerfMissingPolicyEnum.ofCode(conf.getString("missing"));
                } catch (RuntimeException e) {
                    throw new RuntimeException("计分值「" + valuekey + "」空值策略：" + e.getMessage());
                }
                Object defval = normalizeExtractDefval(conf.get("defval"), missing, valuekey);
                Map<String, Object> outConf = new LinkedHashMap<>();
                outConf.put("aggr", aggr);
                outConf.put("missing", missing.getCode());
                outConf.put("defval", defval);
                outValues.put(valuekey.trim(), outConf);
                valueCount++;
            }
            Map<String, Object> outEntry = new LinkedHashMap<>();
            outEntry.put("values", outValues);
            outItems.put(gitemId.trim(), outEntry);
        }
        if (valueCount == 0) {
            throw new RuntimeException("数据提取至少接管一个计分值");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", name);
        out.put("items", outItems);
        return JSON.toJSONString(out);
    }

    /**
     * defval 形状归一：missing=defval 时必填（数字保数字形、文本保字符串）；
     * 非 defval 策略统一清 null（脏形状不入库）。同型/精度/区间语义校验在 service 层。
     */
    private static Object normalizeExtractDefval(Object raw, PerfMissingPolicyEnum missing, String valuekey) {
        if (missing != PerfMissingPolicyEnum.DEFVAL) {
            return null;
        }
        if (raw == null) {
            throw new RuntimeException("计分值「" + valuekey + "」选了默认值策略，defval 不能为空");
        }
        if (raw instanceof Number) {
            return raw;
        }
        String s = raw.toString().trim();
        if (s.isEmpty()) {
            throw new RuntimeException("计分值「" + valuekey + "」选了默认值策略，defval 不能为空");
        }
        return s;
    }

    /**
     * 解析归一化后的 7 型 EVALREF 为类型化模型（取数器/保存校验/刷新定位共用）。
     * 入参必须是 {@link #normalize} 产出的规范串，坏形状直接抛。
     */
    public static PerfExtractConfig parseExtract(String normalizedEvalref) {
        JSONObject o = parseObject(normalizedEvalref, "数据提取");
        JSONObject items = o.getJSONObject("items");
        if (items == null || items.isEmpty()) {
            throw new RuntimeException("数据提取配置缺少 items");
        }
        Map<String, Map<String, PerfExtractConfig.ValueConf>> out = new LinkedHashMap<>();
        for (String gitemId : items.keySet()) {
            JSONObject values = items.getJSONObject(gitemId).getJSONObject("values");
            Map<String, PerfExtractConfig.ValueConf> vmap = new LinkedHashMap<>();
            for (String valuekey : values.keySet()) {
                JSONObject conf = values.getJSONObject(valuekey);
                Object dv = conf.get("defval");
                String defval = dv == null ? null : dv.toString();
                vmap.put(valuekey, new PerfExtractConfig.ValueConf(
                        conf.getString("aggr"),
                        PerfMissingPolicyEnum.ofCode(conf.getString("missing")),
                        defval));
            }
            out.put(gitemId, vmap);
        }
        return PerfExtractConfig.of(o.getString("name"), out);
    }

    /**
     * 宽容解析 v3 配置：坏形状返 null 不抛（异步刷新等只收集不校验的链路用；
     * 坏形状在保存/启动校验链已记 E7）。
     */
    public static PerfExtractConfig parseExtractQuietly(String normalizedEvalref) {
        try {
            return parseExtract(normalizedEvalref);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 宽容扫描 7 型单元接管的 gitemId 集（刷新 bean 坐标内存匹配用）：
     * 空白/坏 JSON 返回空集不抛（坏形状由 E7 主校验另记）。
     */
    public static Set<String> extractGitemIdsTolerant(String evalref) {
        if (evalref == null || evalref.isBlank()) {
            return Set.of();
        }
        try {
            JSONObject items = JSON.parseObject(evalref).getJSONObject("items");
            return items == null ? Set.of() : new LinkedHashSet<>(items.keySet());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    /** 3/4 型 {"key":[{"id","name"}]} 通用归一 */
    private static String normalizeIdNameList(String raw, String key, String label) {
        JSONObject o = parseObject(raw, label);
        JSONArray arr = o.getJSONArray(key);
        if (arr == null || arr.isEmpty()) {
            throw new RuntimeException(label + "至少选择 1 项");
        }
        List<Map<String, String>> entries = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                throw new RuntimeException(label + "第 " + (i + 1) + " 项格式不合法");
            }
            String id = item.getString("id");
            String name = item.getString("name");
            if (id == null || id.isBlank() || name == null || name.isBlank()) {
                throw new RuntimeException(label + "第 " + (i + 1) + " 项缺少 id/name");
            }
            if (id.length() > 32 || name.length() > 256) {
                throw new RuntimeException(label + "第 " + (i + 1) + " 项长度超限");
            }
            if (seen.add(id.trim())) {
                entries.add(Map.of("id", id.trim(), "name", name.trim()));
            }
        }
        return JSON.toJSONString(Map.of(key, entries));
    }

    private static JSONObject parseObject(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new RuntimeException(label + "配置不能为空");
        }
        try {
            JSONObject o = JSON.parseObject(raw);
            if (o == null) {
                throw new RuntimeException(label + "配置不是合法 JSON 对象");
            }
            return o;
        } catch (RuntimeException e) {
            throw new RuntimeException(label + "配置不是合法 JSON: " + e.getMessage());
        }
    }

    /** FAILSAFE 与评价型相容性：6/7 型只许 1跳过/3转人工；默认 2回退直属上级 */
    public static String checkFailsafe(String failsafe, String evaltype) {
        String v = failsafe == null || failsafe.isBlank() ? "2" : failsafe.trim();
        if (!Set.of("1", "2", "3").contains(v)) {
            throw new RuntimeException("解析失败降级取值非法（1跳过 2回退直属上级 3转人工）:" + v);
        }
        if (NO_FALLBACK_TYPES.contains(evaltype) && "2".equals(v)) {
            throw new RuntimeException("360评价人组/数据提取单元不存在直属上级，失败降级只能选跳过或转人工");
        }
        return v;
    }

    /** 匿名按型限制：1/2/5 型强制实名 */
    public static String checkAnonymous(String anonymous, String evaltype) {
        String v = "1".equals(anonymous) ? "1" : "0";
        if ("1".equals(v) && ANONYMOUS_FORBIDDEN_TYPES.contains(evaltype)) {
            throw new RuntimeException("本人/直属上级/指定人评价身份确定，不能设置匿名");
        }
        return v;
    }

    /**
     * 单元内聚全校验+归一（P2-15，2026-10-26 参数化拍板；expr: 自定义随 F5）。
     * <pre>
     * 无参存裸值：avg / median；
     * trimmean：{"fn":"trimmean","n":1|2}（去掉最高/最低各 N 个，人数不足由 P3 求值器降级 avg）；
     * count_ratio：{"fn":"count_ratio","rate":0.01~1,≤2 位小数}（得分率≥阈值算达标票，
     *   选项型按所选项档分归约为分数，F4 不再单设"达标档"标记）。
     * </pre>
     */
    public static String checkUnitAggr(String unitaggr) {
        String v = unitaggr == null || unitaggr.isBlank() ? "avg" : unitaggr.trim();
        if (NO_PARAM_UNIT_AGGRS.contains(v)) {
            return v;
        }
        JSONObject o;
        try {
            o = JSON.parseObject(v);
        } catch (Exception e) {
            throw new RuntimeException("单元内聚合方式非法（avg/trimmean/median/count_ratio）:" + v);
        }
        if (o == null) {
            throw new RuntimeException("单元内聚合方式配置不是合法 JSON:" + v);
        }
        String fn = o.getString("fn");
        if ("trimmean".equals(fn)) {
            Integer n = o.getInteger("n");
            if (n == null || !TRIMMEAN_N.contains(n)) {
                throw new RuntimeException("去极值平均的去极值个数只允许 1 或 2（最高、最低各 N 个）");
            }
            java.util.LinkedHashMap<String, Object> out = new java.util.LinkedHashMap<>();
            out.put("fn", "trimmean");
            out.put("n", n);
            return JSON.toJSONString(out);
        }
        if ("count_ratio".equals(fn)) {
            java.math.BigDecimal rate = o.getBigDecimal("rate");
            if (rate == null || rate.compareTo(java.math.BigDecimal.ZERO) <= 0
                    || rate.compareTo(java.math.BigDecimal.ONE) > 0) {
                throw new RuntimeException("达标率阈值须为 0~1 之间的小数（如 0.8=80%）");
            }
            if (rate.stripTrailingZeros().scale() > RATE_SCALE) {
                throw new RuntimeException("达标率阈值小数位不能超过 " + RATE_SCALE + " 位");
            }
            java.util.LinkedHashMap<String, Object> out = new java.util.LinkedHashMap<>();
            out.put("fn", "count_ratio");
            out.put("rate", rate);
            return JSON.toJSONString(out);
        }
        throw new RuntimeException("单元内聚合方式非法（avg/trimmean/median/count_ratio）:" + v);
    }

    /**
     * 360 评价人组保存链的人数勾稽（2026-11-04 拍板收敛后的模型）。
     * <pre>
     * raterCount=评价人数 N：可空=全员；给值须 ≥1。直接发卷时候选>N 随机取 N、≤N 全员；
     * HR圈定时为建议人数。
     * min=最少有效票：可空=不限；给值须 ≥1，且 N 存在时 min≤N（发卷人数不能少于最少有效票要求）。
     * </pre>
     */
    public static void checkGroupRaters(Integer min, Integer raterCount) {
        if (min != null && min < 1) {
            throw new RuntimeException("最少有效票须 ≥1");
        }
        if (raterCount != null) {
            if (raterCount < 1) {
                throw new RuntimeException("评价人数须 ≥1");
            }
            if (min != null && min > raterCount) {
                throw new RuntimeException("最少有效票不能大于评价人数");
            }
        }
    }

    /** 从归一化后的 6 型 EVALREF 取 raterGroupId；非 6 型/异常形态返回 null */
    public static String raterGroupIdOf(String evalref) {
        if (evalref == null || evalref.isBlank() || "NONE".equals(evalref.trim())) {
            return null;
        }
        try {
            return JSON.parseObject(evalref).getString("raterGroupId");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 归一化只读回显 UNITKEY 数组；空白/空数组返回 null。
     * 同项目存在性与"不可含自身"由 service 层（有项目/自身上下文）校验。
     */
    public static String normalizeShowUnits(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        JSONArray arr;
        try {
            arr = JSON.parseArray(raw);
        } catch (Exception e) {
            throw new RuntimeException("只读回显不是合法 JSON 数组");
        }
        if (arr == null || arr.isEmpty()) {
            return null;
        }
        List<String> keys = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < arr.size(); i++) {
            String key = arr.getString(i);
            if (key == null || key.isBlank()) {
                throw new RuntimeException("只读回显第 " + (i + 1) + " 项为空");
            }
            key = key.trim();
            if (!PerfKeyValidUtils.isValidKeyFormat(key)) {
                throw new RuntimeException("只读回显第 " + (i + 1) + " 项不是合法单元标识:" + key);
            }
            if (PerfKeyValidUtils.isReserved(key)) {
                throw new RuntimeException("只读回显第 " + (i + 1) + " 项撞保留词:" + key);
            }
            if (seen.add(key)) {
                keys.add(key);
            }
        }
        return JSON.toJSONString(keys);
    }
}
