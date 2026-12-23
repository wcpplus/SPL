package org.farm2.perf.engine.score;

import org.farm2.perf.engine.model.CalcTrace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 算分留痕收集器（R47）：随一次引擎求值流转四个求值器。
 * traceEnabled=false 时所有方法短路（试算外的正式批算零开销）。
 * 指标项留痕由行塌缩器创建、指标求值器补全，故按复合键索引供下游回写；
 * 票/单元/组留痕创建即定稿，同样入索引便于追加取整步骤。
 *
 * @author farm2-perf
 */
public class TraceCollector {

    private final boolean enabled;
    private final List<CalcTrace> traces = new ArrayList<>();
    private final Map<String, CalcTrace> index = new HashMap<>();

    public TraceCollector(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public void register(CalcTrace trace) {
        if (!enabled || trace == null) {
            return;
        }
        traces.add(trace);
        index.put(keyOf(trace), trace);
    }

    public CalcTrace itemTrace(String unitId, int seq, String gitemId) {
        return enabled ? index.get(itemKey(unitId, seq, gitemId)) : null;
    }

    public CalcTrace ticketTrace(String unitId, int seq) {
        return enabled ? index.get("t|" + unitId + "|" + seq) : null;
    }

    public List<CalcTrace> list() {
        return traces;
    }

    /** F7-S2：按单元 ID 取全部留痕（共评合成票 unitId=NONE，供主引擎补 groupId 归属） */
    public List<CalcTrace> listByUnit(String unitId) {
        if (!enabled) {
            return List.of();
        }
        List<CalcTrace> out = new ArrayList<>();
        for (CalcTrace t : traces) {
            if (unitId.equals(t.getUnitId())) {
                out.add(t);
            }
        }
        return out;
    }

    private String keyOf(CalcTrace t) {
        return switch (t.getStage() == null ? "" : t.getStage()) {
            case "item" -> itemKey(t.getUnitId(), t.getSeq() == null ? -1 : t.getSeq(), t.getGitemId());
            case "ticket" -> "t|" + t.getUnitId() + "|" + t.getSeq();
            case "unit" -> "u|" + t.getUnitId();
            case "group" -> "g|" + t.getGroupId();
            default -> "x|" + traces.size();
        };
    }

    private static String itemKey(String unitId, int seq, String gitemId) {
        return "i|" + unitId + "|" + seq + "|" + gitemId;
    }
}
