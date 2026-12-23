package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.dto.PerfProjectCopyDto;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 考核项目同库整体克隆（P2-详设 §九 冻结设计的落地，补入 F7 后新增的全部定义表）。
 * <p>
 * 克隆边界=定义层九张表：perf_project / perf_group / perf_rater_group / perf_gitem /
 * perf_eunit / perf_group_refproject / perf_rrule（+可选 perf_tdata 两表）。
 * 运行时数据（周期/考核表/评分/任务/申诉等）与审计日志不复制；副本恒草稿态。
 * <p>
 * 内部 ID 引用靠四本旧→新映射账重接：组账/挂接账/单元账/360 评价人组账；
 * GRPKEY/UNITKEY 等项目内短码原样保留（公式坐标不断），INDID/REFPROJECTID 指向
 * 库内实体，同库仍然有效故原样。活配置 JSON 内的 ID 引用（EVALREF 6/7 型、
 * RATABLEJSON/SHOWVALUEJSON 挂接键、VETOJSON.action.scope 祖先链组）映射缺失即报错回滚；
 * 试算样本 DATAJSON 允许历史漂移（试算偏差告警本就容忍残票），映射缺失保留原值。
 *
 * @author farm2-perf
 */
@Service
public class PerfProjectCloneService {

    /** 试算票里非真实单元的占位值（共评组系统票），不参与映射 */
    private static final String NONE = "NONE";

    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfPtypeDao perfPtypeDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfRaterGroupDao perfRaterGroupDao;
    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired
    private PerfRruleDao perfRruleDao;
    @Autowired
    private PerfTdataDao perfTdataDao;
    @Autowired
    private PerfTdataGroupDao perfTdataGroupDao;

