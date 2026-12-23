package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dto.PerfGitemSaveDto;
import org.farm2.perf.service.PerfGitemServiceInter;
import org.farm2.perf.utils.PerfGitemJsonUtils;
import org.farm2.perf.utils.PerfValueType;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 挂接指标维护（P2-F4a/F4b，详设 §4.5/§5.3~§5.5/§七）。
 * <p>
 * 规则：①只挂同项目评价组（GROUPTYPE=2），PROJECTID 冗余回填（P2-28）；
 * ②同组同指标唯一 uk(GROUPID,INDID)，INDID 创建锁定（"换指标"=删行重挂）；
 * ③仅可挂 STATE=1 指标；④校验经 PerfGitemJsonUtils（与 F6 校验器同源）：
 * 权重 0~100≤2 位、DYNAMICADD×AGGRFUNC 勾稽拒 expr:（P2-23）、
 * TARGETJSON 键=现存数字值且精度≤SCALE（§5.3）、MAPJSON 双向存在+档分必填+活选项全覆盖
 * （P2-24/25，恒空不校验兼容批量挂接默认行）、VETOJSON 分数操作模型（E9）；
 * ⑤"未改动跳过重校验"（与 TARGETJSON 同口径）：纯移位/无关编辑不得被指标他页变更打回；
 * ⑥位次作用域=GROUPID，新增落末位、edit 带 sortcode 走 FarmSortUtils 同组重排、删除收编；
 * ⑦删挂接同事务清理同组单元 RATABLEJSON 本键（P2-22）。
 * 物理删除（uk 物理键，同绩效域七表口径）。
 *
 * @author farm2-perf
 */
@Service
public class PerfGitemServiceImpl implements PerfGitemServiceInter {

    /** 权重小数位上限（系统默认精度，全线 ≤2） */
    private static final int SCORE_SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /**
     * 共评组（grouptype=4）动态行 expr 禁 {echo.*} 的统一消息
     * （applyConfig 保存闸与 checkRowFormula 试编译共用，编译器保证同尺；独立审查 N2）。
     */
    private static final String SHARED_GROUP_ECHO_MSG = "共评组不支持来源回显，动态行自定义公式不能使用 {echo.*} 变量"
            + "（共评组仅可用 {row.*}/{rows.*}，需要他人原值请改用字段分工）";
    /**
     * 可清空字段六项（§4.5，常量集中防"新字段漏加"，禁放 domain——SuperDao 反射会把静态常量当表列）：
     * WEIGHT/AGGRFUNC/TARGETJSON/MAPJSON/VETOJSON/SCOREFORMULA（空=用指标库公式）。
     * （SCOPEJSON 推荐岗位已于 2026-10-28 拍板废除：纯展示提示无行为语义，填写人由评价人单元绑定）
     */
    public static final Set<String> CLEARABLE_FIELDS =
            Set.of("WEIGHT", "AGGRFUNC", "TARGETJSON", "MAPJSON", "VETOJSON", "SCOREFORMULA");

    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private PerfTargetDao perfTargetDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private org.farm2.perf.service.PerfProjectPubstateServiceInter pubstateService;

    @Override
    public DataResult queryItems(DataQuery query) {
        return perfGitemDao.queryData(query);
    }

