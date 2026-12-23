package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.domain.PerfItypeRel;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.PerfIndicatorDto;
import org.farm2.perf.dto.PerfIndicatorRefDto;
import org.farm2.perf.dto.PerfIvalueDto;
import org.farm2.perf.dto.PerfOptionItem;
import org.farm2.perf.service.PerfIndicatorServiceInter;
import org.farm2.perf.utils.PerfFormulaUtils;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfValueType;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 指标库维护（R23 平权模型）
 * <p>
 * 核心规则（P1-详设 §3.5/§3.6/§3.7，2026-10-24 R23 重构）：
 * ①INDKEY 格式+黑名单+全局唯一，创建后锁定不进编辑白名单；R23 起 INDKEY 仅为锚点，不再进公式；
 * ②指标值 perf_ivalue 同构平权，随指标保存同事务删旧插新；VALUEKEY 小写规则、同指标唯一，
 * 类型 3数字/11选项/1文本/2长文本/4日期/7附件，扩展属性按类型强制清空他型列，至少 1 个值；
 * ③得分四态：空公式+单数字值=录入即得分、空公式+单选项值=选中档分、空公式+≥2 计分值=拒绝、
 * 0 计分值=不计分；非空公式输出唯一得分；公式自身值引用保存期校验（跨指标引用留 P3）；
 * ④删除物理级联 rel/值；perf_gitem 挂接检查 P2-F4 已落地（见本类 delPerfIndicator 的 countByIndid 拦截）；
 * ⑤通用 update 跳过 null：清空类字段由专用 SET NULL 语句兜底。
 * 本批不做启用/停用（STATE 恒 1）、不写 perf_audit/不发事件（P2 挂接期设计）。
 *
 * @author farm2-perf
 */
@Service
public class PerfIndicatorServiceImpl implements PerfIndicatorServiceInter {

    /** 不绑定目标约定值 */
    public static final String TARGET_NONE = "NONE";

    /**
     * 选项默认档分最大小数位：系统默认小数精度 2 位（2026-10-25 由 4 收紧为 2，与等次分数线一致）。
     * 存储列仍为 decimal(18,4)（2 位无需迁移），校验在 2 位即拒绝避免所见≠所存。
     */
    private static final int MAX_OPTION_SCORE_SCALE = 2;
    /** 数字型值小数位数：空值默认位数 / 上限（0=整数） */
    private static final int DEFAULT_VALUE_SCALE = 2;
    private static final int MAX_VALUE_SCALE = 6;

    /** 公式中本指标值引用：{grp.unit.item.indkey.valuekey[.attr]}（五段/六段，R23 锁死语法；R27 起全小写、大小写敏感） */
    private static final Pattern ITEM_REF_PATTERN =
            Pattern.compile("\\{grp\\.unit\\.item\\.([^{}]+?)}");

    @Autowired
    private PerfIndicatorDao perfIndicatorDao;
    @Autowired
    private PerfItypeDao perfItypeDao;
    @Autowired
    private PerfTargetDao perfTargetDao;
    @Autowired
    private PerfIvalueDao perfIvalueDao;
    @Autowired
    private org.farm2.perf.dao.PerfGitemDao perfGitemDao;

    @Override
    public DataResult searchPerfIndicator(DataQuery query) {
        return perfIndicatorDao.queryData(query);
    }

    @Transactional
    @Override
    public String insertPerfIndicator(PerfIndicatorDto dto) {
        PerfIndicator entity = FarmBeanUtils.copyProperties(dto, new PerfIndicator());
        //INDKEY：格式+黑名单+全局唯一（前置友好提示，uk 兜底见 catch）
        PerfKeyValidUtils.validateFormulaKey(dto.getIndkey(), "指标key");
        if (perfIndicatorDao.findByIndkey(dto.getIndkey()) != null) {
            throw new RuntimeException("指标key已被占用:" + dto.getIndkey());
        }
        validateAndNormalize(entity);
        entity.setState("1");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        try {
            perfIndicatorDao.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new RuntimeException("指标key已被占用:" + dto.getIndkey());
        }
        rewriteTypeRel(entity.getId(), dto.getTypeIds());
        List<PerfIvalue> values = rewriteValues(entity.getId(), dto.getValues());
        validateScoreSemantics(entity, values);
        return entity.getId();
    }

