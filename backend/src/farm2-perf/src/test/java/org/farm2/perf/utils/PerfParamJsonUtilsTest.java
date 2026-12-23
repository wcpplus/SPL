package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F4：grade 第六枚举（等次型参数）+ E12 skip 收口归一为 zero。
 *
 * @author farm2-perf
 */
class PerfParamJsonUtilsTest {

    private JSONObject first(String raw) {
        String out = PerfParamJsonUtils.normalize(raw, java.util.Set.of());
        JSONArray arr = JSON.parseArray(out);
        return arr.getJSONObject(0);
    }

    private String param(String instaggr, String missing) {
        return "[{\"key\":\"p_a\",\"prokey\":\"p_a\",\"refprojectid\":\"proj1\","
                + "\"instaggr\":\"" + instaggr + "\""
                + (missing == null ? "" : ",\"missingpolicy\":\"" + missing + "\"") + "}]";
    }

    @Test
    void gradeAggrRejectedFromParamJson() {
        //grade 不是合法的数值实例聚合方式
        assertThrows(RuntimeException.class, () -> PerfParamJsonUtils.normalize(param("grade", null),
                java.util.Set.of()));
    }

    @Test
    void legacySkipNormalizesToZero() {
        //E12：skip 已取消，旧数据/前端旧值归一为 zero（不报错，未上线直改）
        JSONObject o = first(param("avg", "skip"));
        assertTrue("zero".equals(o.getString("missingpolicy")));
    }

    @Test
    void blockPolicyKeptAndBadAggrRejected() {
        assertTrue("block".equals(first(param("max", "block")).getString("missingpolicy")));
        assertThrows(RuntimeException.class, () -> PerfParamJsonUtils.normalize(param("xxx", "zero"),
                java.util.Set.of()));
    }
}
