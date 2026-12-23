package org.farm2.perf.engine;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 共评组合成票规范化（F7-S2）：原始共评票 {@link RawTicket}（unitId=NONE/raterKey=SHARED）→ 引擎票 {@link Vote}。
 *
 * <p>与 {@link TicketNormalizer}（环评票）的边界差异：
 * <ul>
 *   <li>无单元可评宇宙过滤——共评组没有单元聚合层，可写宇宙在 N20 完整性闸（SharedCompleteness）按组判定；</li>
 *   <li>不做残票丢弃——缺值不是丢票，而是组级 pending（INCOMPLETE_SHARED），保留全量现场供点名；</li>
 *   <li>不装配 echo 多源回显——N19 共评只看当前共填值，{@code {echo.*}} 已在发布校验阻断；</li>
 *   <li>职责仅三件：gitemId 反查（正式表 perf_shared_score 只存 INDKEY）、悬空挂接剔除、值形状透传
 *       （RawRow.values 与 RowValue.values 同构：数字 BigDecimal、选项字符串）。</li>
 * </ul>
 *
 * <p>纯函数、零 JSON 依赖（ratablejson 解析在 service 层）；非 4 型组的票一律不接收（防御装配错误）。
 *
 * @author farm2-perf
 */
public final class SharedTicketNormalizer {

    /** 共评合成票的虚拟单元标识（引擎不解读其语义，仅作明细归属） */
    public static final String SHARED_UNIT_ID = "NONE";
    /** 共评合成票的虚拟评价人标识 */
    public static final String SHARED_RATER_KEY = "SHARED";

    private final Scheme scheme;

    public SharedTicketNormalizer(Scheme scheme) {
        this.scheme = scheme;
        if (scheme != null) {
            scheme.ensureIndexes();
        }
    }

    public List<Vote> normalize(List<RawTicket> raw) {
        List<Vote> out = new ArrayList<>();
        if (scheme == null || raw == null || raw.isEmpty()) {
            return out;
        }
        for (RawTicket rt : raw) {
            Scheme.Group group = scheme.groupById.get(rt.getGroupId());
            //只接 4 型共评组；组已删除/型别不符的票不进引擎
            if (group == null || !"4".equals(group.getGrouptype())) {
                continue;
            }
            Vote vote = new Vote();
            vote.setGroupId(rt.getGroupId());
            vote.setUnitId(StringUtils.defaultIfBlank(rt.getUnitId(), SHARED_UNIT_ID));
            vote.setRaterKey(StringUtils.defaultIfBlank(rt.getRaterKey(), SHARED_RATER_KEY));
            List<Vote.ItemVote> items = new ArrayList<>();
            for (RawTicket.RawItem ri : rt.getItems() == null ? List.<RawTicket.RawItem>of() : rt.getItems()) {
                Scheme.Gitem gitem = resolveGitem(rt.getGroupId(), ri);
                if (gitem == null) {
                    //快照中挂接已不存在（删挂接后的旧共填值）：与 TicketNormalizer 同口径，不造孤儿项
                    continue;
                }
                Vote.ItemVote iv = new Vote.ItemVote();
                iv.setGitemId(gitem.getId());
                iv.setIndkey(gitem.getIndkey());
                List<Vote.RowValue> rows = new ArrayList<>();
                for (RawTicket.RawRow rr : ri.getRows() == null ? List.<RawTicket.RawRow>of() : ri.getRows()) {
                    Vote.RowValue rv = new Vote.RowValue();
                    rv.setDynId(StringUtils.defaultIfBlank(rr.getDynId(), "NONE"));
                    rv.setValues(rr.getValues() == null
                            ? Map.of() : new LinkedHashMap<>(rr.getValues()));
                    rows.add(rv);
                }
                iv.setRows(rows);
                items.add(iv);
            }
            vote.setItems(items);
            out.add(vote);
        }
        return out;
    }

    /** 优先按 gitemId 直查；正式侧共填表只存 indkey，按（组,indkey）反查挂接 */
    private Scheme.Gitem resolveGitem(String groupId, RawTicket.RawItem ri) {
        if (ri.getGitemId() != null) {
            Scheme.Gitem byId = scheme.gitemById.get(ri.getGitemId());
            if (byId != null && groupId.equals(byId.getGroupId())) {
                return byId;
            }
        }
        if (ri.getIndkey() == null) {
            return null;
        }
        for (Scheme.Gitem gi : scheme.gitemsByGroup.getOrDefault(groupId, List.of())) {
            if (ri.getIndkey().equals(gi.getIndkey())) {
                return gi;
            }
        }
        return null;
    }
}
