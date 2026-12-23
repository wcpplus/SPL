package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.service.PerfRuntimeDataProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 测试侧运行期数据供给（P3-F6a，详设 §2.3）：读 perf_tdata/perf_tdata_group，
 * 构造期一次解析全部 JSON，之后纯内存供数。
 * <ul>
 *   <li>评价组 DATAJSON.tickets＝[{objkey, ticket=RawTicket 形状…}]（多人存储视角）→
 *       按 objkey 桶分供 votesOf；</li>
 *   <li>引用组 DATAJSON.refScores＝{objkey:{prokey:[分,…]}} → 按 prokey 扁平供 refScoresOf；</li>
 *   <li>skippedUnitIds＝各评价组 DATAJSON.skippedUnitIds 并集（Loader 物化进 Unit.skipped）；</li>
 *   <li>解析失败/形状异常按缺数据处理（偏差告警在装配器另行检查），不让单组坏数据炸整包。</li>
 * </ul>
 *
 * @author farm2-perf
 */
public class TdataRuntimeDataProvider implements PerfRuntimeDataProvider {

    private final List<EngineInput.Person> persons = new ArrayList<>();
    private final Map<String, List<RawTicket>> ticketsByObjkey = new LinkedHashMap<>();
    /** F7-S2 共评合成票：objkey → 每 4 型组一张（DATAJSON.sharedTickets） */
    private final Map<String, List<RawTicket>> sharedTicketsByObjkey = new LinkedHashMap<>();
    private final Map<String, Map<String, List<BigDecimal>>> refScoresByObjkey = new LinkedHashMap<>();
    private final Map<String, List<EngineInput.EventRow>> eventsByObjkey = new HashMap<>();
    /** PARAMVALS 套级公共默认值；person.paramValues 可按 objkey 覆盖同键值 */
    private final Map<String, BigDecimal> defaultParamValues = new LinkedHashMap<>();
    private final Map<String, Map<String, BigDecimal>> paramValuesByObjkey = new LinkedHashMap<>();
    private final Set<String> skippedUnitIds = new HashSet<>();

    public TdataRuntimeDataProvider(PerfTdata set, List<PerfTdataGroup> groupRows) {
        parsePersons(set == null ? null : set.getPersonjson());
        parseParams(set == null ? null : set.getParamvals());
        for (PerfTdataGroup row : groupRows == null ? List.<PerfTdataGroup>of() : groupRows) {
            parseGroupRow(row.getDatajson());
        }
    }

    @Override
    public List<EngineInput.Person> roster() {
        return persons;
    }

    @Override
    public List<RawTicket> votesOf(String objkey) {
        return ticketsByObjkey.getOrDefault(objkey, List.of());
    }

    @Override
    public List<RawTicket> sharedVotesOf(String objkey) {
        return sharedTicketsByObjkey.getOrDefault(objkey, List.of());
    }

    @Override
    public List<EngineInput.EventRow> eventsOf(String objkey) {
        return eventsByObjkey.getOrDefault(objkey, List.of());
    }

    @Override
    public Map<String, BigDecimal> paramValues(String objkey) {
        Map<String, BigDecimal> merged = new LinkedHashMap<>(defaultParamValues);
        merged.putAll(paramValuesByObjkey.getOrDefault(objkey, Map.of()));
        return merged;
    }

    @Override
    public Map<String, List<BigDecimal>> refScoresOf(String objkey) {
        Map<String, List<BigDecimal>> raw = refScoresByObjkey.get(objkey);
        return raw == null ? Map.of() : raw;
    }

    @Override
    public Set<String> skippedUnitIds() {
        return skippedUnitIds;
    }

    /*--------------------------------- 解析 ---------------------------------*/

    private void parsePersons(String personJson) {
        if (StringUtils.isBlank(personJson)) {
            return;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(personJson);
        } catch (Exception e) {
            return;
        }
        JSONArray arr = obj == null ? null : obj.getJSONArray("persons");
        for (Object o : arr == null ? List.of() : arr) {
            if (!(o instanceof JSONObject p)) {
                continue;
            }
            String objkey = StringUtils.trimToNull(p.getString("objkey"));
            if (objkey == null) {
                continue;
            }
            EngineInput.Person person = new EngineInput.Person();
            person.setObjkey(objkey);
            person.setOrgid(StringUtils.trimToNull(p.getString("orgid")));
            person.setPostid(StringUtils.trimToNull(p.getString("postid")));
            person.setExempttype(StringUtils.trimToNull(p.getString("exempttype")));
            person.setResigned(Boolean.TRUE.equals(p.getBoolean("resigned")));
            BigDecimal coef = p.getBigDecimal("coef");
            person.setCoef(coef == null ? BigDecimal.ONE : coef);
            persons.add(person);
            //试算双人对照：保留 PARAMVALS 公共默认值，同时允许人档案内 paramValues 覆盖同键值。
            JSONObject personalParams = p.getJSONObject("paramValues");
            if (personalParams != null) {
                Map<String, BigDecimal> values = new LinkedHashMap<>();
                for (String key : personalParams.keySet()) {
                    BigDecimal value = personalParams.getBigDecimal(key);
                    if (value != null) {
                        values.put(key, value);
                    }
                }
                paramValuesByObjkey.put(objkey, values);
            }
            JSONArray evs = p.getJSONArray("events");
            List<EngineInput.EventRow> rows = new ArrayList<>();
            for (Object e : evs == null ? List.of() : evs) {
                if (!(e instanceof JSONObject ev)) {
                    continue;
                }
                EngineInput.EventRow row = new EngineInput.EventRow();
                row.setType(StringUtils.trimToNull(ev.getString("type")));
                row.setKey(StringUtils.trimToNull(ev.getString("key")));
                row.setLevel(ev.getInteger("level"));
                row.setDate(StringUtils.trimToNull(ev.getString("date")));
                rows.add(row);
            }
            eventsByObjkey.put(objkey, rows);
        }
    }

