package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dto.appeal.PerfAppealDraftRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 申诉历史恢复组装器（端点 16，详设 §7.6/§7 第 7 条）。
 *
 * <p>把版本 AFTERINPUT 快照里的<strong>完整历史输入</strong>与当前工作台票行 diff，
 * 产出一份相对当前状态的草稿变更清单（{@link PerfAppealDraftRequest}）：
 * <ul>
 *   <li>静态票/共填：历史行当前仍在 → 值变更清单；当前已消失 → 报错（静态行不应被物理删）；</li>
 *   <li>动态行当前仍在 → DynUpdate 覆盖值与位次，关联票行走值变更清单；</li>
 *   <li>动态行当前已删 → 按<strong>原真实 DYNID</strong> 重建（DynAdd.restoreDynId），
 *       环评通道值用当前同组同指标同单元模板票承载，共填值走 sharedValue；</li>
 *   <li>当前新增、历史不存在的动态行 → deletedIds（恢复到历史状态意味着移除）；</li>
 *   <li>人员系数不进草稿（申诉 DTO 无 coef 字段，§7.6 系数不随恢复应用）。</li>
 * </ul>
 * 纯函数无 DAO 依赖，行身份保持的最终落库由 {@link PerfCalibrationWriter} 在办结时执行。
 *
 * @author farm2-perf
 */
public final class PerfAppealRestoreAssembler {

    private static final String NONE = "NONE";

    private PerfAppealRestoreAssembler() {
    }

    /**
     * @param afterInput 版本 AFTERINPUT 快照（含 scoreRows/sharedRows/dynItems 三个行集合）
     * @param current    当前考核表工作台视图（handle-view 同构数据）
     * @param sheetId    工单考核表 ID，写入草稿
     */
    public static PerfAppealDraftRequest assemble(Map<String, Object> afterInput,
                                                  PerfCalibrationSheetView current, String sheetId) {
        if (afterInput == null) {
            throw new RuntimeException("历史版本缺少输入快照，无法恢复");
        }
        //旧形状拦截：修复前的评价收口基线（v1）只存引擎输入（votes 等），缺工作台行集合三键；
        //放行会让 historyDyn 恒空、当前动态行全部落入 deletedIds，静默生成全删草稿。显式拒绝并给出路。
        if (!afterInput.containsKey("scoreRows") || !afterInput.containsKey("sharedRows")
                || !afterInput.containsKey("dynItems")) {
            throw new RuntimeException("该历史版本为评价收口基线旧快照，缺少工作台行数据无法恢复，"
                    + "请选择 v2 及以后的版本，或联系受理台改派后重新处理");
        }
        List<Map<String, Object>> historyScores = rows(afterInput, "scoreRows");
        List<Map<String, Object>> historyShared = rows(afterInput, "sharedRows");
        List<Map<String, Object>> historyDyn = rows(afterInput, "dynItems");

        Map<String, PerfCalibrationSheetView.ScoreRow> currentScoreById = new LinkedHashMap<>();
        for (PerfCalibrationSheetView.ScoreRow row : current.getScoreRows()) {
            currentScoreById.put(row.getId(), row);
        }
        Map<String, PerfCalibrationSheetView.SharedRow> currentSharedById = new LinkedHashMap<>();
        for (PerfCalibrationSheetView.SharedRow row : current.getSharedRows()) {
            currentSharedById.put(row.getId(), row);
        }
        Set<String> currentDynIds = new LinkedHashSet<>();
        Map<String, PerfCalibrationSheetView.DynRow> currentDynById = new LinkedHashMap<>();
        for (PerfCalibrationSheetView.DynRow row : current.getDynRows()) {
            currentDynIds.add(row.getId());
            currentDynById.put(row.getId(), row);
        }

        PerfAppealDraftRequest draft = new PerfAppealDraftRequest();
        draft.setSheetId(sheetId);
        Map<String, String> expectedTimes = new LinkedHashMap<>();
        PerfCalibrationRequest.DynOps dynOps = new PerfCalibrationRequest.DynOps();
        dynOps.setAdded(new ArrayList<>());
        dynOps.setUpdated(new ArrayList<>());
        dynOps.setDeletedIds(new ArrayList<>());

        /*---------------- 动态行：更新/按原 ID 重建/删除 三分流 ----------------*/

        Set<String> restoredOrUpdatedDynIds = new LinkedHashSet<>();
        for (Map<String, Object> histDyn : historyDyn) {
            String dynId = str(histDyn, "id");
            if (StringUtils.isBlank(dynId) || NONE.equals(dynId)) {
                continue;
            }
            restoredOrUpdatedDynIds.add(dynId);
            @SuppressWarnings("unchecked")
            Map<String, Object> values = histDyn.get("values") instanceof Map
                    ? (Map<String, Object>) histDyn.get("values") : new LinkedHashMap<>();
            Integer sortcode = histDyn.get("sortcode") == null ? null
                    : Integer.valueOf(String.valueOf(histDyn.get("sortcode")));
            if (currentDynIds.contains(dynId)) {
                PerfCalibrationRequest.DynUpdate update = new PerfCalibrationRequest.DynUpdate();
                update.setDynId(dynId);
                update.setValues(new LinkedHashMap<>(values));
                update.setSortcode(sortcode);
                dynOps.getUpdated().add(update);
                PerfCalibrationSheetView.DynRow currentDyn = currentDynById.get(dynId);
                if (StringUtils.isNotBlank(currentDyn.getEtime())) {
                    expectedTimes.put(dynId, currentDyn.getEtime());
                }
            } else {
                dynOps.getAdded().add(buildRebuildAdd(histDyn, dynId, values, sortcode,
                        historyScores, historyShared, currentScoreById));
            }
        }
        for (String currentDynId : currentDynIds) {
            if (!restoredOrUpdatedDynIds.contains(currentDynId)) {
                //历史没有这行=后加的行，恢复到历史状态需删除
                dynOps.getDeletedIds().add(currentDynId);
            }
        }

        /*---------------- 环评票：静态走变更，动态现存走变更，重建行已随 DynAdd 承载 ----------------*/

        Set<String> rebuildingDynIds = new LinkedHashSet<>();
        for (PerfCalibrationRequest.DynAdd add : dynOps.getAdded()) {
            rebuildingDynIds.add(add.getRestoreDynId());
        }
        for (Map<String, Object> histScore : historyScores) {
            String id = str(histScore, "id");
            String dynId = str(histScore, "dynId");
            if (isDynamic(dynId)) {
                if (rebuildingDynIds.contains(dynId)) {
                    continue; //重建通道值已放进 DynAdd.channelValues
                }
            }
            PerfCalibrationSheetView.ScoreRow currentRow = currentScoreById.get(id);
            if (currentRow == null) {
                throw new RuntimeException("历史环评行「" + id + "」在当前考核表已不存在，无法恢复，请改派或重新评价收口");
            }
            draft.getScoreChanges().add(valueChange(id, histScore));
            if (StringUtils.isNotBlank(currentRow.getEtime())) {
                expectedTimes.put(id, currentRow.getEtime());
            }
        }

        /*---------------- 共填票同口径 ----------------*/

        for (Map<String, Object> histShared : historyShared) {
            String id = str(histShared, "id");
            String dynId = str(histShared, "dynId");
            if (isDynamic(dynId) && rebuildingDynIds.contains(dynId)) {
                continue; //重建共填值已放进 DynAdd.sharedValue
            }
            PerfCalibrationSheetView.SharedRow currentRow = currentSharedById.get(id);
            if (currentRow == null) {
                throw new RuntimeException("历史共填行「" + id + "」在当前考核表已不存在，无法恢复，请改派或重新评价收口");
            }
            draft.getSharedChanges().add(valueChange(id, histShared));
            if (StringUtils.isNotBlank(currentRow.getEtime())) {
                expectedTimes.put(id, currentRow.getEtime());
            }
        }

        draft.setDynOps(dynOps);
        draft.setExpectedInputTimes(expectedTimes);
        return draft;
    }

