package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.service.PerfTdataServiceInter;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 测试数据套维护（P3-F6a，详设 §2.3/R15+R19）。
 * <ul>
 *   <li>ISACTIVE 启用切换=项目级全局（先全置 0 再置 1，事务内；不建库级唯一索引）；</li>
 *   <li>评价组 DATAJSON 票按（objkey,unitId,raterKey）查重（真实运行一人一票，重复票污染
 *       MINRATER/avg）——直写端点与录入窗同挂此校验；</li>
 *   <li>票/引用分中出现未建档被评人自动入套级人档案（默认属性：coef=1）；</li>
 *   <li>删人（savePersons 差集）级联清该人全部票与引用分（R19）；</li>
 *   <li>聚合组不存组级数据（运算时按子树叶子汇总，R14）。</li>
 * </ul>
 * 形状校验只管 JSON 结构（与方案结构的偏差=偏差告警，在 trycalc 装配期检查，本类不做）。
 *
 * @author farm2-perf
 */
@Service
public class PerfTdataServiceImpl implements PerfTdataServiceInter {

    @Autowired
    private PerfTdataDao perfTdataDao;
    @Autowired
    private PerfTdataGroupDao perfTdataGroupDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private org.farm2.perf.dao.PerfProjectDao perfProjectDao;
    @Autowired
    private PerfEunitDao perfEunitDao;

    /*--------------------------------- 套 CRUD ---------------------------------*/

    @Override
    public List<PerfTdata> listByProject(String projectId) {
        getExistingProject(projectId);
        return perfTdataDao.findByProject(projectId);
    }

    @Transactional
    @Override
    public PerfTdata createSet(String projectId, String setName) {
        getExistingProject(projectId);
        String name = requireName(setName);
        PerfTdata entity = new PerfTdata();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        entity.setProjectid(projectId);
        entity.setSetname(name);
        entity.setSortcode(nextSort(projectId));
        entity.setIsactive("0");
        entity.setPersonjson("{\"persons\":[]}");
        perfTdataDao.insert(entity);
        return entity;
    }

    @Transactional
    @Override
    public void renameSet(String id, String setName) {
        PerfTdata exist = getExistingSet(id);
        exist.setSetname(requireName(setName));
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfTdataDao.update(exist);
    }

    @Transactional
    @Override
    public void deleteSet(String id) {
        PerfTdata exist = getExistingSet(id);
        //删的是启用套：物理删后项目自然回到"未启用任何套"（绿卡明示），无需补动作
        perfTdataGroupDao.deleteByTdataId(exist.getId());
        perfTdataDao.deleteById(exist.getId());
    }

    @Transactional
    @Override
    public void switchActive(String id) {
        PerfTdata exist = getExistingSet(id);
        perfTdataDao.deactivateAll(exist.getProjectid());
        exist.setIsactive("1");
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfTdataDao.update(exist);
    }

    /*--------------------------------- 人档案/参数值 ---------------------------------*/

