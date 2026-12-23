package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.fn.PerfGradeFunctions;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Vote;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ⑨分档树条件 env 装配（详设 §4.5 env 表）：
 * {node:{grpkey:{total=钳制后 4 位组分}}, rank, roster_size, param, sheet.coef,
 * __events, __rawItems}。node/rank/roster_size 根仅本作用域。
 *
 * <p>R42：node.*.total 与排名/区间/同分判定统一 4 位舍入值（界面分）；
 * scoreOnly 双跑时 __events 给空列表（事件函数即恒假/0），opt_value 不受影响。
 *
 * @author farm2-perf
 */
final class GradeExprEnv {

    private GradeExprEnv() {
    }

    static Map<String, Object> build(RosterGradeContext.Member member,
                                     long rankNo, int rosterSize,
                                     Map<String, BigDecimal> numericParams,
                                     boolean scoreOnly) {
        EngineOutput out = member.getOutput();
        Map<String, Object> env = new LinkedHashMap<>();
        //node：任意组的钳制后组分（无分组不放键，NIL_WHEN_PROPERTY_NOT_FOUND 返 nil，缺坐标错误由引擎包中文）
        Map<String, Object> node = new LinkedHashMap<>();
        if (out.getGroupTotals() != null) {
            for (Map.Entry<String, EngineOutput.GroupScore> e : out.getGroupTotals().entrySet()) {
                Map<String, Object> n = new LinkedHashMap<>(3);
                BigDecimal score = e.getValue().getScore();
                n.put("total", score == null ? null : BigDecimalMath.boundary(score));
                n.put("maxscore", e.getValue().getMaxscore());
                n.put("initscore", e.getValue().getInitscore());
                node.put(e.getKey(), n);
            }
        }
        env.put("node", node);
        env.put("rank", rankNo);
        env.put("roster_size", (long) rosterSize);
        //param：数值引用参数
        Map<String, Object> param = new LinkedHashMap<>();
        if (numericParams != null) {
            param.putAll(numericParams);
        }
        env.put("param", param);
        BigDecimal coef = member.getPerson().getCoef() == null ? BigDecimal.ONE : member.getPerson().getCoef();
        env.put("sheet", Map.of("coef", coef));
        List<EngineInput.EventRow> events = scoreOnly || member.getEvents() == null
                ? List.of() : member.getEvents();
        env.put(PerfGradeFunctions.ENV_EVENTS, events);
        //F7-S2：共评合成票并入原始项（同 indkey 跨票累积，多值语义=任一命中），opt_value 对 4 型组选项生效
        List<Vote> allVotes = new ArrayList<>();
        if (member.getVotes() != null) {
            allVotes.addAll(member.getVotes());
        }
        if (member.getSharedVotes() != null) {
            allVotes.addAll(member.getSharedVotes());
        }
        env.put(PerfGradeFunctions.ENV_RAW_ITEMS, rawItems(allVotes));
        return env;
    }

    /**
     * __rawItems：{indkey:{valuekey:[原始选项字符串,…]}}。
     * 跨票/跨组（同 indkey 挂多组）累积；多值语义=任一命中（06 自报档资格）。
     */
    static Map<String, Map<String, List<String>>> rawItems(List<Vote> votes) {
        Map<String, Map<String, List<String>>> raw = new LinkedHashMap<>();
        if (votes == null) {
            return raw;
        }
        for (Vote v : votes) {
            if (v.getItems() == null) {
                continue;
            }
            for (Vote.ItemVote it : v.getItems()) {
                if (it.getRows() == null || it.getIndkey() == null) {
                    continue;
                }
                Map<String, List<String>> byVal = raw.computeIfAbsent(it.getIndkey(), k -> new LinkedHashMap<>());
                for (Vote.RowValue row : it.getRows()) {
                    if (row.getValues() == null) {
                        continue;
                    }
                    for (Map.Entry<String, Object> e : row.getValues().entrySet()) {
                        //仅字符串（选项原始值）入表；数字值在算分环境已是档分，不进 opt_value
                        if (e.getValue() instanceof String s) {
                            byVal.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(s);
                        }
                    }
                }
            }
        }
        return raw;
    }
}
