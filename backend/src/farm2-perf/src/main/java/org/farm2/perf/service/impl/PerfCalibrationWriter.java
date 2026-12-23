package org.farm2.perf.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreMapper;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** P5 正式输入专用 Writer：只按真实行 ID 窄写冻行，不创建任务、不整组解冻。 */
@Service
public class PerfCalibrationWriter {

    private final PerfScoreMapper scoreMapper;
    private final PerfSharedScoreMapper sharedScoreMapper;
    private final PerfDynitemMapper dynitemMapper;
    private final PerfAttachmentService attachmentService;

    public PerfCalibrationWriter(PerfScoreMapper scoreMapper, PerfSharedScoreMapper sharedScoreMapper,
                                 PerfDynitemMapper dynitemMapper, PerfAttachmentService attachmentService) {
        this.scoreMapper = scoreMapper;
        this.sharedScoreMapper = sharedScoreMapper;
        this.dynitemMapper = dynitemMapper;
        this.attachmentService = attachmentService;
    }

    /** @return 新增 dynitem 临时 ID → 正式 DYNID */
    public Map<String, String> write(PerfCalibrationDraft draft) {
        Map<String, PerfScore> beforeScores = index(draft.getBeforeScores(), PerfScore::getId);
        Map<String, PerfSharedScore> beforeShared = index(draft.getBeforeShared(), PerfSharedScore::getId);
        Map<String, PerfDynitem> beforeDyn = index(draft.getBeforeDynitems(), PerfDynitem::getId);
        //申诉恢复按原 DYNID 重建的行不参与新 ID 分配（详设 §7：不得把恢复旧行静默变成新 ID 行）
        Set<String> restoreDynIds = requestRestoreDynIds(draft.getRequest());
        Map<String, String> realIds = new LinkedHashMap<>();
        for (PerfDynitem row : draft.getAfterDynitems()) {
            if (!beforeDyn.containsKey(row.getId()) && !restoreDynIds.contains(row.getId())) {
                realIds.put(row.getId(), FarmUUID.getUUID32());
            }
        }
        for (PerfScore row : draft.getAfterScores()) {
            String real = realIds.get(row.getDynid());
            if (real != null) {
                row.setDynid(real);
            }
        }
        for (PerfSharedScore row : draft.getAfterShared()) {
            String real = realIds.get(row.getDynid());
            if (real != null) {
                row.setDynid(real);
            }
        }
        for (PerfDynitem row : draft.getAfterDynitems()) {
            String real = realIds.get(row.getId());
            if (real != null) {
                row.setId(real);
            }
        }

        String sheetId = draft.getSheet().getId();
        String now = FarmTimeTool.getTimeDate14();
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String editor = user == null || user.getLoginname() == null ? "NONE" : user.getLoginname();
        String editorName = user == null ? null : user.getName();
        Set<String> fileKeys = attachmentService.collectFileValueKeys(draft.getScheme());

        List<PerfDynitem> addedDyn = draft.getAfterDynitems().stream()
                .filter(row -> !beforeDyn.containsKey(row.getId())).sorted(dynOrder()).toList();
        for (PerfDynitem row : addedDyn) {
            if (!"NONE".equals(row.getRaterkey()) && !"SHARED".equals(row.getRaterkey())) {
                throw new RuntimeException("校准新增行动态身份只允许 NONE/SHARED");
            }
            requireOne(dynitemMapper.insertCalibrationRow(row), "新增动态行失败");
        }
        for (PerfScore row : draft.getAfterScores()) {
            if (!beforeScores.containsKey(row.getId())) {
                requireOne(scoreMapper.insertCalibrationRow(row), "新增环评通道值失败");
                attachmentService.rebalanceScoreRow(null, row, fileKeys);
            }
        }
        for (PerfSharedScore row : draft.getAfterShared()) {
            if (!beforeShared.containsKey(row.getId())) {
                requireOne(sharedScoreMapper.insertRow(row), "新增共填当前值失败");
                attachmentService.rebalanceSharedRow(null, row, fileKeys);
            }
        }

        Set<String> updatedDynIds = requestDynUpdates(draft.getRequest());
        for (PerfDynitem row : draft.getAfterDynitems()) {
            PerfDynitem before = beforeDyn.get(row.getId());
            if (before != null && updatedDynIds.contains(row.getId())) {
                row.setEtime(now);
                row.setEuserkey(editor);
                requireOne(dynitemMapper.updateCalibrationRow(row, before.getEtime(), now, editor),
                        "动态行已变化，校准提交已回滚");
            }
        }
        Set<String> scoreChangeIds = valueChangeIds(draft.getRequest().getScoreChanges());
        for (PerfScore row : draft.getAfterScores()) {
            PerfScore before = beforeScores.get(row.getId());
            if (before != null && scoreChangeIds.contains(row.getId())) {
                row.setEtime(now);
                row.setEuserkey(editor);
                row.setEusername(editorName);
                requireOne(scoreMapper.updateCalibrationValues(row, before.getEtime(), now, editor, editorName),
                        "环评原始值已变化，校准提交已回滚");
                attachmentService.rebalanceScoreRow(before, row, fileKeys);
            }
        }
        Set<String> sharedChangeIds = valueChangeIds(draft.getRequest().getSharedChanges());
        for (PerfSharedScore row : draft.getAfterShared()) {
            PerfSharedScore before = beforeShared.get(row.getId());
            if (before != null && sharedChangeIds.contains(row.getId())) {
                row.setEtime(now);
                row.setEuserkey(editor);
                row.setEusername(editorName);
                requireOne(sharedScoreMapper.updateCalibrationValues(row, before.getEtime(), now, editor, editorName),
                        "共填原始值已变化，校准提交已回滚");
                attachmentService.rebalanceSharedRow(before, row, fileKeys);
            }
        }

        Set<String> afterScoreIds = draft.getAfterScores().stream().map(PerfScore::getId).collect(Collectors.toSet());
        for (PerfScore before : draft.getBeforeScores()) {
            if (!afterScoreIds.contains(before.getId())) {
                attachmentService.cancelByRows(List.of(before), fileKeys);
                requireOne(scoreMapper.deleteCalibrationById(before.getId(), sheetId), "删除环评通道值失败");
            }
        }
        Set<String> afterSharedIds = draft.getAfterShared().stream().map(PerfSharedScore::getId).collect(Collectors.toSet());
        for (PerfSharedScore before : draft.getBeforeShared()) {
            if (!afterSharedIds.contains(before.getId())) {
                attachmentService.cancelSharedRowAll(before.getId());
                requireOne(sharedScoreMapper.deleteCalibrationById(before.getId(), sheetId), "删除共填当前值失败");
            }
        }
        Set<String> afterDynIds = draft.getAfterDynitems().stream().map(PerfDynitem::getId).collect(Collectors.toSet());
        for (PerfDynitem before : draft.getBeforeDynitems()) {
            if (!afterDynIds.contains(before.getId())) {
                requireOne(dynitemMapper.deleteCalibrationById(before.getId(), sheetId), "删除动态行失败");
            }
        }
        return realIds;
    }