    /**
     * 单事务整体克隆。任一步失败整体回滚（rollbackFor=Exception.class 对齐模块新惯例，受检异常也回滚）。
     *
     * @return 新项目实体（草稿态）
     */
    @Transactional(rollbackFor = Exception.class)
    public PerfProject clone(String sourceId, PerfProjectCopyDto dto) {
        PerfProject source = perfProjectDao.findById(sourceId);
        if (source == null || "9".equals(source.getState())) {
            throw new RuntimeException("考核项目不存在或已删除:" + sourceId);
        }
        String newName = StringUtils.trimToEmpty(dto.getName());
        if (newName.isEmpty()) {
            throw new RuntimeException("新项目名称不能为空");
        }
        String newProkey = StringUtils.trimToNull(dto.getProkey());
        PerfKeyValidUtils.validateFormulaKey(newProkey, "项目key");
        if (perfProjectDao.findByProkey(newProkey) != null) {
            throw new RuntimeException("项目key已存在:" + newProkey);
        }
        String newCategoryId = resolveCategory(dto.getCategoryid(), source.getCategoryid());

        //1. 项目主表：配置列原样，身份列换新，草稿态、备注不带走
        PerfProject target = new PerfProject();
        FarmDbFields.initInsertBean(target, FarmUserContextLoader.getCurrentUser());
        target.setState("1");
        target.setPubstate("0");
        target.setProkey(newProkey);
        target.setName(newName);
        target.setCategoryid(newCategoryId);
        target.setPostscope(source.getPostscope());
        target.setCycletype(source.getCycletype());
        target.setCycleanchor(source.getCycleanchor());
        target.setNograde(source.getNograde());
        target.setNeedconfirm(source.getNeedconfirm());
        target.setNeedmgrconfirm(source.getNeedmgrconfirm());
        target.setConfirmdays(source.getConfirmdays());
        target.setGradejson(source.getGradejson());
        target.setPublishdays(source.getPublishdays());
        target.setAppealdays(source.getAppealdays());
        target.setInterviewmode(source.getInterviewmode());
        target.setInterviewkey(source.getInterviewkey());
        target.setInterviewname(source.getInterviewname());
        target.setWarnjson(source.getWarnjson());
        target.setNote(null);
        perfProjectDao.insert(target);

        //2. 分组树：按 TREECODE 字典序（每节定长 32 位，父恒在子前）一遍建行+重建树码
        Map<String, String> groupMap = new HashMap<>();
        List<PerfGroup> sourceGroups = perfGroupDao.findAllByProject(sourceId).stream()
                .sorted(Comparator.comparing(PerfGroup::getTreecode,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (PerfGroup src : sourceGroups) {
            PerfGroup g = new PerfGroup();
            FarmDbFields.initInsertBean(g, FarmUserContextLoader.getCurrentUser());
            g.setState("1");
            g.setNote(src.getNote());
            g.setProjectid(target.getId());
            boolean root = NONE.equals(src.getParentid());
            g.setParentid(root ? NONE : requireMap(groupMap, src.getParentid(), "父分组"));
            g.setSortcode(src.getSortcode());
            g.setGrpkey(src.getGrpkey());
            g.setName(src.getName());
            g.setGrouptype(src.getGrouptype());
            g.setWeight(src.getWeight());
            g.setMaxscore(src.getMaxscore());
            g.setMinscore(src.getMinscore());
            g.setCapplus(src.getCapplus());
            g.setCapminus(src.getCapminus());
            g.setInitscore(src.getInitscore());
            g.setFormula(src.getFormula());
            g.setChildaggr(src.getChildaggr());
            g.setRefgroups(src.getRefgroups());
            g.setParamjson(src.getParamjson());
            perfGroupDao.insert(g);
            //树码=父新树码+自身新 ID（根=自身 ID），与 createRootGroup 同口径
            PerfGroup newParent = root ? null : perfGroupDao.findById(g.getParentid());
            g.setTreecode(root ? g.getId() : newParent.getTreecode() + g.getId());
            perfGroupDao.update(g);
            groupMap.put(src.getId(), g.getId());
        }

        //3. 360 评价人组（6 型单元按 ID 引用，须先于单元克隆）
        Map<String, String> raterGroupMap = new HashMap<>();
        for (PerfRaterGroup src : perfRaterGroupDao.findByProject(sourceId)) {
            PerfRaterGroup rg = new PerfRaterGroup();
            FarmDbFields.initInsertBean(rg, FarmUserContextLoader.getCurrentUser());
            rg.setState("1");
            rg.setNote(src.getNote());
            rg.setProjectid(target.getId());
            rg.setName(src.getName());
            rg.setScopejson(src.getScopejson());
            rg.setPickmode(src.getPickmode());
            rg.setRatercount(src.getRatercount());
            rg.setMinrater(src.getMinrater());
            rg.setSortcode(src.getSortcode());
            perfRaterGroupDao.insert(rg);
            raterGroupMap.put(src.getId(), rg.getId());
        }

        //4. 指标挂接（RATABLEJSON/7 型 EVALREF 以挂接行 ID 为键，须先于单元克隆）
        Map<String, String> gitemMap = new HashMap<>();
        for (PerfGitem src : perfGitemDao.findAllByProject(sourceId)) {
            PerfGitem gi = new PerfGitem();
            FarmDbFields.initInsertBean(gi, FarmUserContextLoader.getCurrentUser());
            gi.setState("1");
            gi.setNote(null);//冻结设计：挂接备注不复制
            gi.setProjectid(target.getId());
            gi.setGroupid(requireMap(groupMap, src.getGroupid(), "挂接所属分组"));
            gi.setIndid(src.getIndid());//同库指标库实体，ID 原样有效
            gi.setWeight(src.getWeight());
            gi.setDynamicadd(src.getDynamicadd());
            gi.setAggrfunc(src.getAggrfunc());
            gi.setTargetjson(src.getTargetjson());
            gi.setMapjson(src.getMapjson());
            gi.setVeto(src.getVeto());
            //VETOJSON.action.scope 存祖先链组 ID（见 PerfGitemJsonUtils.checkVeto），必须随组映射账重映，
            //否则副本加减分规则按旧组 ID 永不命中（引擎静默失效）且发布校验 E9 判作用域非法
            gi.setVetojson(rewriteVetojson(src.getVetojson(), groupMap));
            gi.setScoreformula(src.getScoreformula());
            gi.setSnapjson(null);//快照唯一写入点=周期启动，定义层恒 NULL
            gi.setSortcode(src.getSortcode());
            perfGitemDao.insert(gi);
            gitemMap.put(src.getId(), gi.getId());
        }

        //5. 评价单元：EVALREF/RATABLEJSON/SHOWVALUEJSON 内部 ID 重写
        Map<String, String> unitMap = new HashMap<>();
        for (PerfEunit src : perfEunitDao.findAllByProject(sourceId)) {
            PerfEunit u = new PerfEunit();
            FarmDbFields.initInsertBean(u, FarmUserContextLoader.getCurrentUser());
            u.setState("1");
            u.setNote(src.getNote());
            u.setProjectid(target.getId());
            u.setGroupid(requireMap(groupMap, src.getGroupid(), "单元所属分组"));
            u.setUnitkey(src.getUnitkey());//项目内短码原样（公式/SHOWUNITS 引用不断）
            u.setName(src.getName());
            u.setEvaltype(src.getEvaltype());
            u.setEvalref(rewriteEvalRef(src.getEvaltype(), src.getEvalref(), raterGroupMap, gitemMap));
            u.setFailsafe(src.getFailsafe());
            u.setShowunits(src.getShowunits());//UNITKEY 数组，短码不变无需重映
            u.setUnitaggr(src.getUnitaggr());
            u.setItemagg(src.getItemagg());
            u.setFormulaItem(src.getFormulaItem());
            u.setAnonymous(src.getAnonymous());
            u.setWeight(src.getWeight());
            u.setRatablejson(rewriteGitemKeyedJson(src.getRatablejson(), gitemMap, "字段级共填配置"));
            u.setShowvaluejson(rewriteGitemKeyedJson(src.getShowvaluejson(), gitemMap, "回显字段配置"));
            u.setShowrowlock(src.getShowrowlock());
            u.setWindjson(src.getWindjson());
            u.setSortcode(src.getSortcode());
            perfEunitDao.insert(u);
            unitMap.put(src.getId(), u.getId());
        }

        //6. 引用组引用行：REFPROJECTID 指向外部项目，同库有效原样；只重接本组
        for (PerfGroupRefproject src : perfGroupRefprojectDao.findAllByProject(sourceId)) {
            PerfGroupRefproject ref = new PerfGroupRefproject();
            FarmDbFields.initInsertBean(ref, FarmUserContextLoader.getCurrentUser());
            ref.setState("1");
            ref.setNote(src.getNote());
            ref.setProjectid(target.getId());
            ref.setGroupid(requireMap(groupMap, src.getGroupid(), "引用组"));
            ref.setRefprojectid(src.getRefprojectid());
            ref.setInstaggr(src.getInstaggr());
            ref.setMissingpolicy(src.getMissingpolicy());
            ref.setWeight(src.getWeight());
            ref.setSortcode(src.getSortcode());
            perfGroupRefprojectDao.insert(ref);
        }

        //7. 结果运用规则：等次 key 随 GRADEJSON 原样复制，规则内容原样
        for (PerfRrule src : perfRruleDao.findByProject(sourceId)) {
            PerfRrule rule = new PerfRrule();
            FarmDbFields.initInsertBean(rule, FarmUserContextLoader.getCurrentUser());
            rule.setState("1");
            rule.setNote(src.getNote());
            rule.setProjectid(target.getId());
            rule.setGrade(src.getGrade());
            rule.setTriggertype(src.getTriggertype());
            rule.setTrignum(src.getTrignum());
            rule.setActiontype(src.getActiontype());
            rule.setParasjson(src.getParasjson());
            rule.setSortcode(src.getSortcode());
            perfRruleDao.insert(rule);
        }

        //8. 可选：环评试算样本（默认不带；勾选才克隆，启用标记统一重置未启用）
        if (Boolean.TRUE.equals(dto.getCopyTdata())) {
            cloneTdata(source, target, groupMap, gitemMap, unitMap);
        }
        return target;
    }

    /** 试算两表克隆：套→组行，DATAJSON 内 group/unit/gitem ID 按映射账重写，漂移残票保留原 ID */
    private void cloneTdata(PerfProject source, PerfProject target,
                            Map<String, String> groupMap, Map<String, String> gitemMap,
                            Map<String, String> unitMap) {
        for (PerfTdata srcSet : perfTdataDao.findByProject(source.getId())) {
            PerfTdata set = new PerfTdata();
            FarmDbFields.initInsertBean(set, FarmUserContextLoader.getCurrentUser());
            setStateAndNote(set, srcSet.getNote());
            set.setProjectid(target.getId());
            set.setSetname(srcSet.getSetname());
            set.setSortcode(srcSet.getSortcode());
            set.setIsactive("0");//副本样本一律未启用，启用权交人工
            set.setPersonjson(srcSet.getPersonjson());
            set.setParamvals(srcSet.getParamvals());
            perfTdataDao.insert(set);

            for (PerfTdataGroup srcRow : perfTdataGroupDao.findByTdataId(srcSet.getId())) {
                PerfTdataGroup row = new PerfTdataGroup();
                FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
                setStateAndNote(row, srcRow.getNote());
                row.setTdataid(set.getId());
                row.setGroupid(mapOrKeep(groupMap, srcRow.getGroupid()));
                row.setProjectid(target.getId());
                row.setDatajson(rewriteTdataDataJson(srcRow.getDatajson(), groupMap, gitemMap, unitMap));
                perfTdataGroupDao.insert(row);
            }
        }
    }

    /*--------------------------------- JSON 重写（包级静态便于单测） ---------------------------------*/

    /**
     * 单元 EVALREF 重写：6 型换 360 评价人组 ID，7 型换 items 挂接 ID，其余型原样。
     * 只翻译目标键、其余键原样保留（将来 EVALREF 加字段不会被静默丢弃）；
     * 活配置保存期有强校验，映射缺失=源数据损坏，直接抛错回滚，不产坏副本。
     */
    public static String rewriteEvalRef(String evaltype, String evalref,
                                        Map<String, String> raterGroupMap, Map<String, String> gitemMap) {
        if (StringUtils.isBlank(evalref) || NONE.equals(evalref.trim())) {
            return evalref;
        }
        JSONObject o = parseObjectOrThrow(evalref, "评价人引用配置");
        if ("6".equals(evaltype)) {
            o.put("raterGroupId", requireMap(raterGroupMap, o.getString("raterGroupId"), "360评价人组"));
            return JSON.toJSONString(o);
        }
        if ("7".equals(evaltype)) {
            JSONObject items = o.getJSONObject("items");
            if (items == null || items.isEmpty()) {
                throw new RuntimeException("数据提取配置缺少 items，源数据可能已损坏");
            }
            JSONObject newItems = new JSONObject(new LinkedHashMap<>());
            for (String oldGitemId : items.keySet()) {
                newItems.put(requireMap(gitemMap, oldGitemId, "数据提取挂接指标"), items.get(oldGitemId));
            }
            o.put("items", newItems);
            return JSON.toJSONString(o);
        }
        return evalref;
    }

    /**
     * RATABLEJSON/SHOWVALUEJSON 重写：顶层键=挂接行 ID，整体换键值结构原样。
     * 空/NULL 原样透传；映射缺失抛错（活配置不允许悬空）。
     */
    public static String rewriteGitemKeyedJson(String json, Map<String, String> gitemMap, String label) {
        if (StringUtils.isBlank(json)) {
            return json;
        }
        JSONObject o = parseObjectOrThrow(json, label);
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String oldGitemId : o.keySet()) {
            out.put(requireMap(gitemMap, oldGitemId, label), o.get(oldGitemId));
        }
        return JSON.toJSONString(out);
    }

    /**
     * VETOJSON 跨级加减分规则重写：结构 {trigger,action:{scope:祖先链组ID,...},review}，
     * 唯一内部 ID 引用=action.scope；review 纯打标时 action 可缺省，原样保留。
     * 空/NULL 原样透传；scope 映射缺失抛错回滚（活配置作用域必在挂接组→根组祖先链上）。
     */
    public static String rewriteVetojson(String vetojson, Map<String, String> groupMap) {
        if (StringUtils.isBlank(vetojson)) {
            return vetojson;
        }
        JSONObject o = parseObjectOrThrow(vetojson, "跨级加减分规则");
        JSONObject action = o.getJSONObject("action");
        if (action != null && !action.isEmpty()) {
            String oldScope = action.getString("scope");
            if (StringUtils.isNotBlank(oldScope)) {
                action.put("scope", requireMap(groupMap, oldScope, "加减分作用域分组"));
            }
        }
        return JSON.toJSONString(o);
    }

    /** 解析失败给中文上下文（裸 fastjson 异常会直接暴露给用户并打 ERROR 堆栈） */
    private static JSONObject parseObjectOrThrow(String json, String label) {
        JSONObject o;
        try {
            o = JSON.parseObject(json);
        } catch (Exception e) {
            throw new RuntimeException(label + "不是合法 JSON 对象，源数据可能已损坏");
        }
        if (o == null) {
            throw new RuntimeException(label + "内容为空，源数据可能已损坏");
        }
        return o;
    }

    /**
     * 试算组行 DATAJSON 重写。三种组形状：
     * 评价组（skippedUnitIds+tickets）、共评组（sharedTickets，F7-S2）逐票重映 groupId/unitId/gitemId；
     * 引用组（refScores，键=PROKEY 业务键）与未知形状原样返回。
     * 试算允许历史漂移（已删单元/挂接的残票是设计内状态），映射缺失保留原 ID，不阻断复制。
     */
    public static String rewriteTdataDataJson(String datajson, Map<String, String> groupMap,
                                              Map<String, String> gitemMap, Map<String, String> unitMap) {
        if (StringUtils.isBlank(datajson)) {
            return datajson;
        }
        JSONObject o = JSON.parseObject(datajson);
        if (o == null) {
            return datajson;
        }
        JSONArray tickets = o.getJSONArray("tickets");
        JSONArray sharedTickets = o.getJSONArray("sharedTickets");
        if (tickets == null && sharedTickets == null) {
            //引用组 refScores（键=PROKEY）或未知形状：无内部库 ID，原样
            return datajson;
        }
        JSONArray skipped = o.getJSONArray("skippedUnitIds");
        if (skipped != null) {
            JSONArray newSkipped = new JSONArray();
            for (int i = 0; i < skipped.size(); i++) {
                newSkipped.add(mapOrKeep(unitMap, skipped.getString(i)));
            }
            o.put("skippedUnitIds", newSkipped);
        }
        if (tickets != null) {
            for (int i = 0; i < tickets.size(); i++) {
                remapTdataTicket(tickets.getJSONObject(i), groupMap, gitemMap, unitMap);
            }
        }
        if (sharedTickets != null) {
            //共评票与环评票同构（unitId 钉死 NONE、raterKey 钉死 SHARED，走同一重写即可）
            for (int i = 0; i < sharedTickets.size(); i++) {
                remapTdataTicket(sharedTickets.getJSONObject(i), groupMap, gitemMap, unitMap);
            }
        }
        return JSON.toJSONString(o);
    }

    /** 单张试算票重写：groupId/unitId/items[].gitemId 各按映射账重映，NONE 占位不动，缺失保留原值（漂移残票） */
    private static void remapTdataTicket(JSONObject ticket, Map<String, String> groupMap,
                                         Map<String, String> gitemMap, Map<String, String> unitMap) {
        String groupId = ticket.getString("groupId");
        if (groupId != null) {
            ticket.put("groupId", mapOrKeep(groupMap, groupId));
        }
        String unitId = ticket.getString("unitId");
        if (unitId != null && !NONE.equals(unitId)) {
            ticket.put("unitId", mapOrKeep(unitMap, unitId));
        }
        JSONArray items = ticket.getJSONArray("items");
        if (items != null) {
            for (int j = 0; j < items.size(); j++) {
                JSONObject item = items.getJSONObject(j);
                String gitemId = item.getString("gitemId");
                if (gitemId != null) {
                    item.put("gitemId", mapOrKeep(gitemMap, gitemId));
                }
            }
        }
    }

    /*--------------------------------- 内部小工具 ---------------------------------*/

    /**
     * 分类：入参为空跟随源项目（源分类已失效则回落 NONE，不写悬空 ID）；
     * 显式传 NONE 合法；显式传其他 ID 必须存在且未删除，否则报错。
     */
    private String resolveCategory(String requested, String sourceCategoryId) {
        String id = StringUtils.trimToNull(requested);
        if (id == null) {
            String follow = StringUtils.trimToNull(sourceCategoryId);
            if (follow == null || NONE.equals(follow)) {
                return NONE;
            }
            PerfPtype sourceCategory = perfPtypeDao.findById(follow);
            return sourceCategory == null || "9".equals(sourceCategory.getState()) ? NONE : follow;
        }
        if (NONE.equals(id)) {
            return NONE;
        }
        PerfPtype category = perfPtypeDao.findById(id);
        if (category == null || "9".equals(category.getState())) {
            throw new RuntimeException("项目分类不存在:" + id);
        }
        return id;
    }

    /** 活配置映射取值：缺失即报错（附上下文标签），整事务回滚 */
    private static String requireMap(Map<String, String> map, String oldId, String label) {
        String newId = map.get(oldId);
        if (newId == null) {
            throw new RuntimeException("克隆失败：" + label + "映射缺失（源 ID:" + oldId + "），源项目结构可能已损坏");
        }
        return newId;
    }

    /** 试算数据映射取值：缺失保留原 ID（漂移残票交试算偏差告警暴露） */
    private static String mapOrKeep(Map<String, String> map, String oldId) {
        if (oldId == null) {
            return null;
        }
        return map.getOrDefault(oldId, oldId);
    }

    /** 试算两表实体无独立 state 语义差异，统一显式置有效态 */
    private static void setStateAndNote(Object bean, String note) {
        if (bean instanceof PerfTdata t) {
            t.setState("1");
            t.setNote(note);
        } else if (bean instanceof PerfTdataGroup tg) {
            tg.setState("1");
            tg.setNote(note);
        }
    }
}