    private void parseParams(String paramVals) {
        if (StringUtils.isBlank(paramVals)) {
            return;
        }
        try {
            JSONObject obj = JSON.parseObject(paramVals);
            for (String k : obj.keySet()) {
                BigDecimal v = obj.getBigDecimal(k);
                if (v != null) {
                    defaultParamValues.put(k, v);
                }
            }
        } catch (Exception ignore) {
            //坏参数值按空集处置（引擎缺键走 paramDefs.missingpolicy）
        }
    }

    private void parseGroupRow(String dataJson) {
        if (StringUtils.isBlank(dataJson)) {
            return;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(dataJson);
        } catch (Exception e) {
            return;
        }
        if (obj == null) {
            return;
        }
        //skippedUnitIds 并集（任意组行都可能有；实际只有评价组用）
        JSONArray skipped = obj.getJSONArray("skippedUnitIds");
        if (skipped != null) {
            skippedUnitIds.addAll(skipped.toJavaList(String.class));
        }
        //评价组票
        JSONArray tickets = obj.getJSONArray("tickets");
        for (Object o : tickets == null ? List.of() : tickets) {
            if (!(o instanceof JSONObject t)) {
                continue;
            }
            String objkey = StringUtils.trimToNull(t.getString("objkey"));
            if (objkey == null) {
                continue;
            }
            RawTicket ticket = new RawTicket();
            ticket.setGroupId(t.getString("groupId"));
            ticket.setUnitId(t.getString("unitId"));
            ticket.setRaterKey(t.getString("raterKey"));
            ticket.setItems(parseItems(t.getJSONArray("items")));
            ticketsByObjkey.computeIfAbsent(objkey, k -> new ArrayList<>()).add(ticket);
        }
        //F7-S2 共评组合成票（形状同 tickets，元素带 objkey；每 4 型组一张 unitId=NONE）
        JSONArray sharedTickets = obj.getJSONArray("sharedTickets");
        for (Object o : sharedTickets == null ? List.of() : sharedTickets) {
            if (!(o instanceof JSONObject t)) {
                continue;
            }
            String objkey = StringUtils.trimToNull(t.getString("objkey"));
            if (objkey == null) {
                continue;
            }
            RawTicket ticket = new RawTicket();
            ticket.setGroupId(t.getString("groupId"));
            ticket.setUnitId(t.getString("unitId"));
            ticket.setRaterKey(t.getString("raterKey"));
            ticket.setItems(parseItems(t.getJSONArray("items")));
            sharedTicketsByObjkey.computeIfAbsent(objkey, k -> new ArrayList<>()).add(ticket);
        }
        //引用组 refScores
        JSONObject refScores = obj.getJSONObject("refScores");
        if (refScores != null) {
            for (String objkey : refScores.keySet()) {
                JSONObject lines = refScores.getJSONObject(objkey);
                if (lines == null) {
                    continue;
                }
                Map<String, List<BigDecimal>> perLine
                        = refScoresByObjkey.computeIfAbsent(objkey, k -> new LinkedHashMap<>());
                for (String prokey : lines.keySet()) {
                    perLine.put(prokey, toDecimalList(lines.getJSONArray(prokey)));
                }
            }
        }
    }

    private List<RawTicket.RawItem> parseItems(JSONArray arr) {
        List<RawTicket.RawItem> items = new ArrayList<>();
        for (Object o : arr == null ? List.of() : arr) {
            if (!(o instanceof JSONObject it)) {
                continue;
            }
            RawTicket.RawItem item = new RawTicket.RawItem();
            item.setGitemId(it.getString("gitemId"));
            item.setIndkey(it.getString("indkey"));
            List<RawTicket.RawRow> rows = new ArrayList<>();
            JSONArray rowArr = it.getJSONArray("rows");
            for (Object r : rowArr == null ? List.of() : rowArr) {
                if (!(r instanceof JSONObject ro)) {
                    continue;
                }
                RawTicket.RawRow row = new RawTicket.RawRow();
                row.setDynId(ro.getString("dynId"));
                JSONObject vals = ro.getJSONObject("values");
                Map<String, Object> values = new LinkedHashMap<>();
                if (vals != null) {
                    //数字保持 BigDecimal（fastjson2 getBigDecimal；选项/文本保持字符串）
                    for (String vk : vals.keySet()) {
                        Object v = vals.get(vk);
                        if (v instanceof Number) {
                            values.put(vk, vals.getBigDecimal(vk));
                        } else {
                            values.put(vk, v);
                        }
                    }
                }
                row.setValues(values);
                rows.add(row);
            }
            item.setRows(rows);
            items.add(item);
        }
        return items;
    }

    private List<BigDecimal> toDecimalList(JSONArray arr) {
        List<BigDecimal> out = new ArrayList<>();
        for (Object o : arr == null ? List.of() : arr) {
            if (o instanceof Number) {
                out.add(new BigDecimal(o.toString()));
            } else if (o != null) {
                try {
                    out.add(new BigDecimal(o.toString()));
                } catch (Exception ignore) {
                    //非数值行丢弃（保存期已校验；此处兜底）
                }
            }
        }
        return out;
    }
}