    private static Set<String> valueChangeIds(List<PerfCalibrationRequest.ValueChange> changes) {
        Set<String> ids = new LinkedHashSet<>();
        if (changes != null) {
            for (PerfCalibrationRequest.ValueChange change : changes) {
                ids.add(change.getId());
            }
        }
        return ids;
    }

    /** 收集申诉恢复请求中要求保持原 ID 的动态行 DYNID（正常新增该集合为空）。 */
    private static Set<String> requestRestoreDynIds(PerfCalibrationRequest request) {
        Set<String> ids = new LinkedHashSet<>();
        if (request.getDynOps() != null && request.getDynOps().getAdded() != null) {
            for (PerfCalibrationRequest.DynAdd add : request.getDynOps().getAdded()) {
                if (add != null && add.getRestoreDynId() != null && !add.getRestoreDynId().isBlank()) {
                    ids.add(add.getRestoreDynId().trim());
                }
            }
        }
        return ids;
    }

    private static Set<String> requestDynUpdates(PerfCalibrationRequest request) {
        Set<String> ids = new LinkedHashSet<>();
        if (request.getDynOps() != null && request.getDynOps().getUpdated() != null) {
            for (PerfCalibrationRequest.DynUpdate row : request.getDynOps().getUpdated()) {
                ids.add(row.getDynId());
            }
        }
        return ids;
    }

    private static Comparator<PerfDynitem> dynOrder() {
        return Comparator.comparing(PerfDynitem::getGroupid).thenComparing(PerfDynitem::getIndkey)
                .thenComparing(PerfDynitem::getSortcode, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(PerfDynitem::getId);
    }

    private static <T> Map<String, T> index(List<T> rows, Function<T, String> id) {
        return rows.stream().collect(Collectors.toMap(id, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    private static void requireOne(int rows, String message) {
        if (rows != 1) {
            throw new RuntimeException(message);
        }
    }
}