    @Override
    public Object getPersons(String id) {
        PerfTdata exist = getExistingSet(id);
        if (StringUtils.isBlank(exist.getPersonjson())) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("persons", new ArrayList<>());
            return empty;
        }
        try {
            return JSON.parse(exist.getPersonjson());
        } catch (Exception e) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("persons", new ArrayList<>());
            return empty;
        }
    }

    @Transactional
    @Override
    public void savePersons(String id, String personsJson, String renameFrom) {
        PerfTdata exist = getExistingSet(id);
        Set<String> newKeys = validatePersons(personsJson);
        Set<String> oldKeys = archiveObjkeys(exist);
        //改名级联（R22）：renameFrom 在旧档案、不在新名单，且新名单恰有一个新名 → 该人票与引用分键跟随改名
        String renamedTo = null;
        if (StringUtils.isNotBlank(renameFrom) && oldKeys.contains(renameFrom)
                && !newKeys.contains(renameFrom)) {
            Set<String> added = new LinkedHashSet<>(newKeys);
            added.removeAll(oldKeys);
            if (added.size() == 1) {
                renamedTo = added.iterator().next();
            }
        }
        if (renamedTo != null) {
            for (PerfTdataGroup row : perfTdataGroupDao.findByTdataId(exist.getId())) {
                String rewritten = renameObjkeys(row.getDatajson(), renameFrom, renamedTo);
                if (rewritten != null) {
                    row.setDatajson(rewritten);
                    FarmDbFields.initUpdateBean(row, FarmUserContextLoader.getCurrentUser());
                    perfTdataGroupDao.update(row);
                }
            }
        }
        //删人级联（R19）：差集被评人的票与引用分一并清掉（改名者除外——其数据已迁移到新名）
        Set<String> dropped = new LinkedHashSet<>(oldKeys);
        dropped.removeAll(newKeys);
        if (renamedTo != null) {
            dropped.remove(renameFrom);
        }
        if (!dropped.isEmpty()) {
            for (PerfTdataGroup row : perfTdataGroupDao.findByTdataId(exist.getId())) {
                String rewritten = removeObjkeys(row.getDatajson(), dropped);
                if (rewritten != null) {
                    row.setDatajson(rewritten);
                    FarmDbFields.initUpdateBean(row, FarmUserContextLoader.getCurrentUser());
                    perfTdataGroupDao.update(row);
                }
            }
        }
        exist.setPersonjson(normalizePersonsJson(personsJson));
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfTdataDao.update(exist);
    }

    @Override
    public Object getParams(String id) {
        PerfTdata exist = getExistingSet(id);
        if (StringUtils.isBlank(exist.getParamvals())) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.parse(exist.getParamvals());
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    @Transactional
    @Override
    public void saveParams(String id, String paramValsJson) {
        PerfTdata exist = getExistingSet(id);
        String normalized = normalizeParams(paramValsJson);
        exist.setParamvals(normalized);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfTdataDao.update(exist);
    }

    /*--------------------------------- 组级 DATAJSON ---------------------------------*/

    @Override
    public Object getGroupData(String tdataId, String groupId) {
        PerfTdata set = getExistingSet(tdataId);
        PerfGroup group = getExistingGroup(groupId, set.getProjectid());
        PerfTdataGroup row = perfTdataGroupDao.findByTdataAndGroup(tdataId, groupId);
        if (row != null && StringUtils.isNotBlank(row.getDatajson())) {
            try {
                return JSON.parse(row.getDatajson());
            } catch (Exception e) {
                return defaultShape(group);
            }
        }
        return defaultShape(group);
    }

    @Transactional
    @Override
    public void saveGroupData(String tdataId, String groupId, String dataJson) {
        PerfTdata set = getExistingSet(tdataId);
        PerfGroup group = getExistingGroup(groupId, set.getProjectid());
        JSONObject normalized = validateGroupData(group, dataJson);
        //票/引用分中被评人自动入档案（默认属性；R19 套内自动建档）
        autoRegisterPersons(set, extractObjkeys(normalized, group));
        PerfTdataGroup row = perfTdataGroupDao.findByTdataAndGroup(tdataId, groupId);
        if (row == null) {
            row = new PerfTdataGroup();
            FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
            row.setState("1");
            row.setTdataid(tdataId);
            row.setGroupid(groupId);
            row.setProjectid(set.getProjectid());
            row.setDatajson(normalized.toJSONString());
            perfTdataGroupDao.insert(row);
        } else {
            row.setDatajson(normalized.toJSONString());
            FarmDbFields.initUpdateBean(row, FarmUserContextLoader.getCurrentUser());
            perfTdataGroupDao.update(row);
        }
    }

    @Override
    public Map<String, Object> summary(String tdataId) {
        PerfTdata set = getExistingSet(tdataId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("personCount", archiveObjkeys(set).size());
        List<String> groupIds = new ArrayList<>();
        for (PerfTdataGroup row : perfTdataGroupDao.findByTdataId(tdataId)) {
            if (StringUtils.isNotBlank(row.getDatajson())) {
                groupIds.add(row.getGroupid());
            }
        }
        out.put("groupIds", groupIds);
        return out;
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    private PerfTdata getExistingSet(String id) {
        FarmExceptionUtils.throwNullEx(StringUtils.isBlank(id) ? null : new Object(),
                I18n.msg("参数不能为空"));
        PerfTdata set = perfTdataDao.findById(id);
        FarmExceptionUtils.throwNullEx(set, I18n.msg("测试数据套不存在:?", id));
        if ("9".equals(set.getState())) {
            throw new RuntimeException(I18n.msg("测试数据套不存在:?", id));
        }
        return set;
    }

    private void getExistingProject(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("projectId 不能为空");
        }
        FarmExceptionUtils.throwNullEx(perfProjectDao.findById(projectId),
                I18n.msg("考核项目不存在:?", projectId));
    }

    private PerfGroup getExistingGroup(String groupId, String projectId) {
        PerfGroup group = perfGroupDao.findById(groupId);
        FarmExceptionUtils.throwNullEx(group, I18n.msg("分组不存在:?", groupId));
        if ("9".equals(group.getState())) {
            throw new RuntimeException(I18n.msg("分组不存在:?", groupId));
        }
        if (!group.getProjectid().equals(projectId)) {
            throw new RuntimeException("分组不属于该测试数据套所在项目");
        }
        return group;
    }

    private String requireName(String setName) {
        String name = StringUtils.trimToEmpty(setName);
        if (name.isEmpty()) {
            throw new RuntimeException("套名不能为空");
        }
        if (name.length() > 128) {
            throw new RuntimeException("套名不能超过 128 字");
        }
        return name;
    }

    private int nextSort(String projectId) {
        int max = 0;
        for (PerfTdata s : perfTdataDao.findByProject(projectId)) {
            if (s.getSortcode() != null && s.getSortcode() > max) {
                max = s.getSortcode();
            }
        }
        return max + 1;
    }

    /** 组类型空形状 */
    private Object defaultShape(PerfGroup group) {
        Map<String, Object> shape = new LinkedHashMap<>();
        if ("3".equals(group.getGrouptype())) {
            shape.put("refScores", new LinkedHashMap<>());
        } else if ("4".equals(group.getGrouptype())) {
            //F7-S2 共评组：每被评人每组合成票一张（unitId=NONE/raterKey=SHARED）
            shape.put("sharedTickets", new ArrayList<>());
        } else {
            shape.put("skippedUnitIds", new ArrayList<>());
            shape.put("tickets", new ArrayList<>());
        }
        return shape;
    }

    /** DATAJSON 形状校验+归一（数字转 BigDecimal 精确序列化；票查重（objkey,unitId,raterKey）） */
    private JSONObject validateGroupData(PerfGroup group, String dataJson) {
        if ("1".equals(group.getGrouptype())) {
            throw new RuntimeException("聚合组不保存组级测试数据（运算时按子树叶子组数据汇总）");
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(StringUtils.trimToNull(dataJson) == null ? "{}" : dataJson);
        } catch (Exception e) {
            throw new RuntimeException("测试数据不是合法 JSON 对象");
        }
        JSONObject out = new JSONObject();
        if ("3".equals(group.getGrouptype())) {
            out.put("refScores", normalizeRefScores(obj.getJSONObject("refScores"), group));
            return out;
        }
        if ("4".equals(group.getGrouptype())) {
            //F7-S2 共评组：只认 sharedTickets，其余键不入库
            JSONObject shared = new JSONObject();
            shared.put("sharedTickets",
                    normalizeSharedTickets(obj == null ? null : obj.getJSONArray("sharedTickets"), group));
            return shared;
        }
        //评价组
        JSONArray skipped = new JSONArray();
        JSONArray rawSkipped = obj == null ? null : obj.getJSONArray("skippedUnitIds");
        if (rawSkipped != null) {
            for (Object o : rawSkipped) {
                if (o != null && StringUtils.isNotBlank(o.toString())) {
                    skipped.add(o.toString().trim());
                }
            }
        }
        out.put("skippedUnitIds", skipped);
        out.put("tickets", normalizeTickets(obj == null ? null : obj.getJSONArray("tickets"), group));
        return out;
    }

    /** 票数组校验：必填 objkey/unitId；items[{gitemId,rows:[{dynId,values}]}]；数字→BigDecimal；（objkey,unitId,raterKey）查重 */
    private JSONArray normalizeTickets(JSONArray tickets, PerfGroup group) {
        if (tickets == null) {
            return new JSONArray();
        }
        Map<String, String> unitNames = unitNames(group.getId());
        Map<String, Integer> dedup = new LinkedHashMap<>();
        JSONArray out = new JSONArray();
        for (Object o : tickets) {
            if (!(o instanceof JSONObject t)) {
                throw new RuntimeException("测试票必须是 JSON 对象");
            }
            String objkey = StringUtils.trimToNull(t.getString("objkey"));
            if (objkey == null) {
                throw new RuntimeException("测试票缺少被评人（objkey）");
            }
            String unitId = StringUtils.trimToNull(t.getString("unitId"));
            if (unitId == null) {
                throw new RuntimeException("被评人「" + objkey + "」的测试票缺少评价单元（unitId）");
            }
            String raterKey = StringUtils.trimToEmpty(t.getString("raterKey"));
            String dedupKey = objkey + "|" + unitId + "|" + raterKey;
            dedup.merge(dedupKey, 1, Integer::sum);
            JSONObject nt = new JSONObject();
            nt.put("objkey", objkey);
            nt.put("groupId", group.getId());
            nt.put("unitId", unitId);
            nt.put("raterKey", raterKey);
            nt.put("items", normalizeTicketItems(t.getJSONArray("items"), objkey, "票"));
            out.add(nt);
        }
        List<String> dupDesc = new ArrayList<>();
        for (Map.Entry<String, Integer> e : dedup.entrySet()) {
            if (e.getValue() > 1) {
                String[] parts = e.getKey().split("\\|", -1);
                String unitLabel = unitNames.getOrDefault(parts[1], parts[1]);
                dupDesc.add(parts[0] + " × 【" + unitLabel + "】"
                        + (parts[2].isEmpty() ? " × （未填评价人）" : " × " + parts[2]));
            }
        }
        if (!dupDesc.isEmpty()) {
            throw new RuntimeException("存在重复测试票（同被评人×同评价单元×同评价人；真实运行一人一票，"
                    + "重复票会污染 MINRATER/avg）：" + String.join("；", dupDesc));
        }
        return out;
    }

    /**
     * F7-S2 共评票归一：每被评人每组合成票一张（objkey 查重）；
     * unitId/raterKey 钉死 NONE/SHARED，items/rows/values 口径与环评票一致。
     */
    private JSONArray normalizeSharedTickets(JSONArray tickets, PerfGroup group) {
        if (tickets == null) {
            return new JSONArray();
        }
        Set<String> seen = new LinkedHashSet<>();
        JSONArray out = new JSONArray();
        for (Object o : tickets) {
            if (!(o instanceof JSONObject t)) {
                throw new RuntimeException("共评票必须是 JSON 对象");
            }
            String objkey = StringUtils.trimToNull(t.getString("objkey"));
            if (objkey == null) {
                throw new RuntimeException("共评票缺少被评人（objkey）");
            }
            if (!seen.add(objkey)) {
                throw new RuntimeException("被评人「" + objkey + "」在共评组「" + group.getName()
                        + "」存在重复合成票（每人每组仅一张）");
            }
            JSONObject nt = new JSONObject();
            nt.put("objkey", objkey);
            nt.put("groupId", group.getId());
            nt.put("unitId", "NONE");
            nt.put("raterKey", "SHARED");
            nt.put("items", normalizeTicketItems(t.getJSONArray("items"), objkey, "共评票"));
            out.add(nt);
        }
        return out;
    }

    /** 票内指标项/行/值归一（环评票与共评票共用；数字转 BigDecimal 精确序列化，其余字符串化） */
    private JSONArray normalizeTicketItems(JSONArray items, String objkey, String ticketLabel) {
        JSONArray nItems = new JSONArray();
        for (Object io : items == null ? List.of() : items) {
            if (!(io instanceof JSONObject it)) {
                throw new RuntimeException("被评人「" + objkey + "」的" + ticketLabel + "内指标项必须是 JSON 对象");
            }
            String gitemId = StringUtils.trimToNull(it.getString("gitemId"));
            if (gitemId == null) {
                throw new RuntimeException("被评人「" + objkey + "」的" + ticketLabel + "内指标项缺少挂接ID（gitemId）");
            }
            JSONObject nit = new JSONObject();
            nit.put("gitemId", gitemId);
            String indkey = StringUtils.trimToNull(it.getString("indkey"));
            if (indkey != null) {
                nit.put("indkey", indkey);
            }
            JSONArray rows = new JSONArray();
            for (Object ro : it.getJSONArray("rows") == null ? List.of() : it.getJSONArray("rows")) {
                if (!(ro instanceof JSONObject row)) {
                    throw new RuntimeException("被评人「" + objkey + "」的" + ticketLabel + "内行必须是 JSON 对象");
                }
                JSONObject nrow = new JSONObject();
                nrow.put("dynId", StringUtils.trimToNull(row.getString("dynId")) == null
                        ? "NONE" : row.getString("dynId").trim());
                JSONObject vals = row.getJSONObject("values");
                JSONObject nvals = new JSONObject();
                if (vals != null) {
                    for (String vk : vals.keySet()) {
                        Object v = vals.get(vk);
                        if (v == null) {
                            continue;
                        }
                        if (v instanceof Number) {
                            nvals.put(vk, new BigDecimal(v.toString()));
                        } else {
                            nvals.put(vk, v.toString());
                        }
                    }
                }
                nrow.put("values", nvals);
                rows.add(nrow);
            }
            nit.put("rows", rows);
            nItems.add(nit);
        }
        return nItems;
    }

    /** 引用分校验：{objkey:{prokey:[数值,…]}}（空数组=实例缺失模拟，合法） */
    private JSONObject normalizeRefScores(JSONObject refScores, PerfGroup group) {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, Object> e : (refScores == null ? Map.<String, Object>of() : refScores)
                .entrySet()) {
            String objkey = StringUtils.trimToNull(e.getKey());
            if (objkey == null) {
                continue;
            }
            if (!(e.getValue() instanceof JSONObject lines)) {
                throw new RuntimeException("被评人「" + objkey + "」的引用分必须是 {引用项目: [分,…]} 对象");
            }
            JSONObject nlines = new JSONObject();
            for (String prokey : lines.keySet()) {
                if (StringUtils.isBlank(prokey)) {
                    continue;
                }
                JSONArray arr = new JSONArray();
                Object raw = lines.get(prokey);
                if (raw instanceof JSONArray input) {
                    for (Object v : input) {
                        if (v == null) {
                            continue;
                        }
                        try {
                            arr.add(new BigDecimal(v.toString()));
                        } catch (Exception ex) {
                            throw new RuntimeException("被评人「" + objkey + "」引用项目 " + prokey
                                    + " 的实例分必须是数值:" + v);
                        }
                    }
                }
                nlines.put(prokey.trim(), arr);
            }
            out.put(objkey, nlines);
        }
        return out;
    }

    /** 从归一后的 DATAJSON 提取全部被评人 key */
    private Set<String> extractObjkeys(JSONObject data, PerfGroup group) {
        Set<String> keys = new LinkedHashSet<>();
        if ("3".equals(group.getGrouptype())) {
            JSONObject refScores = data.getJSONObject("refScores");
            if (refScores != null) {
                for (String k : refScores.keySet()) {
                    if (StringUtils.isNotBlank(k)) {
                        keys.add(k.trim());
                    }
                }
            }
        } else if ("4".equals(group.getGrouptype())) {
            //F7-S2 共评票的被评人同样自动入档
            JSONArray sharedTickets = data.getJSONArray("sharedTickets");
            for (Object o : sharedTickets == null ? List.of() : sharedTickets) {
                if (o instanceof JSONObject t && StringUtils.isNotBlank(t.getString("objkey"))) {
                    keys.add(t.getString("objkey").trim());
                }
            }
        } else {
            JSONArray tickets = data.getJSONArray("tickets");
            for (Object o : tickets == null ? List.of() : tickets) {
                if (o instanceof JSONObject t && StringUtils.isNotBlank(t.getString("objkey"))) {
                    keys.add(t.getString("objkey").trim());
                }
            }
        }
        return keys;
    }

    /** 票/引用分被评人自动入档案（默认属性 coef=1；已在档不重复加） */
    private void autoRegisterPersons(PerfTdata set, Set<String> objkeys) {
        if (objkeys.isEmpty()) {
            return;
        }
        JSONObject archive;
        try {
            archive = StringUtils.isBlank(set.getPersonjson())
                    ? new JSONObject() : JSON.parseObject(set.getPersonjson());
        } catch (Exception e) {
            archive = new JSONObject();
        }
        if (archive == null) {
            archive = new JSONObject();
        }
        JSONArray persons = archive.getJSONArray("persons");
        if (persons == null) {
            persons = new JSONArray();
        }
        Set<String> known = new LinkedHashSet<>();
        for (Object o : persons) {
            if (o instanceof JSONObject p && StringUtils.isNotBlank(p.getString("objkey"))) {
                known.add(p.getString("objkey"));
            }
        }
        boolean changed = false;
        for (String key : objkeys) {
            if (!known.contains(key)) {
                JSONObject p = new JSONObject();
                p.put("objkey", key);
                p.put("coef", BigDecimal.ONE);
                persons.add(p);
                changed = true;
            }
        }
        if (changed) {
            archive.put("persons", persons);
            set.setPersonjson(archive.toJSONString());
            FarmDbFields.initUpdateBean(set, FarmUserContextLoader.getCurrentUser());
            perfTdataDao.update(set);
        }
    }

    /** 人档案形状校验（objkey 必填唯一；coef 数值；events 数组），返回 objkey 集 */
    private Set<String> validatePersons(String personsJson) {
        JSONObject obj;
        try {
            obj = JSON.parseObject(StringUtils.trimToNull(personsJson) == null
                    ? "{\"persons\":[]}" : personsJson);
        } catch (Exception e) {
            throw new RuntimeException("人档案不是合法 JSON 对象");
        }
        JSONArray persons = obj == null ? null : obj.getJSONArray("persons");
        Set<String> keys = new LinkedHashSet<>();
        int idx = 0;
        for (Object o : persons == null ? List.of() : persons) {
            idx++;
            if (!(o instanceof JSONObject p)) {
                throw new RuntimeException("人档案第 " + idx + " 项必须是 JSON 对象");
            }
            String objkey = StringUtils.trimToNull(p.getString("objkey"));
            if (objkey == null) {
                throw new RuntimeException("人档案第 " + idx + " 项缺少被评人名（objkey）");
            }
            if (!keys.add(objkey)) {
                throw new RuntimeException("人档案存在重复被评人:" + objkey);
            }
            if (p.containsKey("coef") && p.get("coef") != null) {
                try {
                    new BigDecimal(p.get("coef").toString());
                } catch (Exception e) {
                    throw new RuntimeException("被评人「" + objkey + "」的负荷系数必须是数值");
                }
            }
            Object evs = p.get("events");
            if (evs != null && !(evs instanceof JSONArray)) {
                throw new RuntimeException("被评人「" + objkey + "」的事件必须是数组");
            }
        }
        return keys;
    }

    private String normalizePersonsJson(String personsJson) {
        //校验通过后按原文归一存储（保留可选字段原貌；objkey 去空白重写由校验保证非空）
        return StringUtils.trimToNull(personsJson) == null
                ? "{\"persons\":[]}" : personsJson.trim();
    }

    private String normalizeParams(String paramValsJson) {
        String raw = StringUtils.trimToNull(paramValsJson);
        if (raw == null) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            throw new RuntimeException("参数值不是合法 JSON 对象");
        }
        JSONObject out = new JSONObject();
        for (String k : obj.keySet()) {
            Object v = obj.get(k);
            if (v == null) {
                continue;
            }
            try {
                out.put(k, new BigDecimal(v.toString()));
            } catch (Exception e) {
                throw new RuntimeException("参数 " + k + " 的值必须是数值:" + v);
            }
        }
        return out.toJSONString();
    }

    private Set<String> archiveObjkeys(PerfTdata set) {
        Set<String> keys = new LinkedHashSet<>();
        if (StringUtils.isBlank(set.getPersonjson())) {
            return keys;
        }
        try {
            JSONArray persons = JSON.parseObject(set.getPersonjson()).getJSONArray("persons");
            for (Object o : persons == null ? List.of() : persons) {
                if (o instanceof JSONObject p && StringUtils.isNotBlank(p.getString("objkey"))) {
                    keys.add(p.getString("objkey"));
                }
            }
        } catch (Exception ignore) {
            //坏档案按空处理（savePersons 会整体重写）
        }
        return keys;
    }

    /** 从全部组级 DATAJSON 中移除指定被评人的票与引用分（删人级联）；返回改写后 JSON（无改动=null） */
    private String removeObjkeys(String dataJson, Set<String> dropped) {
        if (StringUtils.isBlank(dataJson)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(dataJson);
        } catch (Exception e) {
            return null;
        }
        if (obj == null) {
            return null;
        }
        boolean changed = false;
        JSONArray tickets = obj.getJSONArray("tickets");
        if (tickets != null) {
            JSONArray kept = new JSONArray();
            for (Object o : tickets) {
                if (o instanceof JSONObject t && dropped.contains(t.getString("objkey"))) {
                    changed = true;
                    continue;
                }
                kept.add(o);
            }
            if (changed) {
                obj.put("tickets", kept);
            }
        }
        //F7-S2：共评组合成票同构清理（旧实现漏此键，被删者合成票残留，
        //后续共评组保存经 autoRegisterPersons 又把人自动注册回档案=复活）
        JSONArray sharedTickets = obj.getJSONArray("sharedTickets");
        if (sharedTickets != null) {
            JSONArray keptShared = new JSONArray();
            for (Object o : sharedTickets) {
                if (o instanceof JSONObject t && dropped.contains(t.getString("objkey"))) {
                    changed = true;
                    continue;
                }
                keptShared.add(o);
            }
            if (changed) {
                obj.put("sharedTickets", keptShared);
            }
        }
        JSONObject refScores = obj.getJSONObject("refScores");
        if (refScores != null) {
            boolean refChanged = false;
            for (String key : dropped) {
                if (refScores.containsKey(key)) {
                    refScores.remove(key);
                    refChanged = true;
                }
            }
            changed = changed || refChanged;
        }
        return changed ? obj.toJSONString() : null;
    }

    /** 组级 DATAJSON 中把某被评人键改名（票 objkey 与 refScores 键；无改动=null）*/
    private String renameObjkeys(String dataJson, String from, String to) {
        if (StringUtils.isBlank(dataJson)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(dataJson);
        } catch (Exception e) {
            return null;
        }
        if (obj == null) {
            return null;
        }
        boolean changed = false;
        JSONArray tickets = obj.getJSONArray("tickets");
        if (tickets != null) {
            for (Object o : tickets) {
                if (o instanceof JSONObject t && from.equals(t.getString("objkey"))) {
                    t.put("objkey", to);
                    changed = true;
                }
            }
        }
        //F7-S2：共评组合成票同步改名（与删人级联同构补漏）
        JSONArray sharedTickets = obj.getJSONArray("sharedTickets");
        if (sharedTickets != null) {
            for (Object o : sharedTickets) {
                if (o instanceof JSONObject t && from.equals(t.getString("objkey"))) {
                    t.put("objkey", to);
                    changed = true;
                }
            }
        }
        JSONObject refScores = obj.getJSONObject("refScores");
        if (refScores != null && refScores.containsKey(from)) {
            Object lines = refScores.remove(from);
            refScores.put(to, lines);
            changed = true;
        }
        return changed ? obj.toJSONString() : null;
    }

    /** unitId→单元名（查重报错文案用） */
    private Map<String, String> unitNames(String groupId) {
        Map<String, String> names = new LinkedHashMap<>();
        for (PerfEunit u : perfEunitDao.findByGroup(groupId)) {
            names.put(u.getId(), u.getName());
        }
        return names;
    }
}