    @Override
    public Map<String, Object> getDetail(String id) {
        PerfGitem gitem = getExistingItem(id);
        //开窗鲜活比对不卡 STATE=1：指标挂后被停用（STATE=0）时仍要能开窗消解配置
        PerfIndicator indicator = perfIndicatorDao.findById(gitem.getIndid());
        FarmExceptionUtils.throwNullEx(indicator, I18n.msg("指标不存在:?", gitem.getIndid()));
        if ("9".equals(indicator.getState())) {
            throw new RuntimeException(I18n.msg("指标不存在:?", gitem.getIndid()));
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("gitem", JSON.parseObject(JSON.toJSONString(gitem)));
        detail.put("indkey", indicator.getIndkey());
        detail.put("indname", indicator.getName());
        detail.put("values", valueViews(perfIvalueDao.findByIndid(indicator.getId())));
        //指标被挂接引用总数（含本行）："编辑指标定义"入口的单/多引用分流（单引用直达、多引用先警告）
        detail.put("refcount", perfGitemDao.countByIndid(gitem.getIndid()));
        //指标定义完整只读回显字段（配置窗"指标定义"卡）：公式/标签/说明/绑定目标名
        Map<String, Object> indProfile = new LinkedHashMap<>();
        indProfile.put("scoreformula", indicator.getScoreformula());
        indProfile.put("tags", indicator.getTags());
        indProfile.put("content", indicator.getContent());
        indProfile.put("note", indicator.getNote());
        String targetid = indicator.getTargetid();
        String targetName = null;
        if (targetid != null && !"NONE".equals(targetid)) {
            PerfTarget target = perfTargetDao.findById(targetid);
            targetName = target == null ? null : target.getName();
        }
        indProfile.put("targetid", targetid);
        indProfile.put("targetname", targetName);
        detail.put("indicator", indProfile);
        return detail;
    }

    @Transactional
    @Override
    public PerfGitem addItem(PerfGitemSaveDto dto) {
        PerfGroup group = getEvalGroup(dto.getGroupid());
        String indid = StringUtils.trimToNull(dto.getIndid());
        PerfIndicator indicator = getEnabledIndicator(indid);
        //uk(GROUPID,INDID) 友好前置拦截（否则撞 uk 抛 DuplicateKeyException 原始错）
        if (perfGitemDao.findByGroupAndInd(group.getId(), indid) != null) {
            throw new RuntimeException("指标「" + indicator.getName() + "」已挂接到本组，请勿重复挂接");
        }

        PerfGitem entity = new PerfGitem();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        entity.setProjectid(group.getProjectid());
        entity.setGroupid(group.getId());
        entity.setIndid(indid);
        entity.setSortcode(nextSort(group.getId()));
        applyConfig(entity, dto, group, perfIvalueDao.findByIndid(indid), indicator.getIndkey());
        perfGitemDao.insert(entity);
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(group.getProjectid());
        return entity;
    }

    @Transactional
    @Override
    public void editItem(String id, PerfGitemSaveDto dto) {
        PerfGitem exist = getExistingItem(id);
        //INDID/GROUPID 创建锁定：鲜活比对用已存行的指标值定义与所属组
        List<PerfIvalue> values = perfIvalueDao.findByIndid(exist.getIndid());
        PerfGroup group = getEvalGroup(exist.getGroupid());
        BigDecimal weightBefore = exist.getWeight();
        String aggrfuncBefore = exist.getAggrfunc();
        String targetjsonBefore = exist.getTargetjson();
        String mapjsonBefore = exist.getMapjson();
        String vetojsonBefore = exist.getVetojson();
        String scoreFormulaBefore = exist.getScoreformula();
        String indkey = perfIndicatorDao.findById(exist.getIndid()) == null ? null
                : perfIndicatorDao.findById(exist.getIndid()).getIndkey();

        applyConfig(exist, dto, group, values, indkey);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfGitemDao.update(exist);
        //通用 update 跳过 null 列：清空走专用 SET NULL（可清空字段清单见 CLEARABLE_FIELDS）
        if (weightBefore != null && exist.getWeight() == null) {
            perfGitemDao.clearWeight(id);
        }
        if (aggrfuncBefore != null && exist.getAggrfunc() == null) {
            perfGitemDao.clearAggrfunc(id);
        }
        if (targetjsonBefore != null && exist.getTargetjson() == null) {
            perfGitemDao.clearTargetjson(id);
        }
        if (mapjsonBefore != null && exist.getMapjson() == null) {
            perfGitemDao.clearMapjson(id);
        }
        if (vetojsonBefore != null && exist.getVetojson() == null) {
            perfGitemDao.clearVetojson(id);
        }
        if (scoreFormulaBefore != null && exist.getScoreformula() == null) {
            perfGitemDao.clearScoreformula(id);
        }

        //位次：dto.sortcode 非空=目标位次，同组 FarmSortUtils 重排（不传不动）
        if (dto.getSortcode() != null) {
            List<PerfGitem> siblings = new ArrayList<>(perfGitemDao.findByGroup(exist.getGroupid()));
            FarmSortUtils.doSort(siblings, id, dto.getSortcode(),
                    PerfGitem::getId, PerfGitem::getSortcode,
                    PerfGitem::setSortcode, perfGitemDao::update);
        }
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    @Transactional
    @Override
    public void deleteItem(String id) {
        PerfGitem exist = getExistingItem(id);
        //被指标汇总公式引用拦截（P4-F0 起 FORMULAITEM 在同组各评分单元上）。
        //正式文法 {ind.<indkey>}；旧 .<indkey>.（六段式坐标中段）保留同扫作保险
        PerfIndicator ind = perfIndicatorDao.findById(exist.getIndid());
        if (ind != null) {
            String itemToken = "{ind." + ind.getIndkey() + "}";
            String legacyToken = "." + ind.getIndkey() + ".";
            java.util.function.Predicate<String> refers = f ->
                    StringUtils.isNotBlank(f) && (f.contains(itemToken) || f.contains(legacyToken));
            List<String> hitUnits = new ArrayList<>();
            for (org.farm2.perf.domain.PerfEunit u : perfEunitDao.findByGroup(exist.getGroupid())) {
                if (refers.test(u.getFormulaItem())) {
                    hitUnits.add(u.getName());
                }
            }
            if (!hitUnits.isEmpty()) {
                throw new RuntimeException("挂接指标「" + ind.getName()
                        + "」被以下单元的指标汇总公式引用，请先改公式再删除挂接:"
                        + String.join("、", hitUnits));
            }
            //F7 共评组（4）：指标汇总公式在组级 FORMULA（ITEM 域）而非单元 FORMULAITEM，
            //删挂接前同扫 {ind.*} 拦截（环评组组级 FORMULA 是 CHILD 域不含 {ind.}，扫了也无命中）
            PerfGroup ownerGroup = perfGroupDao.findById(exist.getGroupid());
            if (ownerGroup != null && PerfGroupType.isShared(ownerGroup.getGrouptype())
                    && refers.test(ownerGroup.getFormula())) {
                throw new RuntimeException("挂接指标「" + ind.getName()
                        + "」被本共评组的指标汇总公式引用，请先改公式再删除挂接");
            }
        }
        //P2-22：同事务清理同组单元 RATABLEJSON 本键（键=gitem 行 ID；删除确认弹窗影响面由前端按同组单元数提示）
        cleanUnitRatableKeys(id, exist.getGroupid());
        perfGitemDao.deleteById(id);
        //同组位次收编（自愈断号）
        List<PerfGitem> siblings = new ArrayList<>(perfGitemDao.findByGroup(exist.getGroupid()));
        FarmSortUtils.renumber(siblings, PerfGitem::getSortcode,
                PerfGitem::setSortcode, perfGitemDao::update);
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    /**
     * 跨级加减分作用域链：挂接所在组沿 PARENTID 上溯到根组（首=本组，尾=根组=总分）。
     * guard 防环（结构异常时最多 50 层截断，不死循环）。
     */
    private List<PerfGroup> buildScopeChain(PerfGroup group) {
        List<PerfGroup> chain = new ArrayList<>();
        Set<String> guard = new HashSet<>();
        PerfGroup cur = group;
        while (cur != null && cur.getId() != null && guard.add(cur.getId()) && guard.size() <= 50) {
            chain.add(cur);
            if ("NONE".equals(cur.getParentid())) {
                break;
            }
            cur = perfGroupDao.findById(cur.getParentid());
        }
        return chain;
    }

    /**
     * 删挂接级联：移除同组各单元 RATABLEJSON 中的本键；清空的单元整列置 NULL（专用语句，
     * 不整行 update 防误触他列）。损坏串静默跳过（残留由 F6 校验器 E7 扫描兜底）。
     */
    private void cleanUnitRatableKeys(String gitemId, String groupId) {
        for (PerfEunit unit : perfEunitDao.findByGroup(groupId)) {
            if (StringUtils.isBlank(unit.getRatablejson())) {
                continue;
            }
            JSONObject ratable;
            try {
                ratable = JSON.parseObject(unit.getRatablejson());
            } catch (Exception e) {
                continue;
            }
            if (ratable == null || !ratable.containsKey(gitemId)) {
                continue;
            }
            ratable.remove(gitemId);
            if (ratable.isEmpty()) {
                perfEunitDao.clearRatablejson(unit.getId());
            } else {
                perfEunitDao.updateRatablejson(unit.getId(), ratable.toJSONString());
            }
        }
    }

    /**
     * add/edit 共用的字段校验+归一+赋值（白名单：weight/dynamicadd/aggrfunc/targetjson/
     * mapjson/veto+vetojson；GROUPID/INDID/PROJECTID 不经过本方法）。
     * <p>
     * 各 JSON 与现值相等时跳过重校验直接保留（编辑期）：指标值/选项在他页变更后，
     * 纯移位等无关操作不应被"失效键"打回（审查 L5 同口径；消解入口=配置抽屉红行）。
     * MAPJSON 恒空不校验（批量挂接默认行兼容）；已有档分覆盖的选项型指标不可整体清空
     * （消解路径=档分区逐项配置，或指标值定义已无选项型值时自然允许清空）。
     */
    private void applyConfig(PerfGitem entity, PerfGitemSaveDto dto, PerfGroup group,
                             List<PerfIvalue> values, String indkey) {
        entity.setWeight(checkRatio(dto.getWeight()));
        String dynamicadd = PerfGitemJsonUtils.normalizeDynamicadd(dto.getDynamicadd());
        entity.setDynamicadd(dynamicadd);
        entity.setAggrfunc(PerfGitemJsonUtils.checkDynamicAggr(dynamicadd, dto.getAggrfunc(), values));
        //F7 共评组（4）：不做来源通道回显（N19），动态行 expr 模板禁用 {echo.*}；
        //判定与消息与 checkRowFormula 试编译共用同一入口（isSharedGroupEchoExpr+SHARED_GROUP_ECHO_MSG）
        if (isSharedGroupEchoExpr(group.getGrouptype(), entity.getAggrfunc())) {
            throw new RuntimeException(SHARED_GROUP_ECHO_MSG);
        }
        String incoming = StringUtils.trimToEmpty(dto.getTargetjson());
        if (!StringUtils.equals(incoming, StringUtils.trimToEmpty(entity.getTargetjson()))) {
            entity.setTargetjson(PerfGitemJsonUtils.normalizeTargetjson(dto.getTargetjson(), values));
        }
        //档分覆盖（F4b §5.4）
        String mapIncoming = StringUtils.trimToEmpty(dto.getMapjson());
        if (!StringUtils.equals(mapIncoming, StringUtils.trimToEmpty(entity.getMapjson()))) {
            if (StringUtils.isBlank(mapIncoming) && entity.getMapjson() != null
                    && values.stream().anyMatch(v -> PerfValueType.isOption(v.getValuetype()))) {
                throw new RuntimeException("该指标含选项型值，档分覆盖不可清空（请在配置窗档分区逐项配置后保存）");
            }
            entity.setMapjson(PerfGitemJsonUtils.normalizeMapjson(dto.getMapjson(), values));
        }
        //跨级加减分（2026-10-29 拍板由"否决"泛化）：作用域=本组→根组祖先链任意组
        //开启态必填守卫先于"未改动跳过"——防 开+空串 与现值同空比相等被短路落库（审查 M1）
        String veto = PerfGitemJsonUtils.normalizeSwitch(dto.getVeto(), "加减分规则开关");
        if ("0".equals(veto)) {
            entity.setVetojson(null);
        } else if (StringUtils.isBlank(dto.getVetojson())) {
            throw new RuntimeException("开启加减分规则时必须配置规则（触发条件与操作）");
        } else if (!StringUtils.equals(StringUtils.trimToEmpty(dto.getVetojson()),
                StringUtils.trimToEmpty(entity.getVetojson()))) {
            entity.setVetojson(PerfGitemJsonUtils.checkVeto(veto, dto.getVetojson(), values,
                    buildScopeChain(group)));
        }
        entity.setVeto(veto);
        //R13 挂接级得分公式覆盖（P3-F2）：空=回退指标库公式。
        //F7-S2 加固：非空走组内全量校验（本指标文法+跨指标坐标存在性）；无论是否清空都跑组内环检测
        //（清空后回退指标库公式，仍可能与同组他项成环）
        String scoreFormula = StringUtils.trimToNull(dto.getScoreformula());
        checkScoreFormulaInGroup(entity, group, indkey, scoreFormula, values);
        entity.setScoreformula(scoreFormula);
    }

    /**
     * 覆盖公式组内校验：跨指标坐标存在性 + 组内依赖环（DFS）。
     * 装配同组全部挂接的 indkey→值定义；当前编辑条用入参公式，其余用库内生效公式
     * （挂接覆盖非空优先，否则指标库 SCOREFORMULA）。
     */
    private void checkScoreFormulaInGroup(PerfGitem entity, PerfGroup group, String ownIndkey,
                                          String incomingFormula, List<PerfIvalue> ownValues) {
        List<PerfGitem> siblings = perfGitemDao.findByGroup(group.getId());
        List<String> indids = siblings.stream().map(PerfGitem::getIndid).distinct().toList();
        Map<String, PerfIndicator> indicatorById = new LinkedHashMap<>();
        for (PerfIndicator ind : perfIndicatorDao.findByIds(indids)) {
            indicatorById.put(ind.getId(), ind);
        }
        Map<String, List<PerfIvalue>> valuesByIndid = new LinkedHashMap<>();
        for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
            valuesByIndid.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
        }
        //indkey → 同组值定义（存在性校验上下文）
        Map<String, List<PerfIvalue>> valuesByIndkey = new LinkedHashMap<>();
        for (PerfGitem g : siblings) {
            PerfIndicator ind = indicatorById.get(g.getIndid());
            if (ind != null) {
                valuesByIndkey.put(ind.getIndkey(),
                        valuesByIndid.getOrDefault(g.getIndid(), List.of()));
            }
        }
        valuesByIndkey.put(ownIndkey, ownValues);//当前编辑条（add 场景 siblings 不含自身）

        if (incomingFormula != null) {
            String err = org.farm2.perf.utils.PerfFormulaUtils
                    .checkGitemFormula(ownIndkey, incomingFormula, valuesByIndkey);
            if (err != null) {
                throw new RuntimeException(err);
            }
        }

        //组内环检测：每个挂接的生效公式（当前条=入参或回退指标库公式）
        List<org.farm2.perf.utils.PerfFormulaUtils.GitemFormula> views = new ArrayList<>();
        for (PerfGitem g : siblings) {
            if (entity.getId() != null && entity.getId().equals(g.getId())) {
                continue;//当前编辑条单独装配
            }
            PerfIndicator ind = indicatorById.get(g.getIndid());
            if (ind == null) {
                continue;
            }
            String effective = StringUtils.isNotBlank(g.getScoreformula())
                    ? g.getScoreformula() : ind.getScoreformula();
            views.add(new org.farm2.perf.utils.PerfFormulaUtils.GitemFormula(ind.getIndkey(), effective));
        }
        PerfIndicator ownIndicator = perfIndicatorDao.findById(entity.getIndid());
        String ownEffective = incomingFormula != null ? incomingFormula
                : (ownIndicator == null ? null : ownIndicator.getScoreformula());
        views.add(new org.farm2.perf.utils.PerfFormulaUtils.GitemFormula(ownIndkey, ownEffective));
        org.farm2.perf.utils.PerfFormulaUtils.checkGitemCycle(views);
    }

    /**
     * 设计期覆盖公式试编译（不写库、公式错误不抛）：装配与 {@link #checkScoreFormulaInGroup}
     * 同口径的同组值定义上下文后跑 checkGitemFormula；不跑组内查环（全组维度，属保存闸职责）。
     * 组/指标已删除回错误消息（保持端点恒 200）；缺入参属请求形状问题，直接抛。
     */
    @Override
    public String checkScoreFormula(String groupId, String indkey, String expr) {
        if (StringUtils.isBlank(groupId)) {
            throw new RuntimeException("覆盖公式试编译缺少 groupId");
        }
        if (StringUtils.isBlank(indkey)) {
            throw new RuntimeException("覆盖公式试编译缺少 indkey");
        }
        PerfGroup group = perfGroupDao.findById(groupId);
        if (group == null || "9".equals(group.getState())) {
            return "分组不存在或已被删除，请刷新设计器后重试";
        }
        PerfIndicator ownIndicator = perfIndicatorDao.findByIndkey(indkey);
        if (ownIndicator == null || "9".equals(ownIndicator.getState())) {
            return "指标不存在或已被删除，请刷新设计器后重试";
        }
        List<PerfGitem> siblings = perfGitemDao.findByGroup(groupId);
        List<String> indids = siblings.stream().map(PerfGitem::getIndid).distinct().toList();
        Map<String, PerfIndicator> indicatorById = new LinkedHashMap<>();
        for (PerfIndicator ind : perfIndicatorDao.findByIds(indids)) {
            indicatorById.put(ind.getId(), ind);
        }
        Map<String, List<PerfIvalue>> valuesByIndid = new LinkedHashMap<>();
        for (PerfIvalue v : perfIvalueDao.findByIndids(indids)) {
            valuesByIndid.computeIfAbsent(v.getIndid(), k -> new ArrayList<>()).add(v);
        }
        //indkey → 同组值定义（存在性校验上下文，口径同 checkScoreFormulaInGroup）
        Map<String, List<PerfIvalue>> valuesByIndkey = new LinkedHashMap<>();
        for (PerfGitem g : siblings) {
            PerfIndicator ind = indicatorById.get(g.getIndid());
            if (ind != null) {
                valuesByIndkey.put(ind.getIndkey(),
                        valuesByIndid.getOrDefault(g.getIndid(), List.of()));
            }
        }
        //当前编辑条：add 场景 siblings 不含自身；edit 场景按 indkey 覆盖为鲜活指标定义
        valuesByIndkey.put(indkey, perfIvalueDao.findByIndid(ownIndicator.getId()));
        try {
            return org.farm2.perf.utils.PerfFormulaUtils
                    .checkGitemFormula(indkey, expr, valuesByIndkey);
        } catch (RuntimeException e) {
            //null message 兜底：契约是 null=通过，未包装异常不得翻转成 valid=true
            return StringUtils.defaultIfBlank(e.getMessage(), "表达式校验异常，请联系管理员");
        }
    }

    /**
     * 设计期行公式试编译（不写库、公式错误不抛）：按组+指标查库拿鲜活值定义，
     * 组 expr JSON 壳复用保存闸同源 {@link PerfGitemJsonUtils#checkRowExpr}
     * （结构静态闸+Aviator 真编译），并复刻 applyConfig 的共评组禁 echo 勾稽，
     * 防"试编译通过、保存被打回"；单元保存期的回显字段勾选交叉校验不在此跑。
     * 组/指标已删除回错误消息（保持端点恒 200）；缺入参属请求形状问题，直接抛。
     */
    @Override
    public String checkRowFormula(String groupId, String indkey, String tpl) {
        if (StringUtils.isBlank(groupId)) {
            throw new RuntimeException("行公式试编译缺少 groupId");
        }
        if (StringUtils.isBlank(indkey)) {
            throw new RuntimeException("行公式试编译缺少 indkey");
        }
        PerfGroup group = perfGroupDao.findById(groupId);
        if (group == null || "9".equals(group.getState())) {
            return "分组不存在或已被删除，请刷新设计器后重试";
        }
        PerfIndicator ownIndicator = perfIndicatorDao.findByIndkey(indkey);
        if (ownIndicator == null || "9".equals(ownIndicator.getState())) {
            return "指标不存在或已被删除，请刷新设计器后重试";
        }
        String trimmed = StringUtils.trimToEmpty(tpl);
        //共评组禁 echo：与 applyConfig 保存闸共用判定方法和消息常量，同尺子由编译器保证
        if (isSharedGroupEchoExpr(group.getGrouptype(), trimmed)) {
            return SHARED_GROUP_ECHO_MSG;
        }
        List<PerfIvalue> values = perfIvalueDao.findByIndid(ownIndicator.getId());
        //组 expr JSON 壳：aggr 给恒合法 sum，仅为复用 checkRowExpr 的 tpl 结构闸与真编译，归一结果丢弃
        JSONObject shell = new JSONObject(new LinkedHashMap<>());
        shell.put("fn", "expr");
        shell.put("aggr", "sum");
        shell.put("tpl", trimmed);
        try {
            PerfGitemJsonUtils.checkRowExpr(shell.toJSONString(), values);
            return null;
        } catch (RuntimeException e) {
            return StringUtils.defaultIfBlank(e.getMessage(), "表达式校验异常，请联系管理员");
        }
    }

    /**
     * 共评组动态行公式禁用来源回显的统一判定（保存闸 applyConfig 与试编译 checkRowFormula 共用）：
     * 共评组（4）且 expr 文本含 {echo. 即命中；裸聚合枚举（sum/avg/…）不含花括号不会误伤。
     */
    private static boolean isSharedGroupEchoExpr(String grouptype, String expr) {
        return PerfGroupType.isShared(grouptype) && expr != null && expr.contains("{echo.");
    }

    /** 组内权重：null=未配；否则 0~100、≤2 位小数（与组/单元权重同口径） */
    private BigDecimal checkRatio(BigDecimal val) {
        if (val == null) {
            return null;
        }
        if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
            throw new RuntimeException("指标权重小数位不能超过 " + SCORE_SCALE + " 位");
        }
        if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(HUNDRED) > 0) {
            throw new RuntimeException("指标权重须在 0~100 之间:" + val);
        }
        return val;
    }

