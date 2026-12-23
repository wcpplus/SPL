package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 人工票录入值校验（F3-1 M3c，详设 §7.2 四校验）。
 *
 * <p>草稿口（draft）：宇宙/越界/选项三校验，<b>不查必填</b>（草稿允许不完整）；
 * 提交口（submit）在本类 {@link #validateRequired} 追加必填，残票硬拦。
 * 佐证值（ValueDef.assist=true）只做宇宙校验，不参与越界/必填/残票判定。
 *
 * @author farm2-perf
 */
@Component
public class TicketValueValidator {

    /** 错误收集上限（与"前 5 条+等 N 处"折叠口径一致） */
    private static final int MAX_ERRORS = 5;

    private final PerfAttachmentService attachmentService;
    private final PerfIvalueDao ivalueDao;

    public TicketValueValidator(PerfAttachmentService attachmentService, PerfIvalueDao ivalueDao) {
        this.attachmentService = attachmentService;
        this.ivalueDao = ivalueDao;
    }

    /**
     * 取单元可评宇宙，null 安全。注意 getOrDefault 防不住"键存在但值显式为 null"
     * （共填适配器对整组全可评的组会 put 一个 null），那种情况与键缺失同语义=全值可评，
     * 统一回落空 Map，使后续 allowed 恒为 null，避免空指针（真机 NPE 回归）。
     */
    private static Map<String, Set<String>> unitUniverse(
            Map<String, Map<String, Set<String>>> universe, String unitId) {
        Map<String, Set<String>> unitUni = universe.get(unitId);
        return unitUni == null ? Map.of() : unitUni;
    }

    /**
     * 草稿三校验（宇宙/越界/选项）。
     *
     * @param scheme   周期快照
     * @param universe SchemeSnapshotLoader.buildUniverse 产物：unitId→(gitemId→可评 vkey 集)
     * @param unitId   当前评分单元
     * @param items    入参票行
     * @return 错误文案列表（空=通过）
     */
    public List<String> validateDraft(Scheme scheme,
                                      Map<String, Map<String, Set<String>>> universe,
                                      String unitId, List<DraftSaveDto.ItemInput> items) {
        List<String> errors = new ArrayList<>();
        if (items == null) {
            return errors;
        }
        //F3-3 附件型（7）白名单来自活表 perf_ivalue.EXNAMES（快照无此列），无附件指标时零查询
        Map<String, String> exnamesByKey = hasFrozenMeta(scheme) ? loadExnamesFromSnapshot(scheme) : loadExnames(scheme);
        Map<String, Set<String>> unitUni = unitUniverse(universe, unitId);
        for (DraftSaveDto.ItemInput item : items) {
            Scheme.Gitem gitem = scheme.gitemById == null ? null : scheme.gitemById.get(item.getGitemId());
            if (gitem == null || item.getRows() == null) {
                continue;
            }
            Set<String> allowed = unitUni.get(item.getGitemId()); //null=全值可评；空集=只看不填
            for (DraftSaveDto.RowInput row : item.getRows()) {
                if (row.getValues() == null) {
                    continue;
                }
                for (Map.Entry<String, Object> e : row.getValues().entrySet()) {
                    String vk = e.getKey();
                    Object val = e.getValue();
                    if (val == null || (val instanceof String s && StringUtils.isBlank(s))) {
                        continue;
                    }
                    Scheme.ValueDef def = findValueDef(gitem, vk);
                    if (def == null) {
                        addError(errors, "指标[" + gitem.getIndkey() + "]含未定义字段：" + vk);
                        continue;
                    }
                    //宇宙：空集=该单元只看不填，任何值都拦；非空集必须命中
                    if (allowed != null && !allowed.contains(vk)) {
                        addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + vk + "]不在本单元可评范围");
                        continue;
                    }
                    if (Boolean.TRUE.equals(def.isAssist())) {
                        continue;//佐证值不做越界/选项硬校
                    }
                    validateByType(gitem, def, val, errors,
                            exnamesByKey.get(gitem.getIndid() + "|" + vk));
                }
            }
        }
        return errors;
    }

    /** P5 结果阶段专用：附件规则只认冻结快照，旧快照缺辅助元数据时 fail-closed，不回读活表。 */
    public List<String> validateResultDraft(Scheme scheme,
                                            Map<String, Map<String, Set<String>>> universe,
                                            String unitId, List<DraftSaveDto.ItemInput> items) {
        assertFrozenAttachmentMeta(scheme);
        return validateDraft(scheme, universe, unitId, items);
    }

    private void assertFrozenAttachmentMeta(Scheme scheme) {
        for (Scheme.Gitem g : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            for (Scheme.ValueDef def : g.getValues() == null ? List.<Scheme.ValueDef>of() : g.getValues()) {
                if ("7".equals(def.getValuetype()) && !def.isMetaFrozen()) {
                    throw new RuntimeException("周期快照缺少冻结附件规则，请重建周期后再校准：" + g.getIndkey());
                }
            }
        }
    }

    private boolean hasFrozenMeta(Scheme scheme) {
        if (scheme == null || scheme.getGitems() == null) {
            return false;
        }
        return scheme.getGitems().stream().flatMap(g -> g.getValues() == null
                ? java.util.stream.Stream.<Scheme.ValueDef>empty() : g.getValues().stream())
                .anyMatch(Scheme.ValueDef::isMetaFrozen);
    }

    private Map<String, String> loadExnamesFromSnapshot(Scheme scheme) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Scheme.Gitem g : scheme.getGitems()) {
            for (Scheme.ValueDef def : g.getValues() == null ? List.<Scheme.ValueDef>of() : g.getValues()) {
                if ("7".equals(def.getValuetype())) {
                    out.put(g.getIndid() + "|" + def.getValuekey(), def.getExnames());
                }
            }
        }
        return out;
    }

    /**
     * 提交必填校验：每个可评计分值（非佐证、在宇宙内）必须有非空值，任一缺失即残票。
     * 静态指标（dynamicadd≠1）：仅校验静态行（DYNID=NONE）的必填。
     * 动态加行指标（dynamicadd=1）：按每条动态行做行级完整度——已存行（真实 dynitem ID）
     * 与同请求新建行（dynId 空、rowKey 关联）一视同仁，任一行缺宇宙内必填计分值即残票
     * （文案带行号便于定位）；零动态行不拦，保留"空动态行不误拦"原意，
     * 指标项是否出现由 {@link #validateCoverage} 覆盖性核对兜底。
     */
    public List<String> validateRequired(Scheme scheme,
                                         Map<String, Map<String, Set<String>>> universe,
                                         String unitId, List<DraftSaveDto.ItemInput> items) {
        List<String> errors = new ArrayList<>();
        if (items == null) {
            return errors;
        }
        Map<String, Set<String>> unitUni = unitUniverse(universe, unitId);
        for (DraftSaveDto.ItemInput item : items) {
            Scheme.Gitem gitem = scheme.gitemById == null ? null : scheme.gitemById.get(item.getGitemId());
            if (gitem == null || gitem.getValues() == null) {
                continue;
            }
            Set<String> allowed = unitUni.get(item.getGitemId());
            List<Scheme.ValueDef> requiredDefs = new ArrayList<>();
            for (Scheme.ValueDef def : gitem.getValues()) {
                if (Boolean.TRUE.equals(def.isAssist())) {
                    continue;
                }
                if (def.isMetaFrozen() && "0".equals(def.getIsrequired())) {
                    continue;
                }
                if (allowed != null && !allowed.contains(def.getValuekey())) {
                    continue;//不在可评宇宙
                }
                requiredDefs.add(def);
            }
            if ("1".equals(gitem.getDynamicadd())) {
                validateDynamicRows(gitem, item, requiredDefs, errors);
            } else {
                for (Scheme.ValueDef def : requiredDefs) {
                    if (!hasValueOnStaticRow(item, def)) {
                        addError(errors, "指标[" + gitem.getIndkey() + "]必填字段缺失：" + def.getName());
                    }
                }
            }
        }
        return errors;
    }

    /**
     * 动态加行指标的行级完整度：每条动态行（已存行动态 ID 或同请求新建行的 rowKey 关联行）
     * 必须带齐全部必填计分值。仅 NONE 静态行不归本支；行号按入参次序从 1 起；
     * 零动态行直接放行（覆盖性核对另保指标项出现）。
     */
    private void validateDynamicRows(Scheme.Gitem gitem, DraftSaveDto.ItemInput item,
                                     List<Scheme.ValueDef> requiredDefs, List<String> errors) {
        if (item.getRows() == null) {
            return;
        }
        int rowNo = 0;
        for (DraftSaveDto.RowInput row : item.getRows()) {
            if ("NONE".equals(row.getDynId())) {
                continue;//动态指标下的静态行（若有）不归本支；dynId 空的新建行同样校验
            }
            rowNo++;
            //校准链路每个 item 只含单行，内部计数恒为 1，由调用方按 SORTCODE 预算真实行号传入；
            //实时评价整票提交不传 rowNo，沿用入参次序计数
            int displayNo = row.getRowNo() != null ? row.getRowNo() : rowNo;
            for (Scheme.ValueDef def : requiredDefs) {
                if (!rowHasValue(row, def)) {
                    addError(errors, "指标[" + gitem.getIndkey() + "]第" + displayNo + "行必填字段缺失：" + def.getName());
                }
            }
        }
    }

    /**
     * 提交覆盖性核对（代码审查 M1，核销挂账 M5）：本任务组内每个"应评"指标项必须在入参中出现，
     * 防直调 API 传空/裁剪 items 绕过残票硬拦。应评判定与宇宙语义同源：
     * universe 无本单元条目或 gitem 键缺失（null）=全值可评；空集=只看不填，免覆盖；
     * 仅有佐证字段的指标免覆盖（与必填同口径）。字段级必填仍由 {@link #validateRequired} 负责。
     */
    public List<String> validateCoverage(Scheme scheme,
                                         Map<String, Map<String, Set<String>>> universe,
                                         String unitId, String groupId,
                                         List<DraftSaveDto.ItemInput> items) {
        List<String> errors = new ArrayList<>();
        if (scheme.getGitems() == null) {
            return errors;
        }
        Set<String> present = new java.util.HashSet<>();
        if (items != null) {
            for (DraftSaveDto.ItemInput item : items) {
                if (item.getGitemId() != null) {
                    present.add(item.getGitemId());
                }
            }
        }
        Map<String, Set<String>> unitUni = unitUniverse(universe, unitId);
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            if (!groupId.equals(gitem.getGroupId())) {
                continue;
            }
            Set<String> allowed = unitUni.get(gitem.getId());
            //空集=只看不填，本单元无填写义务
            if (allowed != null && allowed.isEmpty()) {
                continue;
            }
            //纯佐证指标无计分值，不产生覆盖义务
            if (isAssistOnly(gitem)) {
                continue;
            }
            if (!present.contains(gitem.getId())) {
                addError(errors, "指标[" + gitem.getIndkey() + "]未提交：本单元应评指标缺失");
            }
        }
        return errors;
    }

    /*--------------------------------- 私有 ---------------------------------*/

    private boolean isAssistOnly(Scheme.Gitem gitem) {
        if (gitem.getValues() == null || gitem.getValues().isEmpty()) {
            return false;
        }
        return gitem.getValues().stream().allMatch(v -> Boolean.TRUE.equals(v.isAssist()));
    }

    private void validateByType(Scheme.Gitem gitem, Scheme.ValueDef def, Object val,
                                List<String> errors, String exnames) {
        String type = def.getValuetype();
        if (("1".equals(type) || "2".equals(type)) && def.isMetaFrozen()
                && def.getValidlen() != null && String.valueOf(val).length() > def.getValidlen()) {
            addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + def.getName() + "]超过长度上限"
                    + def.getValidlen());
        }
        if ("7".equals(type)) {
            //F3-3 D-55：附件值 fail-closed（数组形态/ID 存在且未逻辑删/后缀白名单），错误收口为本指标字段文案
            try {
                attachmentService.validateFileValue(val, exnames);
            } catch (RuntimeException e) {
                addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + def.getName() + "]" + e.getMessage());
            }
        } else if ("3".equals(type) && val instanceof Number num) {
            BigDecimal decimal = new BigDecimal(num.toString());
            if (def.getMinval() != null && decimal.compareTo(def.getMinval()) < 0) {
                addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + def.getName() + "]低于下限" + def.getMinval());
            }
            if (def.getMaxval() != null && decimal.compareTo(def.getMaxval()) > 0) {
                addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + def.getName() + "]超过上限" + def.getMaxval());
            }
        } else if ("11".equals(type)) {
            boolean legal = def.getOptions() != null && def.getOptions().stream()
                    .anyMatch(o -> o.getValue() != null && o.getValue().equals(String.valueOf(val)));
            if (!legal) {
                addError(errors, "指标[" + gitem.getIndkey() + "]字段[" + def.getName() + "]选项值非法：" + val);
            }
        }
    }

    private boolean hasValueOnStaticRow(DraftSaveDto.ItemInput item, Scheme.ValueDef def) {
        if (item.getRows() == null) {
            return false;
        }
        for (DraftSaveDto.RowInput row : item.getRows()) {
            boolean staticRow = row.getDynId() == null || "NONE".equals(row.getDynId());
            if (staticRow && rowHasValue(row, def)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 单行上某值键是否有非空（空白字符串视同缺失）值。
     * F3-3 附件型（7）：空数组视同未填，必须至少含一个文件 ID 才算有值。
     */
    private boolean rowHasValue(DraftSaveDto.RowInput row, Scheme.ValueDef def) {
        if (row.getValues() == null) {
            return false;
        }
        Object v = row.getValues().get(def.getValuekey());
        if (v == null) {
            return false;
        }
        if (v instanceof String s && StringUtils.isBlank(s)) {
            return false;
        }
        if ("7".equals(def.getValuetype()) && v instanceof Collection<?> coll) {
            return !coll.isEmpty();
        }
        return true;
    }

    /**
     * F3-3 批量加载附件型值定义的活表白名单（indid|valuekey → exnames）。
     * 快照 ValueDef 无 exnames 列；无附件指标时返回空 Map 且不查库。
     */
    private Map<String, String> loadExnames(Scheme scheme) {
        if (scheme.getGitems() == null) {
            return Map.of();
        }
        Set<String> indids = new LinkedHashSet<>();
        for (Scheme.Gitem g : scheme.getGitems()) {
            if (g.getIndid() == null || g.getValues() == null) {
                continue;
            }
            if (g.getValues().stream().anyMatch(v -> "7".equals(v.getValuetype()))) {
                indids.add(g.getIndid());
            }
        }
        if (indids.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (PerfIvalue iv : ivalueDao.findByIndids(new ArrayList<>(indids))) {
            out.put(iv.getIndid() + "|" + iv.getValuekey(), iv.getExnames());
        }
        return out;
    }

    private Scheme.ValueDef findValueDef(Scheme.Gitem gitem, String vk) {
        if (gitem.getValues() == null) {
            return null;
        }
        return gitem.getValues().stream().filter(v -> vk.equals(v.getValuekey())).findFirst().orElse(null);
    }

    private void addError(List<String> errors, String message) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(message);
        }
    }
}