    /** 按原 DYNID 重建动态行：环评通道值挂当前同组同指标同单元模板票，共填值挂 sharedValue。 */
    private static PerfCalibrationRequest.DynAdd buildRebuildAdd(
            Map<String, Object> histDyn, String dynId, Map<String, Object> values, Integer sortcode,
            List<Map<String, Object>> historyScores, List<Map<String, Object>> historyShared,
            Map<String, PerfCalibrationSheetView.ScoreRow> currentScoreById) {
        String groupId = str(histDyn, "groupId");
        String indkey = str(histDyn, "indkey");
        PerfCalibrationRequest.DynAdd add = new PerfCalibrationRequest.DynAdd();
        add.setRowKey("restore-" + dynId);
        add.setGroupId(groupId);
        add.setIndkey(indkey);
        add.setValues(new LinkedHashMap<>(values));
        add.setSortcode(sortcode);
        add.setRestoreDynId(dynId);

        List<PerfCalibrationRequest.ChannelValue> channels = new ArrayList<>();
        for (Map<String, Object> histScore : historyScores) {
            if (!dynId.equals(str(histScore, "dynId"))) {
                continue;
            }
            String unitId = str(histScore, "unitId");
            String templateId = findTemplateId(currentScoreById, groupId, indkey, unitId);
            PerfCalibrationRequest.ChannelValue channel = new PerfCalibrationRequest.ChannelValue();
            channel.setTemplateId(templateId);
            channel.setValues(valueMap(histScore));
            channels.add(channel);
        }
        add.setChannelValues(channels);

        for (Map<String, Object> histSharedRow : historyShared) {
            if (dynId.equals(str(histSharedRow, "dynId"))) {
                add.setSharedValue(valueMap(histSharedRow));
                break;
            }
        }
        return add;
    }

    /** 当前同组同指标同单元的现存票即通道模板（动态指标每个单元保留模板行）。 */
    private static String findTemplateId(Map<String, PerfCalibrationSheetView.ScoreRow> currentScoreById,
                                         String groupId, String indkey, String unitId) {
        for (PerfCalibrationSheetView.ScoreRow row : currentScoreById.values()) {
            if (groupId.equals(row.getGroupId()) && indkey.equals(row.getIndkey())
                    && unitId.equals(row.getUnitId())) {
                return row.getId();
            }
        }
        throw new RuntimeException("历史动态行的评价单元「" + unitId + "」在当前方案缺少模板票，无法恢复");
    }

    private static PerfCalibrationRequest.ValueChange valueChange(String id, Map<String, Object> histRow) {
        PerfCalibrationRequest.ValueChange change = new PerfCalibrationRequest.ValueChange();
        change.setId(id);
        change.setValues(valueMap(histRow));
        return change;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> valueMap(Map<String, Object> row) {
        return row.get("values") instanceof Map
                ? new LinkedHashMap<>((Map<String, Object>) row.get("values"))
                : new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new RuntimeException("历史版本快照结构异常：" + key);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                out.add((Map<String, Object>) map);
            }
        }
        return out;
    }

    private static boolean isDynamic(String dynId) {
        return StringUtils.isNotBlank(dynId) && !NONE.equals(dynId);
    }

    private static String str(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