    /** 挂接组：存在、有效、评价类叶组（环评组 2 / 共评组 4，挂接只挂叶组）；所属项目有效 */
    private PerfGroup getEvalGroup(String groupId) {
        if (StringUtils.isBlank(groupId)) {
            throw new RuntimeException("groupId 不能为空");
        }
        PerfGroup group = perfGroupDao.findById(groupId);
        FarmExceptionUtils.throwNullEx(group, I18n.msg("环评组/共评组不存在:?", groupId));
        if ("9".equals(group.getState())) {
            throw new RuntimeException(I18n.msg("环评组/共评组不存在:?", groupId));
        }
        if (!PerfGroupType.isEvalLike(group.getGrouptype())) {
            throw new RuntimeException("指标只能挂接到环评组/共评组下:" + group.getName());
        }
        PerfProject project = perfProjectDao.findById(group.getProjectid());
        FarmExceptionUtils.throwNullEx(project, I18n.msg("考核项目不存在:?", group.getProjectid()));
        if ("9".equals(project.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", group.getProjectid()));
        }
        return group;
    }

    /** 指标：存在且 STATE=1（仅可挂开放指标） */
    private PerfIndicator getEnabledIndicator(String indid) {
        if (StringUtils.isBlank(indid)) {
            throw new RuntimeException("indid 不能为空");
        }
        PerfIndicator indicator = perfIndicatorDao.findById(indid);
        FarmExceptionUtils.throwNullEx(indicator, I18n.msg("指标不存在:?", indid));
        if (!"1".equals(indicator.getState())) {
            throw new RuntimeException("指标不存在或已停用:" + indid);
        }
        return indicator;
    }

    private PerfGitem getExistingItem(String id) {
        PerfGitem item = perfGitemDao.findById(id);
        FarmExceptionUtils.throwNullEx(item, I18n.msg("挂接指标不存在:?", id));
        if ("9".equals(item.getState())) {
            throw new RuntimeException(I18n.msg("挂接指标不存在:?", id));
        }
        return item;
    }

    /** 落同组末位：max(SORTCODE)+1 */
    private int nextSort(String groupId) {
        return perfGitemDao.findByGroup(groupId).stream()
                .map(PerfGitem::getSortcode).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }

    /**
     * 指标值视图（/design 合并与 /detail 共用，§七 骨架）：
     * [{valuekey,name,valuetype,scale,minval,maxval,unit,options,isassist,isrequired,inputtip}]
     * （isrequired/inputtip 供配置窗"指标定义"卡完整只读回显；isassist 供前端纯收集组判定，
     * 与引擎 hasScorableItem 同口径）。
     */
    public static List<Map<String, Object>> valueViews(List<PerfIvalue> values) {
        List<Map<String, Object>> views = new ArrayList<>();
        for (PerfIvalue v : values) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("valuekey", v.getValuekey());
            view.put("name", v.getName());
            view.put("valuetype", v.getValuetype());
            view.put("scale", v.getScale());
            view.put("minval", v.getMinval());
            view.put("maxval", v.getMaxval());
            view.put("unit", v.getUnit());
            view.put("options", v.getOptions());
            view.put("isassist", v.getIsassist());
            view.put("isrequired", v.getIsrequired());
            view.put("inputtip", v.getInputtip());
            views.add(view);
        }
        return views;
    }

    /** 挂接行→/design 合并视图（实体小写 JSON + indkey/indname/values 合并字段） */
    public static Map<String, Object> designView(PerfGitem item, PerfIndicator indicator,
                                                 List<PerfIvalue> values) {
        JSONObject view = JSON.parseObject(JSON.toJSONString(item));
        view.put("indkey", indicator == null ? null : indicator.getIndkey());
        view.put("indname", indicator == null ? null : indicator.getName());
        //指标库公式（与行内 scoreformula 覆盖列区分键名；R13：覆盖非空优先，否则用此值）
        view.put("indicatorScoreformula", indicator == null ? null : indicator.getScoreformula());
        view.put("values", valueViews(values));
        return view;
    }
}
