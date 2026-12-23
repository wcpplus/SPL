package org.farm2.perf.engine.score;

import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * N20 共评完整性闸（F7-S2）：共评组出正式分前，"出分必需槽"必须填齐；
 * 任一缺失即整组 pending（INCOMPLETE_SHARED）并点名到指标/值槽，剩余指标不得重新归一伪装完整分。
 *
 * <p>口径（与施工方案 N20/§4.2 对齐）：
 * <ul>
 *   <li>必需槽＝有效共填宇宙内、数字(3)/单选(11)、非佐证的值槽——与 TicketNormalizer 残票判定同源，
 *       佐证值与文本/日期/附件本就不参与计分，不当必需；</li>
 *   <li>宇宙=本组各通道 RATABLEJSON 合并（gitemId→可写 valuekey 集）：键缺失=全值可评，空集=全通道不可写（不评）；</li>
 *   <li>静态指标判 NONE 行；动态指标只对<b>已存在行</b>逐行判定，零行不卡（N20：动态行只对已存在行判定）；</li>
 *   <li>空白判定同残票口径：null 或 toString 空白即缺失。</li>
 * </ul>
 *
 * <p>纯函数、零 IO；formula/val 的公式依赖不另做解析——宇宙内全部计分值槽即必需集合（公式引用是其子集），
 * 与老票"配了可评计分槽就得填"的残票语义保持一把尺。
 *
 * @author farm2-perf
 */
public final class SharedCompleteness {

    private SharedCompleteness() {
    }

    /** 缺失槽记录（warning 点名与留痕用） */
    public record Missing(String gitemId, String indkey, String valuekey, String valueName, String dynId) {
    }

    /** 完整性结果：complete=true 可出正式分；false 时 missing 非空 */
    public record Result(boolean complete, List<Missing> missing) {
    }

    /**
     * @param group            共评组（4 型）
     * @param scheme           方案快照（取挂接与值定义）
     * @param sharedVote       该组共填合成票（无票时传 null，按全缺处理）
     * @param universeByGitem  该组有效宇宙（gitemId→可写 valuekey 集；null=全可评）
     */
    public static Result check(Scheme.Group group, Scheme scheme, Vote sharedVote,
                               Map<String, Set<String>> universeByGitem) {
        List<Missing> missing = new ArrayList<>();
        List<Scheme.Gitem> gitems = scheme.gitemsByGroup == null
                ? List.of() : scheme.gitemsByGroup.getOrDefault(group.getId(), List.of());
        for (Scheme.Gitem gi : gitems) {
            Set<String> allowed = universeByGitem == null ? null : universeByGitem.get(gi.getId());
            if (allowed != null && allowed.isEmpty()) {
                continue;//全通道不可写=不评此挂接
            }
            List<Scheme.ValueDef> required = new ArrayList<>();
            if (gi.getValues() != null) {
                for (Scheme.ValueDef vd : gi.getValues()) {
                    if (vd.isAssist()) {
                        continue;
                    }
                    if (!"3".equals(vd.getValuetype()) && !"11".equals(vd.getValuetype())) {
                        continue;
                    }
                    if (allowed != null && !allowed.contains(vd.getValuekey())) {
                        continue;
                    }
                    required.add(vd);
                }
            }
            if (required.isEmpty()) {
                continue;
            }
            Vote.ItemVote iv = findItem(sharedVote, gi.getId());
            boolean dynamic = "1".equals(gi.getDynamicadd());
            if (!dynamic) {
                //静态指标：恒有一行 NONE（无票/无行=整行缺）
                Map<String, Object> row = noneRowValues(iv);
                for (Scheme.ValueDef vd : required) {
                    if (isBlank(row == null ? null : row.get(vd.getValuekey()))) {
                        missing.add(new Missing(gi.getId(), gi.getIndkey(),
                                vd.getValuekey(), vd.getName(), "NONE"));
                    }
                }
            } else if (iv != null && iv.getRows() != null) {
                //动态指标：只对已存在行判定，零行不卡
                for (Vote.RowValue r : iv.getRows()) {
                    Map<String, Object> vals = r.getValues();
                    for (Scheme.ValueDef vd : required) {
                        if (isBlank(vals == null ? null : vals.get(vd.getValuekey()))) {
                            missing.add(new Missing(gi.getId(), gi.getIndkey(),
                                    vd.getValuekey(), vd.getName(), r.getDynId()));
                        }
                    }
                }
            }
        }
        return new Result(missing.isEmpty(), missing);
    }

    private static Vote.ItemVote findItem(Vote vote, String gitemId) {
        if (vote == null || vote.getItems() == null) {
            return null;
        }
        for (Vote.ItemVote iv : vote.getItems()) {
            if (gitemId.equals(iv.getGitemId())) {
                return iv;
            }
        }
        return null;
    }

    private static Map<String, Object> noneRowValues(Vote.ItemVote iv) {
        if (iv == null || iv.getRows() == null || iv.getRows().isEmpty()) {
            return null;
        }
        for (Vote.RowValue r : iv.getRows()) {
            if (r.getDynId() == null || "NONE".equals(r.getDynId())) {
                return r.getValues();
            }
        }
        return null;
    }

    private static boolean isBlank(Object v) {
        return v == null || v.toString().isBlank();
    }
}