    @Transactional
    @Override
    public void editPerfIndicator(String id, PerfIndicatorDto dto) {
        PerfIndicator exist = perfIndicatorDao.findById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("指标不存在:?", id));
        if ("9".equals(exist.getState())) {
            throw new RuntimeException(I18n.msg("指标不存在:?", id));
        }
        PerfIndicator entity = FarmBeanUtils.copyProperties(dto, new PerfIndicator());
        validateAndNormalize(entity);

        //清空类字段需专用 SET NULL（通用 update 跳过 null）；公式在 update 前清，避免用内存旧值回写；
        //文本类在 update 后清（内存已是 null，不会被回写）
        boolean needClearFormula = entity.getScoreformula() == null && exist.getScoreformula() != null;
        boolean needClearTags = entity.getTags() == null && exist.getTags() != null;
        boolean needClearContent = entity.getContent() == null && exist.getContent() != null;
        boolean needClearNote = entity.getNote() == null && exist.getNote() != null;
        if (needClearFormula) {
            perfIndicatorDao.clearScoreFormula(id);
        }

        //白名单更新：INDKEY 创建后锁定；STATE/CTIME/CUSERKEY 不更新
        exist.setName(entity.getName());
        exist.setTargetid(entity.getTargetid());
        exist.setScoreformula(entity.getScoreformula());
        exist.setTags(entity.getTags());
        exist.setContent(entity.getContent());
        exist.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfIndicatorDao.update(exist);

