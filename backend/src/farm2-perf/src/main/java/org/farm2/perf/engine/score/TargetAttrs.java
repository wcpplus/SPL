package org.farm2.perf.engine.score;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 挂接级三级目标值解析（TARGETJSON {valuekey:{base,target,stretch}}）：
 * 供 SCOREFORMULA/行模板的 .targetval/.baseval/.stretchval 属性。
 *
 * @author farm2-perf
 */
public final class TargetAttrs {

    private TargetAttrs() {
    }

    /** valuekey → (attr 名 → 值)；attr 名为 targetval/baseval/stretchval */
    public static Map<String, Map<String, BigDecimal>> parse(String targetJson) {
        Map<String, Map<String, BigDecimal>> out = new LinkedHashMap<>();
        if (targetJson == null || targetJson.isBlank()) {
            return out;
        }
        JSONObject root = JSON.parseObject(targetJson);
        for (String vk : root.keySet()) {
            JSONObject triple = root.getJSONObject(vk);
            if (triple == null) {
                continue;
            }
            Map<String, BigDecimal> attrs = new LinkedHashMap<>();
            putIfPresent(attrs, "baseval", triple.get("base"));
            putIfPresent(attrs, "targetval", triple.get("target"));
            putIfPresent(attrs, "stretchval", triple.get("stretch"));
            if (!attrs.isEmpty()) {
                out.put(vk, attrs);
            }
        }
        return out;
    }

    private static void putIfPresent(Map<String, BigDecimal> attrs, String key, Object val) {
        if (val == null || val.toString().isBlank()) {
            return;
        }
        attrs.put(key, new BigDecimal(val.toString()));
    }
}
