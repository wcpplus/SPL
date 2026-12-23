package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * PARAMJSON 引用参数声明归一+校验（F5，详设 §5.6/E12；2026-10-29 真机拍板交互对齐引用组）。
 * <p>
 * 结构：[{key,prokey,refprojectid,instaggr,missingpolicy}]
 * <ul>
 *   <li>声明位=评价组；命名空间=项目级（同项目所有组公式可见 {param.key}）——项目内 key 唯一；</li>
 *   <li>key 自动=被引项目 PROKEY（小写规则 R27+黑名单，前端免填）；refprojectid=被引项目 ID
 *       （=本组项目 ID 时语义为"本人历史周期"，P4 取历史实例）；</li>
 *   <li>instaggr 多实例聚合：avg/sum/last/max/min（默认 avg，同引用组）；</li>
 *   <li>missingpolicy：zero 按0（默认；旧 skip 归一为 zero，E12 已取消 skip）/block 阻塞发布。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public final class PerfParamJsonUtils {

    /** 实例聚合五枚举（与 perf_group_refproject.INSTAGGR 同口径） */
    private static final Set<String> INST_AGGRS = Set.of("avg", "sum", "last", "max", "min");
    /** 实例缺失策略（skip 已随 E12 取消，归一为 zero；与引用组 MISSINGPOLICY 同口径） */
    private static final Set<String> MISSING_POLICIES = Set.of("zero", "block");

    private PerfParamJsonUtils() {
    }

    /**
     * 归一+校验。
     *
     * @param raw            入参 JSON 串（null/空白=无声明，返回 null）
     * @param otherGroupKeys 项目内<b>其他组</b>已声明的 key（跨组唯一校验用）
     * @return 归一后的 JSON 串；无声明返回 null
     */
    public static String normalize(String raw, Set<String> otherGroupKeys) {
        String v = StringUtils.trimToNull(raw);
        if (v == null) {
            return null;
        }
        JSONArray arr;
        try {
            arr = JSON.parseArray(v);
        } catch (Exception e) {
            throw new RuntimeException("引用参数不是合法 JSON 数组");
        }
        if (arr == null || arr.isEmpty()) {
            return null;
        }
        Set<String> seen = new LinkedHashSet<>();
        Set<String> cross = otherGroupKeys == null ? Set.of() : otherGroupKeys;
        JSONArray out = new JSONArray();
        for (Object o : arr) {
            if (!(o instanceof Map)) {
                throw new RuntimeException("引用参数每项必须是 JSON 对象");
            }
            JSONObject item = (JSONObject) o;
            //key 自动=被引项目 PROKEY（前端免填）；校格式/黑名单/唯一
            String prokey = StringUtils.trimToNull(item.getString("prokey"));
            if (prokey == null) {
                throw new RuntimeException("引用参数缺少被引项目 PROKEY（请通过项目选择器添加）");
            }
            PerfKeyValidUtils.validateFormulaKey(prokey, "参数 key");
            if (!seen.add(prokey)) {
                throw new RuntimeException("同一项目不能重复引用为参数:" + prokey);
            }
            if (cross.contains(prokey)) {
                throw new RuntimeException("项目「" + prokey + "」已被本项目其他评价组引用为参数（项目级命名空间不可重名）");
            }
            String refProjectId = StringUtils.trimToNull(item.getString("refprojectid"));
            if (refProjectId == null) {
                throw new RuntimeException("引用参数缺少被引项目 ID:" + prokey);
            }
            String instaggr = StringUtils.trimToEmpty(item.getString("instaggr"));
            if (instaggr.isEmpty()) {
                instaggr = "avg";
            }
            if (!INST_AGGRS.contains(instaggr)) {
                throw new RuntimeException("参数「" + prokey
                        + "」实例聚合非法（avg/sum/last/max/min；等次型参数在等次规则窗配置）:" + instaggr);
            }
            //zero/block（旧 skip 归一 zero，E12）
            String missing = StringUtils.trimToEmpty(item.getString("missingpolicy"));
            if (missing.isEmpty() || "skip".equals(missing)) {
                missing = "zero";
            }
            if (!MISSING_POLICIES.contains(missing)) {
                throw new RuntimeException("参数「" + prokey + "」实例缺失策略非法（zero/block）:" + missing);
            }
            //fastjson2 JSONObject 默认 LinkedHashMap 保序
            JSONObject norm = new JSONObject(new LinkedHashMap<>());
            norm.put("key", prokey);
            norm.put("prokey", prokey);
            norm.put("refprojectid", refProjectId);
            norm.put("instaggr", instaggr);
            norm.put("missingpolicy", missing);
            out.add(norm);
        }
        return out.toJSONString();
    }

    /** 提取一份 PARAMJSON 串内的 key（损坏串返回空集，调用方保存期会拦） */
    public static Set<String> keys(String paramJson) {
        Set<String> keys = new HashSet<>();
        if (StringUtils.isBlank(paramJson)) {
            return keys;
        }
        try {
            for (Object o : JSON.parseArray(paramJson)) {
                if (o instanceof Map<?, ?> m && m.get("key") != null) {
                    keys.add(String.valueOf(m.get("key")));
                }
            }
        } catch (Exception ignored) {
            //保存期 normalize 会拦，汇总阶段跳过
        }
        return keys;
    }
}