        if (needClearTags) {
            perfIndicatorDao.clearTags(id);
        }
        if (needClearContent) {
            perfIndicatorDao.clearContent(id);
        }
        if (needClearNote) {
            perfIndicatorDao.clearNote(id);
        }
        rewriteTypeRel(id, dto.getTypeIds());
        List<PerfIvalue> values = rewriteValues(id, dto.getValues());
        validateScoreSemantics(exist, values);
    }

    @Transactional
    @Override
    public void delPerfIndicator(String id) {
        PerfIndicator exist = perfIndicatorDao.findById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("指标不存在:?", id));
        if ("9".equals(exist.getState())) {
            throw new RuntimeException(I18n.msg("指标不存在:?", id));
        }
        //挂接引用检查（P2-F4 落地，详设 §七）：被考核项目挂接时拒绝删除
        int attached = perfGitemDao.countByIndid(id);
        if (attached > 0) {
            throw new RuntimeException("指标「" + exist.getName()
                    + "」已被考核项目挂接 " + attached + " 处，请先在考核项目设计中删除对应挂接再删除指标");
        }
        perfIndicatorDao.deleteRel(id);
        perfIvalueDao.deleteByIndid(id);
        perfIndicatorDao.deleteById(id);
    }

    @Transactional
    @Override
    public void unbindTarget(String id) {
        PerfIndicator exist = perfIndicatorDao.findById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("指标不存在:?", id));
        if ("9".equals(exist.getState())) {
            throw new RuntimeException(I18n.msg("指标不存在:?", id));
        }
        if (TARGET_NONE.equals(exist.getTargetid())) {
            return;//已解绑幂等返回
        }
        //专用单条 UPDATE：只改 TARGETID 一列（不读改写全字段，杜绝与并发编辑互相覆盖）
        perfIndicatorDao.unbindTarget(id, FarmTimeTool.getTimeDate14(),
                FarmUserContextLoader.getCurrentUser().getLoginname());
    }

    @Override
    public PerfIndicatorDto getDetail(String id) {
        PerfIndicator entity = perfIndicatorDao.findById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("指标不存在:?", id));
        if ("9".equals(entity.getState())) {
            throw new RuntimeException(I18n.msg("指标不存在:?", id));
        }
        PerfIndicatorDto dto = FarmBeanUtils.copyProperties(entity, new PerfIndicatorDto());
        dto.setTypeIds(perfIndicatorDao.findRelTypeids(id));
        dto.setValues(perfIvalueDao.findByIndid(id).stream().map(this::toValueDto).toList());
        return dto;
    }

    @Override
    public String nextAutoIndkey() {
        //i### 库级 max+1（P2-20）；无现存自动码时从 i001 起
        Long max = perfIndicatorDao.findMaxAutoIndkeyNum();
        return "i" + String.format("%03d", (max == null ? 0 : max) + 1);
    }

    @Transactional
    @Override
    public void batchUpdateTypes(List<String> ids, List<String> typeIds, String mode) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请选择要设置分类的指标");
        }
        boolean append;
        if (BATCH_MODE_APPEND.equals(mode)) {
            append = true;
        } else if (BATCH_MODE_REPLACE.equals(mode)) {
            append = false;
        } else {
            throw new RuntimeException("非法的批量分类模式:" + mode);
        }
        List<String> distinctIds = new ArrayList<>(new LinkedHashSet<>(ids));
        List<String> targetTypes = typeIds == null ? List.of()
                : new ArrayList<>(new LinkedHashSet<>(typeIds));
        if (append && targetTypes.isEmpty()) {
            throw new RuntimeException("追加模式请至少选择一个分类");
        }
        //存在性前置校验：任一指标/分类无效整体回滚（不留下半批写入）
        for (String typeId : targetTypes) {
            PerfItype type = perfItypeDao.findById(typeId);
            if (type == null || "9".equals(type.getState())) {
                throw new RuntimeException("指标分类不存在:" + typeId);
            }
        }
        for (String id : distinctIds) {
            PerfIndicator ind = perfIndicatorDao.findById(id);
            if (ind == null || "9".equals(ind.getState())) {
                throw new RuntimeException(I18n.msg("指标不存在:?", id));
            }
        }
        if (append) {
            //追加：现有归属保留，只补缺；某指标无新增时不触发删旧插新
            for (String id : distinctIds) {
                Set<String> current = new LinkedHashSet<>(perfIndicatorDao.findRelTypeids(id));
                List<String> merged = new ArrayList<>(current);
                for (String typeId : targetTypes) {
                    if (!current.contains(typeId)) {
                        merged.add(typeId);
                    }
                }
                if (merged.size() != current.size()) {
                    rewriteTypeRel(id, merged);
                }
            }
        } else {
            //替换：整体重写（空集合=清空全部归属，rewriteTypeRel 仅物理删旧）
            for (String id : distinctIds) {
                rewriteTypeRel(id, targetTypes);
            }
        }
    }

    /**
     * 分类归属重写：物理删旧 + 插入当前勾选（去重、校验分类存在）。必须与指标保存在同一事务。
     */
    private void rewriteTypeRel(String indid, List<String> typeIds) {
        perfIndicatorDao.deleteRel(indid);
        if (typeIds == null || typeIds.isEmpty()) {
            return;
        }
        for (String typeId : new LinkedHashSet<>(typeIds)) {
            PerfItype type = perfItypeDao.findById(typeId);
            if (type == null || "9".equals(type.getState())) {
                throw new RuntimeException("指标分类不存在:" + typeId);
            }
            PerfItypeRel rel = new PerfItypeRel();
            rel.setIndid(indid);
            rel.setTypeid(typeId);
            rel.setState("1");
            FarmDbFields.initInsertBean(rel, FarmUserContextLoader.getCurrentUser());
            perfIndicatorDao.insertRel(rel);
        }
    }

    /**
     * 指标值重写（R23）：物理删旧 + 按数组顺序插入当前值定义，必须与指标主行同事务。
     * 完成全部值级校验（key/类型/扩展属性/选项清单），SORTCODE 按顺序 1..n。
     */
    private List<PerfIvalue> rewriteValues(String indid, List<PerfIvalueDto> values) {
        perfIvalueDao.deleteByIndid(indid);
        if (values == null || values.isEmpty()) {
            throw new RuntimeException("指标至少要配置一个指标值");
        }
        Set<String> seenKeys = new LinkedHashSet<>();
        List<PerfIvalue> entities = new ArrayList<>();
        int sort = 0;
        for (PerfIvalueDto vd : values) {
            sort++;
            PerfIvalue v = new PerfIvalue();
            v.setIndid(indid);

            //小写规则直接拒绝大写（不归一，给明确报错）；唯一性按小写比较
            String valuekey = StringUtils.trimToEmpty(vd.getValuekey());
            PerfKeyValidUtils.validateValueKey(valuekey, "值key（第" + sort + "行）");
            if (!seenKeys.add(valuekey.toLowerCase())) {
                throw new RuntimeException("值key在同一指标内重复:" + valuekey);
            }
            v.setValuekey(valuekey);

            if (StringUtils.isBlank(vd.getName())) {
                throw new RuntimeException("值名称不能为空（第" + sort + "行）");
            }
            v.setName(vd.getName().trim());

            String vtype = vd.getValuetype();
            if (!PerfValueType.ALL.contains(vtype)) {
                throw new RuntimeException("非法的值类型:" + vtype);
            }
            v.setValuetype(vtype);

            if (PerfValueType.isNumber(vtype)) {
                int scale = normalizeValueScale(vd.getScale(), v.getName());
                v.setScale(scale);
                if (vd.getMinval() != null && vd.getMaxval() != null
                        && vd.getMinval().compareTo(vd.getMaxval()) > 0) {
                    throw new RuntimeException("数值下限不能大于上限（值:" + v.getName() + "）");
                }
                checkBoundScale(vd.getMinval(), scale, "下限", v.getName());
                checkBoundScale(vd.getMaxval(), scale, "上限", v.getName());
                v.setMinval(vd.getMinval());
                v.setMaxval(vd.getMaxval());
                v.setUnit(StringUtils.trimToNull(vd.getUnit()));
            } else if (PerfValueType.isOption(vtype)) {
                v.setOptions(normalizeOptions(vd.getOptions(), v.getName()));
            } else if (PerfValueType.TEXT_LIKE.contains(vtype)) {
                if (vd.getValidlen() != null && vd.getValidlen() <= 0) {
                    throw new RuntimeException("值长度上限须为正整数（值:" + v.getName() + "）");
                }
                v.setValidlen(vd.getValidlen());
            } else if (PerfValueType.FILE.equals(vtype)) {
                v.setExnames(normalizeExnames(vd.getExnames()));
            }
            //日期型无扩展属性；他型扩展列保持 null

            //填写提示全类型通用，空白归一 null（长度由 DTO @Size 拦截）
            v.setInputtip(StringUtils.trimToNull(vd.getInputtip()));
            v.setIsrequired("1".equals(vd.getIsrequired()) ? "1" : "0");
            //佐证值（R27）：仅数字/选项型可标；他型（文本等本就不计分）归一 0
            v.setIsassist("1".equals(vd.getIsassist()) && PerfValueType.SCORABLE.contains(vtype) ? "1" : "0");
            v.setSortcode(sort);
            v.setState("1");
            FarmDbFields.initInsertBean(v, FarmUserContextLoader.getCurrentUser());
            try {
                perfIvalueDao.insert(v);
            } catch (DuplicateKeyException e) {
                //同指标 uk(INDID,VALUEKEY) 兜底（正常已被前置 seenKeys 拦住）
                throw new RuntimeException("值key在同一指标内重复:" + valuekey);
            }
            entities.add(v);
        }
        return entities;
    }

    /**
     * 选项清单归一与校验：≥2 项；label 非空且同值内不重；value=opt_ 短码同值内唯一；
     * score 可空、小数位≤2（系统默认小数精度）。序列化为 [{label,value,score}] JSON 存 OPTIONS 列。
     */
    private String normalizeOptions(List<PerfOptionItem> options, String valueName) {
        if (options == null || options.isEmpty()) {
            throw new RuntimeException("选项型值至少配置 2 个选项（值:" + valueName + "）");
        }
        Set<String> labels = new LinkedHashSet<>();
        Set<String> vals = new LinkedHashSet<>();
        List<PerfOptionItem> normalized = new ArrayList<>();
        for (PerfOptionItem o : options) {
            if (o == null || StringUtils.isBlank(o.getLabel())) {
                throw new RuntimeException("选项显示名不能为空（值:" + valueName + "）");
            }
            String label = o.getLabel().trim();
            if (!labels.add(label)) {
                throw new RuntimeException("选项显示名重复:" + label);
            }
            if (!PerfKeyValidUtils.isValidOptionValue(o.getValue())) {
                throw new RuntimeException("选项存值格式非法（应为 opt_+8位短码）:" + o.getValue());
            }
            if (!vals.add(o.getValue())) {
                throw new RuntimeException("选项存值重复:" + o.getValue());
            }
            if (o.getScore() != null) {
                checkOptionScoreScale(o.getScore(), "默认档分");
            }
            PerfOptionItem item = new PerfOptionItem();
            item.setLabel(label);
            item.setValue(o.getValue());
            item.setScore(o.getScore());
            normalized.add(item);
        }
        if (normalized.size() < 2) {
            throw new RuntimeException("选项型值至少配置 2 个选项（值:" + valueName + "）");
        }
        return FarmJsons.toJson(normalized);
    }

    /** 附件扩展名白名单：trim、去空段、去重、重拼（小写由前端勾选全局白名单保证） */
    private String normalizeExnames(String exnames) {
        if (StringUtils.isBlank(exnames)) {
            return null;
        }
        Set<String> parts = new LinkedHashSet<>();
        for (String p : exnames.split("[,，]")) {
            String t = p.trim().replace(".", "").toLowerCase();
            if (!t.isEmpty()) {
                parts.add(t);
            }
        }
        return parts.isEmpty() ? null : String.join(",", parts);
    }

    /**
     * 得分四态 + 公式自身引用校验（R23；R27 佐证值口径）：
     * 空公式：计分值（数字/选项且非佐证）0 个=不计分、1 个=录入即得分/选中档分、≥2 个拒绝（必须配公式）；
     * 非空公式：0 计分值拒绝；公式中本指标引用（第四段=本 INDKEY）的值 key 必须存在且非佐证值，
     * 裸值仅数字/选项单选，第六段属性限 targetval/baseval/stretchval/unit 且仅数字型值；
     * 跨指标引用（第四段为他指标）在挂接保存、项目体检/发布及方案包校验时补查。
     */
    private void validateScoreSemantics(PerfIndicator entity, List<PerfIvalue> values) {
        long scorable = values.stream()
                .filter(v -> PerfValueType.SCORABLE.contains(v.getValuetype()) && !"1".equals(v.getIsassist()))
                .count();
        String formula = StringUtils.trimToNull(entity.getScoreformula());
        entity.setScoreformula(formula);
        if (formula == null) {
            if (scorable >= 2) {
                throw new RuntimeException("配置了多个数字/选项型计分值时，必须配置得分公式"
                        + "（仅留痕不参与得分的值可标「佐证值」）");
            }
            return;
        }
        if (scorable == 0) {
            throw new RuntimeException("仅文本/日期/附件型值（或仅佐证值）的指标为不计分指标，不能配置得分公式");
        }
        String bareNamespaceError = PerfFormulaUtils.checkBareGrpNamespace(formula);
        if (bareNamespaceError != null) {
            throw new RuntimeException(bareNamespaceError);
        }
        Map<String, PerfIvalue> byKey = new HashMap<>();
        for (PerfIvalue v : values) {
            byKey.put(v.getValuekey(), v);
        }
        Matcher m = ITEM_REF_PATTERN.matcher(formula);
        while (m.find()) {
            String[] segs = m.group(1).split("\\.");
            if (segs.length < 2 || segs.length > 3) {
                throw new RuntimeException("公式参数须为五段式 {grp.unit.item.指标key.值key}（可再挂.targetval等属性）: "
                        + m.group(0));
            }
            //跨指标引用（第四段≠本指标）的存在性 P3 引擎期校验
            if (!segs[0].equalsIgnoreCase(entity.getIndkey())) {
                continue;
            }
            PerfIvalue v = byKey.get(segs[1].toLowerCase());
            if (v == null) {
                throw new RuntimeException("公式引用了当前指标不存在的值:" + segs[1]
                        + "（请用插入函数/参数选择）");
            }
            String attr = segs.length == 3 ? segs[2] : null;
            String valueRefError = PerfFormulaUtils.checkScoreValueRef(v, attr);
            if (valueRefError != null) {
                throw new RuntimeException(valueRefError);
            }
        }
        //P3-F1：翻译+Aviator 编译层（坏算术/方括号/case_range 元数保存期即拦，中文报错）
        try {
            org.farm2.perf.engine.PerfEngines.get().compileChecked(formula);
        } catch (RuntimeException e) {
            throw new RuntimeException(e.getMessage());
        }
    }

    /**
     * 校验并归一（主表字段：枚举默认值/目标存在性/标签与文本归一）。
     * 值级校验在 rewriteValues；公式四态依赖值集合，在值重写后校验。
     */
    private void validateAndNormalize(PerfIndicator entity) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("指标名称不能为空");
        }
        //绑定目标：空归一 NONE，非 NONE 校验存在
        if (StringUtils.isBlank(entity.getTargetid())) {
            entity.setTargetid(TARGET_NONE);
        }
        if (!TARGET_NONE.equals(entity.getTargetid())) {
            PerfTarget target = perfTargetDao.findById(entity.getTargetid());
            if (target == null || "9".equals(target.getState())) {
                throw new RuntimeException("绑定目标不存在:" + entity.getTargetid());
            }
            if ("0".equals(target.getState())) {
                throw new RuntimeException("绑定目标已禁用，不能绑定:" + entity.getTargetid());
            }
        }
        //得分公式 trim（空/非空与值得分四态在值重写后校验）
        entity.setScoreformula(StringUtils.trimToNull(entity.getScoreformula()));
        //自由标签：trim/去空段/去重/重拼（自由文本逗号串，区别于目标标签 key 串）
        entity.setTags(normalizeTags(entity.getTags()));
        //文本空白归一 null
        entity.setContent(StringUtils.defaultIfBlank(entity.getContent(), null));
        entity.setNote(StringUtils.defaultIfBlank(entity.getNote(), null));
    }

    /** domain 值行 → DTO（OPTIONS JSON 反序列化为结构化选项清单） */
    private PerfIvalueDto toValueDto(PerfIvalue v) {
        PerfIvalueDto dto = FarmBeanUtils.copyProperties(v, new PerfIvalueDto());
        if (StringUtils.isNotBlank(v.getOptions())) {
            dto.setOptions(List.of(FarmJsons.toBean(v.getOptions(), PerfOptionItem[].class)));
        }
        return dto;
    }

    /** 选项默认档分：小数位 ≤2（与 OPTIONS.score 口径一致，系统默认小数精度） */
    private void checkOptionScoreScale(BigDecimal val, String label) {
        if (val != null && val.stripTrailingZeros().scale() > MAX_OPTION_SCORE_SCALE) {
            throw new RuntimeException(label + "小数位不能超过2位");
        }
    }

    /** 数字型值小数位数归一：空→默认 2，范围 0~6（0=整数） */
    private int normalizeValueScale(Integer scale, String name) {
        if (scale == null) {
            return DEFAULT_VALUE_SCALE;
        }
        if (scale < 0 || scale > MAX_VALUE_SCALE) {
            throw new RuntimeException("小数位数须为 0~6 的整数（值:" + name + "）");
        }
        return scale;
    }

    /** 区间上下限小数位不得超过该值配置的小数位数（scale=0 即必须为整数） */
    private void checkBoundScale(BigDecimal val, int scale, String label, String name) {
        if (val != null && val.stripTrailingZeros().scale() > scale) {
            throw new RuntimeException(label + "的小数位不能超过 " + scale + " 位（值:" + name + "）");
        }
    }

    @Override
    public Map<String, Integer> countRefProjects(Collection<String> indIds) {
        return perfGitemDao.countRefProjects(indIds);
    }

    /**
     * 引用方案清单拼装：Mapper 返回方案×评价组粒度扁平行，本方法按 PROJECTID 保序分组成方案 DTO。
     * 挂接处数=组明细条数（uk(GROUPID,INDID) 同组同指标唯一）；组名落空（组已删的理论兜底）给中文占位。
     */
    @Override
    public List<PerfIndicatorRefDto> listRefProjects(String indid) {
        List<Map<String, Object>> rows = perfGitemDao.findRefProjectRows(indid);
        Map<String, PerfIndicatorRefDto> indexed = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String projectId = Objects.toString(row.get("PROJECTID"), "");
            if (projectId.isEmpty()) {
                continue;
            }
            PerfIndicatorRefDto dto = indexed.computeIfAbsent(projectId, key -> {
                PerfIndicatorRefDto created = new PerfIndicatorRefDto();
                created.setProjectid(key);
                created.setProjectname(Objects.toString(row.get("PROJECTNAME"), key));
                created.setProkey(Objects.toString(row.get("PROKEY"), ""));
                created.setPubstate(Objects.toString(row.get("PUBSTATE"), "0"));
                created.setGroups(new ArrayList<>());
                return created;
            });
            PerfIndicatorRefDto.GroupRef group = new PerfIndicatorRefDto.GroupRef();
            group.setGroupid(Objects.toString(row.get("GROUPID"), ""));
            Object groupName = row.get("GROUPNAME");
            group.setGroupname(groupName != null ? groupName.toString() : "（评价组已删除）");
            group.setGrouptype(Objects.toString(row.get("GROUPTYPE"), ""));
            dto.getGroups().add(group);
        }
        List<PerfIndicatorRefDto> list = new ArrayList<>(indexed.values());
        list.forEach(dto -> dto.setGitemcount(dto.getGroups().size()));
        return list;
    }

    /** 自由标签逗号串归一：按中英文逗号切分，trim/去空/去重，512 截断，空→null */
    private String normalizeTags(String tags) {
        if (StringUtils.isBlank(tags)) {
            return null;
        }
        Set<String> parts = new LinkedHashSet<>();
        for (String part : tags.split("[,，]")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                parts.add(t);
            }
        }
        if (parts.isEmpty()) {
            return null;
        }
        String joined = String.join(",", parts);
        return joined.length() > 512 ? joined.substring(0, 512) : joined;
    }
}
