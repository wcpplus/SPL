package org.farm2.perf.engine;

import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数值引用参数解析（zero/block 口径，详设 §9）：算分引擎与分档树引擎共用。
 *
 * @author farm2-perf
 */
public final class PerfParamResolver {

    private PerfParamResolver() {
    }

    /**
     * @param scheme   方案快照（取 paramDefs）
     * @param vals     套级/运行期参数值（key→数值）
     * @param warnings 缺值走 zero 时追加 PARAM_ZERO 警告（可为 null=静默）
     */
    public static Result resolve(Scheme scheme, Map<String, BigDecimal> vals,
                                 java.util.List<EngineOutput.Warning> warnings) {
        Map<String, BigDecimal> effective = new LinkedHashMap<>();
        String blocked = null;
        Map<String, BigDecimal> source = vals == null ? Map.of() : vals;
        if (scheme.getParamDefs() != null) {
            for (Scheme.ParamDef def : scheme.getParamDefs()) {
                BigDecimal v = source.get(def.getKey());
                if (v != null) {
                    effective.put(def.getKey(), v);
                    continue;
                }
                String policy = def.getMissingpolicy() == null ? "zero" : def.getMissingpolicy();
                if ("block".equals(policy)) {
                    blocked = "BLOCKED_PARAM";
                    effective.put(def.getKey(), BigDecimal.ZERO);
                } else {
                    effective.put(def.getKey(), BigDecimal.ZERO);
                    if (warnings != null) {
                        EngineOutput.Warning w = new EngineOutput.Warning();
                        w.setCode("PARAM_ZERO");
                        w.setMessage("引用参数「" + def.getKey() + "」无值，按 0 计算");
                        warnings.add(w);
                    }
                }
            }
        }
        //paramValues 里未声明的键也透传（夹具/试算直接给值）
        effective.putAll(source);
        return new Result(effective, blocked);
    }

    public record Result(Map<String, BigDecimal> values, String blocked) {
    }
}
