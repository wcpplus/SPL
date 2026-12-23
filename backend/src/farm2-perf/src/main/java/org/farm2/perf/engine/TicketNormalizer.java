package org.farm2.perf.engine;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 票规范化纯函数（P3 §2.1/§9 可评宇宙 + P4-echo 多源回显装配）：原始票 → 引擎票。
 * <ul>
 *   <li>可评宇宙=每单元 ratablejson 解析结果：unitId → (gitemId → 可填 valuekey 集合)；
 *       <b>未配置该 gitemId=全值可评</b>（缺省全可评）；配置了但集合为空=该单元不评此挂接（不产出项分）；
 *       解析 ratablejson 为 Map 的工作在 service 层（SchemeSnapshotLoader），本类零 JSON 依赖；</li>
 *   <li>残票：可评宇宙内的计分值任一缺失 → 整票丢弃（droppedTickets），不偷改权重、不用回显值顶替本单元义务；</li>
 *   <li>不在宇宙内的值/挂接：从票中剔除（合法不参与，票内加权时按"预设缺失"重归一化，详设 §9）；</li>
 *   <li>P4-echo：按目标单元 SHOWUNITS（同组前排、位次升序）+ SHOWVALUEJSON（回显字段），
 *       从同一被评人的源单元票自动装配多源回显：①显式 echo 环境（{echo.源.x}，简写=职次最近源）；
 *       ②<b>打底合并</b>——回显的数字值若本票未填（不在本单元填写宇宙或缺失），按职次最近有值源
 *       合并进本行值（前排值打底、本单元值覆盖），使 {row.x}/{rows.x.fn} 与挂接级公式直接可用。
 *       <b>跨单元一律按行序号对齐（目标票第 N 行↔源票第 N 行）</b>：正式运行期各单元 dynitem 独立、
 *       行 ID 互不相同，按 DYNID 配对恒失败（真机主管窄宇宙 0 分缺陷的根因）；试算侧行 ID 虽是 d1/d2
 *       顺序键，行序号口径同样成立。Provider 已按 dynitem SORTCODE 把票行排为业务序；</li>
 *   <li>skipped 单元（FAILSAFE 判定废弃）：整单元票不产出。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class TicketNormalizer {

    /** unitId → (gitemId → 可评 valuekey 集合)；缺省 gitemId 键=全值可评 */
    private final Map<String, Map<String, Set<String>>> universe;
    private final Scheme scheme;
    /** unitId → Unit（构造期建好；装配回显用） */
    private final Map<String, Scheme.Unit> unitById = new LinkedHashMap<>();
    /** unitkey → Unit（SHOWUNITS 存 unitkey；项目内唯一） */
    private final Map<String, Scheme.Unit> unitByKey = new LinkedHashMap<>();

    public TicketNormalizer(Scheme scheme, Map<String, Map<String, Set<String>>> universe) {
        this.scheme = scheme;
        if (scheme != null) {
            scheme.ensureIndexes();//规范化在装配期（早于引擎求值），索引必须就绪
            for (Scheme.Unit u : scheme.getUnits() == null ? List.<Scheme.Unit>of() : scheme.getUnits()) {
                unitById.put(u.getId(), u);
                unitByKey.put(u.getUnitkey(), u);
            }
        }
        this.universe = universe == null ? Map.of() : universe;
    }

    public Result normalize(List<RawTicket> raw) {
        List<Vote> votes = new ArrayList<>();
        List<EngineInput.DroppedTicket> dropped = new ArrayList<>();

        //skipped 单元整单元不收票
        Set<String> skippedUnits = new java.util.HashSet<>();
        for (Scheme.Unit u : scheme.getUnits()) {
            if (u.isSkipped()) {
                skippedUnits.add(u.getId());
            }
        }

        //同一被评人的票：unitId → 票（同单元多评价人多票时取首张；单实例源单元恒一票）
        Map<String, RawTicket> ticketByUnit = new LinkedHashMap<>();
        for (RawTicket rt : raw == null ? List.<RawTicket>of() : raw) {
            ticketByUnit.putIfAbsent(rt.getUnitId(), rt);
        }

        for (RawTicket rt : raw == null ? List.<RawTicket>of() : raw) {
            if (skippedUnits.contains(rt.getUnitId())) {
                continue;
            }
            Scheme.Unit targetUnit = unitById.get(rt.getUnitId());
            Map<String, Set<String>> unitUni = universe.getOrDefault(rt.getUnitId(), Map.of());
            //回显源（按单元位次升序=职次从远到近；打底与简写取最近=列表末尾）
            List<Scheme.Unit> echoSources = resolveEchoSources(targetUnit);
            List<Vote.ItemVote> items = new ArrayList<>();
            boolean residual = false;

            for (RawTicket.RawItem ri : rt.getItems()) {
                Scheme.Gitem gitem = scheme.gitemById == null ? null : scheme.gitemById.get(ri.getGitemId());
                if (gitem == null) {
                    continue;
                }
                Set<String> allowed = unitUni.get(ri.getGitemId()); //null=全值可评
                if (allowed != null && allowed.isEmpty()) {
                    continue;//该单元不评此挂接（如纯回显），合法不产出
                }
                //可评的计分值集合（用于残票判定）
                Set<String> scorableAllowed = scorableValueKeys(gitem, allowed);
                //回显字段（全类型；显示/公式可用）与其中数字值（打底合并与 echo 算术用）
                Set<String> echoVkeys = targetUnit == null || targetUnit.getShowValues() == null
                        ? Set.of() : targetUnit.getShowValues().getOrDefault(ri.getGitemId(), Set.of());
                Set<String> numericVkeys = numericValueKeys(gitem);

                //每源：按业务行序的源行列表 + 过滤后的回显行（只带回显字段）。
                //跨单元动态行是各自独立的 dynitem（ID 不同，试算侧则是 d1/d2 顺序键），按 DYNID 永远配不上，
                //唯一正确口径=行序号对齐（Provider 已按 dynitem SORTCODE 排序，与前端 rowIdx 同源）。
                Map<String, List<RawTicket.RawRow>> peerBySrc = new LinkedHashMap<>();
                Map<String, List<Vote.RowValue>> echoRowsByUnit = new LinkedHashMap<>();
                for (Scheme.Unit src : echoSources) {
                    RawTicket srcTicket = ticketByUnit.get(src.getId());
                    RawTicket.RawItem srcItem = srcTicket == null ? null : findItem(srcTicket, ri.getGitemId());
                    List<RawTicket.RawRow> peerRows = new ArrayList<>();
                    List<Vote.RowValue> echoRows = new ArrayList<>();
                    if (srcItem != null && srcItem.getRows() != null && !echoVkeys.isEmpty()) {
                        for (RawTicket.RawRow sr : srcItem.getRows()) {
                            peerRows.add(sr);
                            Vote.RowValue rv = new Vote.RowValue();
                            rv.setDynId(sr.getDynId() == null ? "NONE" : sr.getDynId());
                            Map<String, Object> kept = new LinkedHashMap<>();
                            if (sr.getValues() != null) {
                                for (String vk : echoVkeys) {
                                    Object v = sr.getValues().get(vk);
                                    if (v != null) {
                                        kept.put(vk, v);
                                    }
                                }
                            }
                            rv.setValues(kept);
                            echoRows.add(rv);
                        }
                    }
                    peerBySrc.put(src.getUnitkey(), peerRows);
                    echoRowsByUnit.put(src.getUnitkey(), echoRows);
                }

                List<Vote.RowValue> rows = new ArrayList<>();
                int rowIdx = -1;
                for (RawTicket.RawRow rr : ri.getRows()) {
                    rowIdx++;
                    Map<String, Object> vals = rr.getValues() == null ? Map.of() : rr.getValues();
                    Map<String, Object> kept = new LinkedHashMap<>();
                    for (Map.Entry<String, Object> e : vals.entrySet()) {
                        if (allowed == null || allowed.contains(e.getKey())) {
                            kept.put(e.getKey(), e.getValue());
                        }
                    }
                    //残票：可评计分值缺任一（整票丢弃，下面置标记）；只认本单元自填，不用回显顶替义务
                    for (String vk : scorableAllowed) {
                        Object v = kept.get(vk);
                        if (v == null || v.toString().isBlank()) {
                            residual = true;
                        }
                    }
                    //打底合并（用户拍板 2026-11-03）：回显数字值本票未填时，按职次最近有值源补入本行——
                    //前排值打底、本单元值覆盖；自填值（kept 已含）永不被覆盖
                    if (!echoVkeys.isEmpty()) {
                        for (String vk : echoVkeys) {
                            if (!numericVkeys.contains(vk)) {
                                continue;//文本/选项/日期仅渲染回显，不进算分环境
                            }
                            Object own = kept.get(vk);
                            if (own != null && !own.toString().isBlank()) {
                                continue;
                            }
                            for (int si = echoSources.size() - 1; si >= 0; si--) {
                                //行序号对齐：目标票第 N 行只与源票第 N 行配对（源行不足=缺数，不跨行借用）
                                List<RawTicket.RawRow> peerRows = peerBySrc.get(echoSources.get(si).getUnitkey());
                                RawTicket.RawRow peer = rowIdx < peerRows.size() ? peerRows.get(rowIdx) : null;
                                Object ev = peer == null || peer.getValues() == null
                                        ? null : peer.getValues().get(vk);
                                if (ev != null && !ev.toString().isBlank()) {
                                    kept.put(vk, ev);
                                    break;
                                }
                            }
                        }
                    }
                    Vote.RowValue rv = new Vote.RowValue();
                    rv.setDynId(rr.getDynId() == null ? "NONE" : rr.getDynId());
                    rv.setValues(kept);
                    rows.add(rv);
                }
                Vote.ItemVote iv = new Vote.ItemVote();
                iv.setGitemId(ri.getGitemId());
                iv.setIndkey(ri.getIndkey());
                iv.setRows(rows);
                //多源回显行（行模板 {echo.源单元.x}/{echo.源单元.rows.x.fn}；空字段不挂）
                if (!echoVkeys.isEmpty()) {
                    iv.setEchoRowsByUnit(echoRowsByUnit);
                }
                items.add(iv);
            }

            if (residual) {
                EngineInput.DroppedTicket d = new EngineInput.DroppedTicket();
                d.setUnitId(rt.getUnitId());
                d.setReason("可评计分值缺失（残票）");
                dropped.add(d);
                continue;
            }
            Vote vote = new Vote();
            vote.setGroupId(rt.getGroupId());
            vote.setUnitId(rt.getUnitId());
            vote.setRaterKey(rt.getRaterKey());//R26：树形明细按票归属展示用（不参与算分）
            vote.setItems(items);
            votes.add(vote);
        }
        return new Result(votes, dropped);
    }

    /** 回显源单元：SHOWUNITS 名单元次升序（只认同组现存单元，悬空 key 跳过） */
    private List<Scheme.Unit> resolveEchoSources(Scheme.Unit target) {
        if (target == null || target.getShowUnits() == null || target.getShowUnits().isEmpty()) {
            return List.of();
        }
        List<Scheme.Unit> sources = new ArrayList<>();
        for (String key : target.getShowUnits()) {
            Scheme.Unit u = unitByKey.get(key);
            if (u != null && u.getGroupId().equals(target.getGroupId())) {
                sources.add(u);
            }
        }
        sources.sort(java.util.Comparator.comparing(
                u -> u.getSortcode() == null ? Integer.MAX_VALUE : u.getSortcode()));
        return sources;
    }

    private RawTicket.RawItem findItem(RawTicket ticket, String gitemId) {
        if (ticket.getItems() == null) {
            return null;
        }
        for (RawTicket.RawItem it : ticket.getItems()) {
            if (gitemId.equals(it.getGitemId())) {
                return it;
            }
        }
        return null;
    }

    /** 挂接的数字值 key 集合（打底合并只合并数字值） */
    private Set<String> numericValueKeys(Scheme.Gitem gitem) {
        Set<String> nums = new java.util.LinkedHashSet<>();
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef v : gitem.getValues()) {
                if ("3".equals(v.getValuetype())) {
                    nums.add(v.getValuekey());
                }
            }
        }
        return nums;
    }

    /** 挂接的计分值 key（数字/选项且非佐证值，R27），按可评集合过滤 */
    private Set<String> scorableValueKeys(Scheme.Gitem gitem, Set<String> allowed) {
        Set<String> all = new java.util.LinkedHashSet<>();
        if (gitem.getValues() != null) {
            for (Scheme.ValueDef v : gitem.getValues()) {
                if (isScorable(v.getValuetype()) && !v.isAssist()) {
                    all.add(v.getValuekey());
                }
            }
        }
        if (allowed == null) {
            return all;
        }
        all.retainAll(allowed);
        return all;
    }

    private boolean isScorable(String t) {
        return "3".equals(t) || "11".equals(t);
    }

    /** 规范化结果 */
    public record Result(List<Vote> votes, List<EngineInput.DroppedTicket> dropped) {
    }

    /** service 层装配可评宇宙的辅助：缺省=空 map（全可评） */
    public static Map<String, Map<String, Set<String>>> emptyUniverse() {
        return new HashMap<>();
    }
}
