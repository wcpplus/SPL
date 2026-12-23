package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.PerfEunitSaveDto;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.service.PerfEunitServiceInter;
import org.farm2.perf.service.PerfWindowDependencyValidator;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfExtractRules;
import org.farm2.perf.utils.PerfFormulaUtils;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfParamJsonUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评分单元维护（P2-F3，详设 §4.4/§5.2/§七）。
 * <p>
 * 2026-10-26 真机拍板：创建一步填全（原"小窗录名/key+面板再配"两段式废弃），
 * 创建与编辑同一入参/同一弹窗，{@link #applyConfig} 为两者共用的唯一校验归一入口。
 * <p>
 * 规则：①只挂同项目评价组（GROUPTYPE=2），PROJECTID 冗余回填；
 * ②UNITKEY 小写规则+保留词，项目内唯一且与 GRPKEY 跨表查重，创建锁定；
 * ③EVALREF 七型完备性、FAILSAFE/匿名按型限制、6 型引用同项目360组勾稽、UNITAGGR 四枚举；
 * ④SHOWUNITS 同项目他单元 UNITKEY 集合校验且不含自身；删单元被 SHOWUNITS 引用拦截；
 * ⑤位次作用域=GROUPID，新增落末位、edit 带 sortcode 走 FarmSortUtils 同组重排、删除收编。
 * 物理删除（uk 物理键，软删撞 uk，同绩效域六表口径）。
 *
 * @author farm2-perf
 */
@Service
public class PerfEunitServiceImpl implements PerfEunitServiceInter {

    private static final Set<String> EVAL_TYPES = Set.of("1", "2", "3", "4", "5", "6", "7");
    /**
     * 共评组（GROUPTYPE=4）允许的通道：人工 1~5 + 7 型数据提取（F7-S4 放开）；
     * 6 型 360 角色组永久禁入普通组（F7 拍板 N3）。
     */
    private static final Set<String> SHARED_EVAL_TYPES = Set.of("1", "2", "3", "4", "5", "7");
    /** 票内汇总枚举（P4-F0 从组下沉；与校验器 ITEM_AGGRS 同源） */
    private static final Set<String> ITEM_AGGRS = Set.of("weighted_sum", "avg", "sum", "formula");
    /** 权重小数位上限（系统默认精度，全线 ≤2） */
    private static final int SCORE_SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfGitemDao perfGitemDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfRaterGroupDao perfRaterGroupDao;
    @Autowired
    private PerfDataRegisterDao perfDataRegisterDao;
    @Autowired
    private PerfWindowDependencyValidator windowDependencyValidator;
    @Autowired
    private org.farm2.perf.service.PerfProjectPubstateServiceInter pubstateService;

    @Override
    public DataResult queryUnits(DataQuery query) {
        return perfEunitDao.queryData(query);
    }

    @Transactional
    @Override
    public PerfEunit addUnit(PerfEunitSaveDto dto) {
        PerfGroup group = getEvalGroup(dto.getGroupid());
        String unitkey = StringUtils.trimToNull(dto.getUnitkey());
        PerfKeyValidUtils.validateShortKey(unitkey, "单元标识");
        checkUnitKeyUnique(group.getProjectid(), unitkey);
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("单元名称不能为空");
        }

        PerfEunit entity = new PerfEunit();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        entity.setProjectid(group.getProjectid());
        entity.setGroupid(group.getId());
        entity.setUnitkey(unitkey);
        entity.setSortcode(nextSort(group.getId()));
        //单单元组默认权重 100（组总分=该单元分，免配置）；多单元时未传=未配（按 0+warning）。
        //共评组（4）无单元权重概念，WEIGHT 恒 NULL，不套默认值
        if (!PerfGroupType.isShared(group.getGrouptype())
                && dto.getWeight() == null && perfEunitDao.findByGroup(group.getId()).isEmpty()) {
            dto.setWeight(HUNDRED);
        }
        //七型/降级/匿名/聚合/只读回显/权重：与编辑同口径校验归一并直接落值（新建无清空场景）
        applyConfig(entity, dto);
        perfEunitDao.insert(entity);
        //F2c-1：窗口依赖全图校验（先落库后校验，违规随事务回滚；三入口同一把尺）
        validateWindowDependencies(group.getProjectid());
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(group.getProjectid());
        return entity;
    }

    @Transactional
    @Override
    public void editUnit(String id, PerfEunitSaveDto dto) {
        PerfEunit exist = getExistingUnit(id);
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("单元名称不能为空");
        }
        String showunitsBefore = exist.getShowunits();
        String ratableBefore = exist.getRatablejson();
        String showValueBefore = exist.getShowvaluejson();
        BigDecimal weightBefore = exist.getWeight();
        String formulaItemBefore = exist.getFormulaItem();
        String windjsonBefore = exist.getWindjson();

        applyConfig(exist, dto);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfEunitDao.update(exist);
        //通用 update 跳过 null 列：清空走专用 SET NULL
        if (showunitsBefore != null && exist.getShowunits() == null) {
            perfEunitDao.clearShowunits(id);
        }
        if (weightBefore != null && exist.getWeight() == null) {
            perfEunitDao.clearWeight(id);
        }
        if (ratableBefore != null && exist.getRatablejson() == null) {
            perfEunitDao.clearRatablejson(id);
        }
        //P4-F0：票内汇总切回枚举时清空 FORMULAITEM（通用 update 跳过 null）
        if (formulaItemBefore != null && exist.getFormulaItem() == null) {
            perfEunitDao.clearFormulaitem(id);
        }
        //P4-echo：取消全部前排单元/清空回显字段时 SET NULL（通用 update 跳过 null）
        if (showValueBefore != null && exist.getShowvaluejson() == null) {
            perfEunitDao.clearShowvaluejson(id);
        }
        //F2c-1：清空评价窗口时 SET NULL（通用 update 跳过 null）
        if (windjsonBefore != null && exist.getWindjson() == null) {
            perfEunitDao.clearWindjson(id);
        }

        //位次：dto.sortcode 非空=目标位次，同组 FarmSortUtils 重排（不传不动）
        if (dto.getSortcode() != null) {
            List<PerfEunit> siblings = new ArrayList<>(perfEunitDao.findByGroup(exist.getGroupid()));
            FarmSortUtils.doSort(siblings, id, dto.getSortcode(),
                    PerfEunit::getId, PerfEunit::getSortcode,
                    PerfEunit::setSortcode, perfEunitDao::update);
        }
        //F2c-1：窗口依赖全图校验（所有写操作完成后统一校验，违规随事务回滚）
        validateWindowDependencies(exist.getProjectid());
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /** F2c-1：全项目窗口依赖校验（单元保存口；三入口同一把尺，§19.3） */
    private void validateWindowDependencies(String projectId) {
        windowDependencyValidator.validateOrThrow(
                perfGroupDao.findAllByProject(projectId),
                perfEunitDao.findAllByProject(projectId));
    }

    @Transactional
    @Override
    public void deleteUnit(String id) {
        PerfEunit exist = getExistingUnit(id);
        //被他单元 SHOWUNITS 引用拦截（同项目扫描，单项目量小）
        List<String> refs = new ArrayList<>();
        for (PerfEunit other : perfEunitDao.findAllByProject(exist.getProjectid())) {
            if (other.getId().equals(id) || StringUtils.isBlank(other.getShowunits())) {
                continue;
            }
            if (JSON.parseArray(other.getShowunits(), String.class).contains(exist.getUnitkey())) {
                refs.add(other.getName());
            }
        }
        if (!refs.isEmpty()) {
            throw new RuntimeException("单元「" + exist.getName() + "」被以下单元设为只读回显，请先解除:"
                    + String.join("、", refs));
        }
        //被本组 CHILD 公式引用拦截（单元 key 形态 {grp.<unitkey>.total}）。
        //P4-F0：指标汇总公式已下沉到单元，其变量面只有 {ind.}/{param.}/{sheet.coef}，不含单元坐标，无需扫
        PerfGroup owner = perfGroupDao.findById(exist.getGroupid());
        String token = "{grp." + exist.getUnitkey() + ".";
        if (owner != null && owner.getFormula() != null && owner.getFormula().contains(token)) {
            throw new RuntimeException("单元「" + exist.getName()
                    + "」被本组公式引用，请先改公式再删除");
        }
        perfEunitDao.deleteById(id);
        //同组位次收编（自愈断号）
        List<PerfEunit> siblings = new ArrayList<>(perfEunitDao.findByGroup(exist.getGroupid()));
        FarmSortUtils.renumber(siblings, PerfEunit::getSortcode,
                PerfEunit::setSortcode, perfEunitDao::update);
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    /**
     * add/edit 共用的全字段校验+归一+赋值（白名单：name/evaltype/evalref/failsafe/showunits/
     * minrater/maxrater/unitaggr/anonymous；UNITKEY/GROUPID/PROJECTID 不经过本方法）。
     */
    private void applyConfig(PerfEunit entity, PerfEunitSaveDto dto) {
        PerfGroup hostGroup = perfGroupDao.findById(entity.getGroupid());
        boolean shared = hostGroup != null && PerfGroupType.isShared(hostGroup.getGrouptype());
        String evaltype = StringUtils.trimToEmpty(dto.getEvaltype());
        if (!EVAL_TYPES.contains(evaltype)) {
            throw new RuntimeException("评价人类型非法（1~7）:" + evaltype);
        }
        //共评组（4）：人工 1~5 + 7 型数据提取（F7-S4）；6 型 360 角色组永久禁入
        if (shared && !SHARED_EVAL_TYPES.contains(evaltype)) {
            throw new RuntimeException("共评组不支持 360评价组(6) 通道，仅支持人工评价通道（1~5）与数据提取(7）:"
                    + evaltype);
        }
        //七型 EVALREF 完备性+归一化（1/2 型恒 NONE；7 型为 EVALREF v3 值级提取配置）
        String evalref = PerfEvalRefUtils.normalize(dto.getEvalref(), evaltype);
        //共评组（4）：隐藏字段走后端白名单中性值/NULL，独立分支赋值后返回，不进环评组票内/回显逻辑
        if (shared) {
            applySharedConfig(entity, dto, evaltype, evalref);
            return;
        }
        //P4-F0：票内汇总（指标→本单元票）从组下沉；非公式场景公式归一 null（编辑清空走专用 SET NULL）。
        //7 型多指标合一张系统票同样走 ITEMAGG，保持开放；UNITAGGR 是票间聚合对单系统票无意义，下面钉死。
        String itemagg = checkItemAggr(dto.getItemagg());
        String formulaItem = checkItemFormula(entity, dto.getFormulaItem(), itemagg);

        String failsafe;
        String anonymous;
        String unitaggr;
        String showunits;
        String showrowlock;
        String showvaluejson;
        if ("7".equals(evaltype)) {
            //F6-4：7 型语义校验（注册行/类型相容/达标率快照/defval 同型）
            validateExtractConfig(entity, evalref, false);
            //FAILSAFE/ANONYMOUS/UNITAGGR 控件隐藏：后端拒收任意入参，钉死规范值
            failsafe = "1";
            anonymous = "0";
            unitaggr = "avg";
            //7 型无人工填写宇宙与前排回显，强制清空（编辑老数据的清空走 editUnit 的 SET NULL 通道）
            showunits = null;
            showrowlock = "0";
            showvaluejson = null;
        } else {
            failsafe = PerfEvalRefUtils.checkFailsafe(dto.getFailsafe(), evaltype);
            anonymous = PerfEvalRefUtils.checkAnonymous(dto.getAnonymous(), evaltype);
            unitaggr = PerfEvalRefUtils.checkUnitAggr(dto.getUnitaggr());
            //P4-F1：6 型引用的 360 组必须在同项目内有效（人数上下限已随组上移，引擎由 Loader 回填）
            if ("6".equals(evaltype)) {
                checkRaterGroupRef(entity.getProjectid(), evalref);
            }
            //只读回显：只能引用【同评价组、位次在本单元之前】的单元（业务顺序：先填的被后填的看到；
            //不跨组；自身天然被位次规则排除）。同组查询顺带校验 UNITKEY 存在性。
            showunits = PerfEvalRefUtils.normalizeShowUnits(dto.getShowunits());
            if (showunits != null) {
                List<String> keys = JSON.parseArray(showunits, String.class);
                Set<String> earlierKeys = perfEunitDao.findByGroup(entity.getGroupid()).stream()
                        .filter(u -> u.getSortcode() < entity.getSortcode())
                        .map(PerfEunit::getUnitkey).collect(Collectors.toSet());
                List<String> illegal = keys.stream().filter(k -> !earlierKeys.contains(k)).toList();
                if (!illegal.isEmpty()) {
                    throw new RuntimeException(
                            "只读回显只允许选择本评价组中排在前面的单元，非法引用:" + String.join(",", illegal));
                }
            }

            //P4-echo 锁行：仅 1/0；置 1 必须配前排回显单元
            showrowlock = "1".equals(StringUtils.trimToNull(dto.getShowrowlock())) ? "1" : "0";
            if ("1".equals(showrowlock) && showunits == null) {
                throw new RuntimeException("「锁定动态行」必须先选择只读回显单元");
            }
            //回显字段归一（与 RATABLEJSON 同构；未配回显单元强制清空）
            showvaluejson = showunits == null ? null
                    : normalizeValueKeyJson(dto.getShowvaluejson(), entity, "回显字段");
            //行公式 echo 引用交叉校验（gitem 保存期只校语法，此处校"源在名单内、字段已勾选回显"）
            checkEchoFormulaRefs(entity, showunits, showvaluejson);
        }

        entity.setName(StringUtils.trimToEmpty(dto.getName()));
        entity.setEvaltype(evaltype);
        entity.setEvalref(evalref);
        entity.setFailsafe(failsafe);
        entity.setAnonymous(anonymous);
        entity.setUnitaggr(unitaggr);
        entity.setItemagg(itemagg);
        entity.setFormulaItem(formulaItem);
        entity.setShowunits(showunits);
        entity.setShowrowlock(showrowlock);
        entity.setShowvaluejson(showvaluejson);
        //F2c-1：评价窗口下沉单元（形状/界/起≤止同一把尺；空白=不配窗；E1/E2 时序由全图校验收口）
        entity.setWindjson(PerfWindowDependencyValidator.normalizeWindjson(dto.getWindjson()));
        entity.setWeight(checkRatio(dto.getWeight()));
        if ("7".equals(evaltype)) {
            //7 型没有人工填写宇宙：RATABLEJSON 强制清空，归属边界只认 EVALREF v3
            entity.setRatablejson(null);
        } else {
            //字段级共填（F4b §5.8）：未改动跳过重校验（纯移位不打回，与 gitem JSON 同口径）
            if (!StringUtils.equals(StringUtils.trimToEmpty(dto.getRatablejson()),
                    StringUtils.trimToEmpty(entity.getRatablejson()))) {
                entity.setRatablejson(normalizeRatablejson(dto.getRatablejson(), entity));
            }
            //F6-5（2026-11-18 拍板放开 D-12）：人工单元可评宇宙不再排斥提取单元接管的指标——
            //所有评价人类型规则一致，数据提取只是自动取数的来源，同指标多单元各出各票、按单元权重合并
        }
    }

    /**
     * 共评组（GROUPTYPE=4）通道配置：隐藏字段由后端白名单钉中性值/NULL，前端入参一律不采信。
     * 第二轮双审查严重项①——UNITAGGR/ITEMAGG/ANONYMOUS 为 NOT NULL 且 DTO 必填，
     * 固定写 avg/weighted_sum/0；仅 WEIGHT/FORMULAITEM 置 NULL；SHOWUNITS 置 NULL、SHOWROWLOCK=0。
     * 保留：1~5 人工通道解析、FAILSAFE 钉跳过、窗口 WINDJSON、字段级分工 RATABLEJSON、
     * 独立只读展示槽 SHOWVALUEJSON（N19，不再依赖 SHOWUNITS，不做 echo 交叉校验）。
     * F7-S4：7 型数据提取通道入组——EVALREF v3 保留并过同源语义校验（附加 skip/动态限制），
     * 无人工填写宇宙与展示槽，RATABLEJSON/SHOWVALUEJSON 强制清空。
     */
    private void applySharedConfig(PerfEunit entity, PerfEunitSaveDto dto, String evaltype, String evalref) {
        entity.setName(StringUtils.trimToEmpty(dto.getName()));
        entity.setEvaltype(evaltype);
        entity.setEvalref(evalref);
        //NOT NULL 三列中性值（DTO @NotBlank 由前端带中性值满足，后端强制覆盖防绕过）
        entity.setFailsafe("1");
        entity.setAnonymous("0");
        entity.setUnitaggr("avg");
        entity.setItemagg("weighted_sum");
        //共评组无单元权重、无票内指标汇总公式：恒 NULL（编辑清空走 editUnit 的 SET NULL 通道）
        entity.setFormulaItem(null);
        entity.setWeight(null);
        //来源回显不适用：SHOWUNITS 恒空、锁行恒 0
        entity.setShowunits(null);
        entity.setShowrowlock("0");
        //评价窗口保留（与环评组同一下沉存储 WINDJSON；7 型以开窗为取数触发锚点）
        entity.setWindjson(PerfWindowDependencyValidator.normalizeWindjson(dto.getWindjson()));
        if ("7".equals(evaltype)) {
            //F7-S4：共评 7 型语义校验（注册行/类型相容 + 共评附加：拒 skip、拒动态指标）
            validateExtractConfig(entity, evalref, true);
            //7 型无人工填写宇宙/只读展示槽，强制清空（编辑老数据的清空走 editUnit 的 SET NULL 通道）
            entity.setShowvaluejson(null);
            entity.setRatablejson(null);
            return;
        }
        //N19：SHOWVALUEJSON 收窄为独立“只读展示值槽”，SHOWUNITS 为空也可存在；不做 echo 公式交叉校验
        entity.setShowvaluejson(normalizeValueKeyJson(dto.getShowvaluejson(), entity, "只读展示值槽"));
        //字段级分工矩阵 RATABLEJSON 保留（共评组多通道分工的主配置）
        if (!StringUtils.equals(StringUtils.trimToEmpty(dto.getRatablejson()),
                StringUtils.trimToEmpty(entity.getRatablejson()))) {
            entity.setRatablejson(normalizeRatablejson(dto.getRatablejson(), entity));
        }
    }

    /** 6 型 EVALREF 引用勾稽：360 组存在、有效且属于同项目（P4-F1） */
    private void checkRaterGroupRef(String projectId, String evalref) {
        String groupId = PerfEvalRefUtils.raterGroupIdOf(evalref);
        if (StringUtils.isBlank(groupId)) {
            throw new RuntimeException("360评价人单元必须选择一个评价人组");
        }
        PerfRaterGroup group = perfRaterGroupDao.findById(groupId);
        if (group == null || !"1".equals(group.getState())) {
            throw new RuntimeException("所选360评价人组不存在或已删除，请重新选择");
        }
        if (!projectId.equals(group.getProjectid())) {
            throw new RuntimeException("360评价人组必须属于本考核项目");
        }
    }

    /*--------------------------------- F6-4 7 型数据提取语义校验 ---------------------------------*/

    /**
     * 7 型 EVALREF v3 保存期语义校验（结构/词汇已由 {@link PerfEvalRefUtils#normalize} 保证）：
     * 挂接与值存在性、仅计分值类型可入池、注册行启用存在、聚合与值类型相容、
     * count_ratio 快照依据、defval 同型/精度/区间。
     * F6-5（2026-11-18 拍板）：D-12 同组唯一归属已放开，同指标允许人工/提取多单元共评，各出各票按单元权重合并。
     * F7-S4：shared=true（共评组宿主）附加两道限制——不支持 skip 空值策略（共评无单元权重可分摊）、
     * 不接管动态指标（系统取数仅产静态行，动态行建行权在第一位人工单元）。
     */
    private void validateExtractConfig(PerfEunit entity, String normalizedEvalref, boolean shared) {
        PerfExtractConfig config = PerfEvalRefUtils.parseExtract(normalizedEvalref);
        Map<String, PerfGitem> liveItems = perfGitemDao.findByGroup(entity.getGroupid()).stream()
                .collect(Collectors.toMap(PerfGitem::getId, g -> g, (a, b) -> a));
        for (String gitemId : config.gitemIds()) {
            PerfGitem gitem = liveItems.get(gitemId);
            if (gitem == null) {
                throw new RuntimeException("数据提取包含已不存在的挂接指标「" + gitemId
                        + "」，请先删除失效行（红行）");
            }
            if (shared && "1".equals(gitem.getDynamicadd())) {
                throw new RuntimeException("共评组数据提取暂不支持动态指标（指标ID「" + gitem.getIndid()
                        + "」），请取消该指标的接管（动态行系统取数后续版本支持）");
            }
            Map<String, PerfIvalue> liveValues = perfIvalueDao.findByIndid(gitem.getIndid()).stream()
                    .collect(Collectors.toMap(PerfIvalue::getValuekey, v -> v, (a, b) -> a));
            for (Map.Entry<String, PerfExtractConfig.ValueConf> e : config.valuesOf(gitemId).entrySet()) {
                String valuekey = e.getKey();
                PerfExtractConfig.ValueConf vc = e.getValue();
                if (shared && vc.missing() == PerfMissingPolicyEnum.SKIP) {
                    throw new RuntimeException("共评组数据提取不支持「跳过」空值策略（共评组无单元权重可分摊），"
                            + "指标ID「" + gitem.getIndid() + "」的值「" + valuekey + "」请改用拦住或给默认值");
                }
                PerfIvalue ivalue = liveValues.get(valuekey);
                if (ivalue == null) {
                    throw new RuntimeException("数据提取勾选了已失效的值「" + valuekey
                            + "」，请先删除失效勾选（红行）");
                }
                if (!PerfDataConstants.REGISTERABLE_VALUE_TYPES.contains(ivalue.getValuetype())) {
                    throw new RuntimeException("仅数字/选项型计分值可入池提取，值「" + ivalue.getName()
                            + "」的类型不支持");
                }
                List<PerfDataRegister> registers =
                        perfDataRegisterDao.listEnabledByIndAndValue(gitem.getIndid(), valuekey);
                if (registers.isEmpty()) {
                    throw new RuntimeException("计分值「" + ivalue.getName()
                            + "」尚无启用的数据注册行，请先到数据注册页登记数据源");
                }
                for (PerfDataRegister reg : registers) {
                    validateRegisterExtraction(reg, ivalue, vc);
                }
            }
        }
    }

    /** 单注册行快照与值级配置的相容性（多主体注册行逐行校，快照漂移在保存期即暴露；规则与启动校验同源） */
    private void validateRegisterExtraction(PerfDataRegister reg, PerfIvalue ivalue,
                                             PerfExtractConfig.ValueConf vc) {
        String error = PerfExtractRules.checkValueAgainstRegister(reg, ivalue, vc);
        if (error != null) {
            throw new RuntimeException(error);
        }
    }

    /**
     * 回显字段归一（P4-echo）：形态同 RATABLEJSON {gitemId:{values:[vkey]}}。
     * 键=本组现存挂接（失效键拒绝）；values=指标现存值 key（全类型；失效值拒绝）；空条目剔除；全空返回 null。
     */
    private String normalizeValueKeyJson(String raw, PerfEunit entity, String label) {
        //回显字段无第三态：空条目剔除
        return normalizeValueKeyJson(raw, entity, label, false);
    }

    /**
     * 同构 JSON 归一（RATABLEJSON/SHOWVALUEJSON 共用）。
     * keepEmptyEntries=false（回显字段）：values 为空的条目剔除，全空返回 null。
     * keepEmptyEntries=true（填写白名单，2026-11-04 拍板三态）：values 为空的条目保留=
     * 该挂接"只看不填"（引擎空集合语义）；调用方传来的整串为空/null 仍返回 null（=未配置=全值可评）；
     * 全条目皆空时原样放行（非 null），由 F6 校验器判"单元整体至少一个可填值"，保存期不拦。
     */
    private String normalizeValueKeyJson(String raw, PerfEunit entity, String label,
                                         boolean keepEmptyEntries) {
        if (StringUtils.isBlank(raw)) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(raw);
        } catch (Exception e) {
            throw new RuntimeException(label + "不是合法 JSON 对象");
        }
        if (obj == null || obj.isEmpty()) {
            return null;
        }
        Map<String, PerfGitem> liveGitems = perfGitemDao.findByGroup(entity.getGroupid()).stream()
                .collect(Collectors.toMap(PerfGitem::getId, g -> g, (a, b) -> a));
        JSONObject out = new JSONObject(new LinkedHashMap<>());
        for (String gitemId : obj.keySet()) {
            PerfGitem gitem = liveGitems.get(gitemId);
            if (gitem == null) {
                throw new RuntimeException(label + "包含已不存在的挂接指标行「" + gitemId
                        + "」，请先删除失效行（红行）后再保存");
            }
            Object rawEntry = obj.get(gitemId);
            if (!(rawEntry instanceof Map)) {
                throw new RuntimeException(label + "格式不合法（应为 {values:[...]}）");
            }
            JSONObject entry = obj.getJSONObject(gitemId);
            Set<String> liveValueKeys = perfIvalueDao.findByIndid(gitem.getIndid()).stream()
                    .map(PerfIvalue::getValuekey).collect(Collectors.toSet());
            List<String> values = new ArrayList<>();
            List<?> rawValues = entry.get("values") instanceof List ? entry.getJSONArray("values") : List.of();
            for (Object v : rawValues) {
                String vkey = v == null ? null : v.toString();
                if (vkey != null && !liveValueKeys.contains(vkey)) {
                    throw new RuntimeException(label + "勾选了已失效的值「" + vkey + "」，请先删除失效勾选（红行）");
                }
                if (vkey != null && !values.contains(vkey)) {
                    values.add(vkey);
                }
            }
            if (values.isEmpty() && !keepEmptyEntries) {
                continue;
            }
            JSONObject norm = new JSONObject(new LinkedHashMap<>());
            norm.put("values", values);
            out.put(gitemId, norm);
        }
        return out.isEmpty() ? null : out.toJSONString();
    }

    /**
     * 行公式 echo 引用交叉校验（P4-echo）：本组动态挂接 AGGRFUNC 行模板中出现的 echo 变量，
     * 值 key 必须在该挂接的回显字段集合内；限定源 {echo.单元key.x} 的单元 key 必须在回显名单内。
     * gitem 保存期不知道单元配置只校语法，此处补语义校验（启动校验器 F6 复核同口径）。
     */
    private void checkEchoFormulaRefs(PerfEunit entity, String showunits, String showvaluejson) {
        Set<String> unitKeys = showunits == null ? Set.of()
                : new java.util.LinkedHashSet<>(JSON.parseArray(showunits, String.class));
        Map<String, Set<String>> echoFields = new LinkedHashMap<>();
        if (StringUtils.isNotBlank(showvaluejson)) {
            try {
                JSONObject obj = JSON.parseObject(showvaluejson);
                for (String gid : obj.keySet()) {
                    Set<String> vks = new java.util.LinkedHashSet<>();
                    JSONArray arr = obj.getJSONObject(gid).getJSONArray("values");
                    if (arr != null) {
                        vks.addAll(arr.toJavaList(String.class));
                    }
                    echoFields.put(gid, vks);
                }
            } catch (Exception ignore) {
                //归一化已保证合法；此处兜底按空处理
            }
        }
        for (PerfGitem gitem : perfGitemDao.findByGroup(entity.getGroupid())) {
            String aggr = StringUtils.trimToEmpty(gitem.getAggrfunc());
            if (!aggr.startsWith("{")) {
                continue;
            }
            String tpl;
            try {
                tpl = JSON.parseObject(aggr).getString("tpl");
            } catch (Exception e) {
                continue;
            }
            Set<String> allowedVkeys = echoFields.getOrDefault(gitem.getId(), Set.of());
            for (org.farm2.perf.utils.PerfGitemJsonUtils.EchoRef ref
                    : org.farm2.perf.utils.PerfGitemJsonUtils.extractEchoRefs(tpl)) {
                if (!allowedVkeys.contains(ref.valueKey())) {
                    throw new RuntimeException("指标「" + gitem.getIndid()
                            + "」的行公式引用了回显值 {" + (ref.unitKey() == null ? "echo." : "echo." + ref.unitKey() + ".")
                            + ref.valueKey() + "…}，请先在该指标的「只读回显」中勾选对应值");
                }
                if (ref.unitKey() != null && !unitKeys.contains(ref.unitKey())) {
                    throw new RuntimeException("行公式回显源单元「" + ref.unitKey()
                            + "」不在只读回显名单内，请先在上方选择该单元");
                }
            }
        }
    }

    /**
     * 字段级共填归一+校验（P2-17/P2-26；2026-11-04 三态拍板）：{gitemId:{values[]}}。
     * <ul>
     * <li>键=本组现存挂接（失效键拒绝，红行人工消解，E7 同口径）；</li>
     * <li>values=该挂接指标现存值 key（失效勾选拒绝）；</li>
     * <li>三态：整串空/缺该键=全值可评；values 非空=白名单；<b>values 空数组=该挂接只看不填</b>
     * （空条目保留，引擎按空集合=不产出项分处理；UI 默认全勾、全勾折叠为缺键）；</li>
     * <li>全条目皆空（单元无任何可填值）保存期放行，由 F6 校验器拦截（允许逐项纯回显）。</li>
     * </ul>
     */
    private String normalizeRatablejson(String raw, PerfEunit entity) {
        return normalizeValueKeyJson(raw, entity, "指标填写模式", true);
    }

    /** 票内汇总枚举（P4-F0 从组下沉）：空按 weighted_sum */
    private String checkItemAggr(String raw) {
        String s = StringUtils.isBlank(raw) ? "weighted_sum" : raw.trim();
        if (!ITEM_AGGRS.contains(s)) {
            throw new RuntimeException("指标汇总方式非法（按权重合计/取平均/累加/公式）:" + s);
        }
        return s;
    }

    /**
     * 指标汇总公式校验（P4-F0，从组服务迁移）：itemagg=formula 时 FORMULAITEM 必填走 ITEM 场景。
     * 上下文按【本单元所属组】装配：本组挂接指标的 INDKEY→值清单；项目参数声明=全项目评价组 PARAMJSON。
     */
    private String checkItemFormula(PerfEunit entity, String raw, String itemagg) {
        if (!"formula".equals(itemagg)) {
            return null;
        }
        String f = StringUtils.trimToNull(raw);
        if (f == null) {
            throw new RuntimeException("指标汇总选了「公式」，公式表达式必填");
        }
        PerfFormulaUtils.Ctx ctx = new PerfFormulaUtils.Ctx();
        Set<String> paramKeys = new java.util.LinkedHashSet<>();
        for (PerfGroup g : perfGroupDao.findAllByProject(entity.getProjectid())) {
            paramKeys.addAll(PerfParamJsonUtils.keys(g.getParamjson()));
        }
        ctx.paramKeys = paramKeys;
        for (PerfGitem gi : perfGitemDao.findByGroup(entity.getGroupid())) {
            for (PerfIndicator ind : perfIndicatorDao.findByIds(List.of(gi.getIndid()))) {
                ctx.valuesByIndKey.put(ind.getIndkey(), perfIvalueDao.findByIndid(gi.getIndid()));
            }
        }
        return PerfFormulaUtils.checkFormula(f, PerfFormulaUtils.Scope.ITEM, ctx);
    }

    /** 单元权重：null=未配；否则 0~100、≤2 位小数（与组权重同口径） */
    private BigDecimal checkRatio(BigDecimal val) {
        if (val == null) {
            return null;
        }
        if (val.stripTrailingZeros().scale() > SCORE_SCALE) {
            throw new RuntimeException("单元权重小数位不能超过 " + SCORE_SCALE + " 位");
        }
        if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(HUNDRED) > 0) {
            throw new RuntimeException("单元权重须在 0~100 之间:" + val);
        }
        return val;
    }

    /** 挂接组：存在、有效、同项目、评价类叶组（环评组 2 / 共评组 4，单元只挂叶组） */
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
            throw new RuntimeException("评分单元只能挂在环评组/共评组下:" + group.getName());
        }
        PerfProject project = perfProjectDao.findById(group.getProjectid());
        FarmExceptionUtils.throwNullEx(project, I18n.msg("考核项目不存在:?", group.getProjectid()));
        if ("9".equals(project.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", group.getProjectid()));
        }
        return group;
    }

    private PerfEunit getExistingUnit(String id) {
        PerfEunit unit = perfEunitDao.findById(id);
        FarmExceptionUtils.throwNullEx(unit, I18n.msg("评分单元不存在:?", id));
        if ("9".equals(unit.getState())) {
            throw new RuntimeException(I18n.msg("评分单元不存在:?", id));
        }
        return unit;
    }

    /** UNITKEY 项目内唯一，且与同项目 GRPKEY 跨表查重（详设 §3.1 同项目互不可重名） */
    private void checkUnitKeyUnique(String projectId, String unitkey) {
        PerfEunit dup = perfEunitDao.findByProjectAndUnitKey(projectId, unitkey);
        if (dup != null) {
            throw new RuntimeException("单元标识在本项目已存在:" + unitkey);
        }
        PerfGroup grpDup = perfGroupDao.findByProjectAndGrpKey(projectId, unitkey);
        if (grpDup != null) {
            throw new RuntimeException("单元标识与本项目分组标识重名:" + unitkey);
        }
    }

    /** 落同组末位：max(SORTCODE)+1 */
    private int nextSort(String groupId) {
        return perfEunitDao.findByGroup(groupId).stream()
                .map(PerfEunit::getSortcode).filter(java.util.Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }
}
