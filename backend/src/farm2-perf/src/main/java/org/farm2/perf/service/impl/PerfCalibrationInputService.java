package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** P5 校准输入装载、白名单校验和显式动态行草稿。预览只读，正式提交由专用 Writer 落库。 */
@Service
public class PerfCalibrationInputService {

    /**
     * dynitem 必填校验的虚拟单元键：动态行本体不带单元列，属主单元经引用票反查后，
     * 其可评宇宙挂在该键下传给校验器，不会与任何真实 unitId 相撞。
     */
    private static final String DYN_OWNER_SCOPE = "CALIB_DYN_OWNER";

    private final PerfScoreMapper scoreMapper;
    private final PerfSharedScoreDao sharedScoreDao;
    private final PerfDynitemMapper dynitemMapper;
    private final PerfEunitDao eunitDao;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final TicketValueValidator valueValidator;
    private final PerfAttachmentService attachmentService;

    public PerfCalibrationInputService(PerfScoreMapper scoreMapper, PerfSharedScoreDao sharedScoreDao,
                                       PerfDynitemMapper dynitemMapper, PerfEunitDao eunitDao,
                                       SchemeSnapshotLoader schemeSnapshotLoader,
                                       TicketValueValidator valueValidator, PerfAttachmentService attachmentService) {
        this.scoreMapper = scoreMapper;
        this.sharedScoreDao = sharedScoreDao;
        this.dynitemMapper = dynitemMapper;
        this.eunitDao = eunitDao;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.valueValidator = valueValidator;
        this.attachmentService = attachmentService;
    }

    /** 动态行写锁作用域，调用方按 groupId+indkey 排序后逐组锁。 */
    public List<String> dynScopes(PerfCalibrationRequest request) {
        Set<String> scopes = new LinkedHashSet<>();
        PerfCalibrationRequest.DynOps ops = ops(request);
        for (PerfCalibrationRequest.DynAdd row : ops.getAdded()) {
            scopes.add(row.getGroupId() + "|" + row.getIndkey());
        }
        return scopes.stream().sorted().toList();
    }

    /** 已存行动态操作的作用域必须在准备草稿前按真实行补齐。 */
    public List<String> existingDynScopes(PerfCycle cycle, PerfSheet sheet, PerfCalibrationRequest request) {
        Set<String> scopes = new LinkedHashSet<>(dynScopes(request));
        Set<String> ids = new LinkedHashSet<>();
        for (PerfCalibrationRequest.DynUpdate row : ops(request).getUpdated()) {
            ids.add(row.getDynId());
        }
        ids.addAll(ops(request).getDeletedIds());
        if (!ids.isEmpty()) {
            for (PerfDynitem row : dynitemMapper.listBySheet(cycle.getId(), sheet.getId())) {
                if (ids.contains(row.getId())) {
                    scopes.add(row.getGroupid() + "|" + row.getIndkey());
                }
            }
        }
        return scopes.stream().sorted().toList();
    }

    public void lockDynScopes(PerfCycle cycle, PerfSheet sheet, List<String> scopes) {
        for (String scope : scopes) {
            int split = scope.indexOf('|');
            dynitemMapper.listByScopeForUpdate(cycle.getId(), sheet.getId(),
                    scope.substring(0, split), scope.substring(split + 1));
        }
    }

    /** 周期→sheet→动态作用域之后锁原始值行，顺序与结果写口一致。 */
    public void lockInputs(String sheetId) {
        scoreMapper.lockSubmittedBySheet(sheetId);
        sharedScoreDao.lockBySheet(sheetId);
    }

    /** 组装全量内存输入。strict=true 时要求每个被改/删既有行都带匹配 ETIME。 */
    public PerfCalibrationDraft prepare(PerfCycle cycle, PerfSheet sheet, Scheme scheme,
                                        PerfCalibrationRequest request, boolean strict) {
        Objects.requireNonNull(request, "校准草稿不能为空");
        if (!sheet.getId().equals(request.getSheetId())) {
            throw new RuntimeException("校准目标考核表不一致");
        }
        validateCoef(request.getCoef());
        PerfCalibrationDraft draft = new PerfCalibrationDraft();
        draft.setSheet(sheet);
        draft.setScheme(scheme);
        draft.setRequest(request);
        draft.setBeforeCoef(sheet.getCoef() == null ? BigDecimal.ONE : sheet.getCoef());
        draft.setBeforeScores(scoreMapper.listSubmittedBySheet(sheet.getId()));
        draft.setBeforeShared(sharedScoreDao.listBySheet(sheet.getId()));
        draft.setBeforeDynitems(listDynitems(cycle.getId(), sheet.getId(), scheme));
        draft.setAfterScores(copyList(draft.getBeforeScores(), PerfScore.class));
        draft.setAfterShared(copyList(draft.getBeforeShared(), PerfSharedScore.class));
        draft.setAfterDynitems(copyList(draft.getBeforeDynitems(), PerfDynitem.class));

        Map<String, PerfScore> scoreById = index(draft.getAfterScores(), PerfScore::getId);
        Map<String, PerfSharedScore> sharedById = index(draft.getAfterShared(), PerfSharedScore::getId);
        Map<String, PerfDynitem> dynById = index(draft.getAfterDynitems(), PerfDynitem::getId);
        Map<String, PerfScore> originalScores = index(draft.getBeforeScores(), PerfScore::getId);
        Map<String, PerfSharedScore> originalShared = index(draft.getBeforeShared(), PerfSharedScore::getId);
        Map<String, PerfDynitem> originalDyn = index(draft.getBeforeDynitems(), PerfDynitem::getId);
        Set<String> scoreChanges = new LinkedHashSet<>();
        Set<String> sharedChanges = new LinkedHashSet<>();

        for (PerfCalibrationRequest.ValueChange change : safe(request.getScoreChanges())) {
            if (change == null || change.getId() == null || !scoreChanges.add(change.getId())) {
                throw new RuntimeException("环评值修改行重复或缺少行 ID");
            }
            PerfScore row = required(scoreById, change.getId(), "环评值行不存在或不属于本考核表");
            PerfScore original = originalScores.get(change.getId());
            assertExpected(request, original, strict);
            assertEditableScore(scheme, row);
            row.setValuesjson(JSON.toJSONString(safeValues(change.getValues())));
        }
        for (PerfCalibrationRequest.ValueChange change : safe(request.getSharedChanges())) {
            if (change == null || change.getId() == null || !sharedChanges.add(change.getId())) {
                throw new RuntimeException("共填值修改行重复或缺少行 ID");
            }
            PerfSharedScore row = required(sharedById, change.getId(), "共填值行不存在或不属于本考核表");
            assertExpected(request, originalShared.get(change.getId()), strict);
            assertEditableShared(scheme, row);
            row.setValuesjson(JSON.toJSONString(safeValues(change.getValues())));
        }

        PerfCalibrationRequest.DynOps ops = ops(request);
        Set<String> deleted = new LinkedHashSet<>();
        for (String id : ops.getDeletedIds()) {
            if (id == null || id.isBlank() || "NONE".equals(id) || !deleted.add(id)) {
                throw new RuntimeException("动态行删除清单含空行、静态行或重复 ID");
            }
            PerfDynitem row = required(dynById, id, "待删除动态行不存在或不属于本考核表");
            assertExpected(request, originalDyn.get(id), strict);
            assertDynamic(scheme, row.getGroupid(), row.getIndkey());
        }
        Set<String> updated = new LinkedHashSet<>();
        for (PerfCalibrationRequest.DynUpdate change : safe(ops.getUpdated())) {
            if (change == null || change.getDynId() == null || !updated.add(change.getDynId())
                    || deleted.contains(change.getDynId())) {
                throw new RuntimeException("动态行修改重复，或同一行同时修改和删除");
            }
            PerfDynitem row = required(dynById, change.getDynId(), "待修改动态行不存在或不属于本考核表");
            assertExpected(request, originalDyn.get(change.getDynId()), strict);
            assertDynamic(scheme, row.getGroupid(), row.getIndkey());
            row.setValuesjson(JSON.toJSONString(safeValues(change.getValues())));
            row.setSortcode(change.getSortcode());
        }

        Set<String> rowKeys = new LinkedHashSet<>();
        String now = FarmTimeTool.getTimeDate14();
        for (PerfCalibrationRequest.DynAdd add : safe(ops.getAdded())) {
            if (add == null || add.getRowKey() == null || add.getRowKey().isBlank()
                    || !rowKeys.add(add.getRowKey())) {
                throw new RuntimeException("新增动态行缺少唯一 rowKey");
            }
            Scheme.Gitem gitem = assertDynamic(scheme, add.getGroupId(), add.getIndkey());
            //申诉恢复：按历史真实 DYNID 重建被删行；正常新增走新 UUID（详设 §7 恢复保持行身份）
            String tempId = StringUtils.isNotBlank(add.getRestoreDynId())
                    ? add.getRestoreDynId().trim() : FarmUUID.getUUID32();
            PerfDynitem dyn = new PerfDynitem();
            FarmDbFields.initInsertBean(dyn, FarmUserContextLoader.getCurrentUser());
            dyn.setId(tempId);
            dyn.setCycleid(cycle.getId());
            dyn.setSheetid(sheet.getId());
            dyn.setGroupid(add.getGroupId());
            dyn.setIndkey(add.getIndkey());
            dyn.setValuesjson(JSON.toJSONString(safeValues(add.getValues())));
            dyn.setSortcode(add.getSortcode());
            dyn.setRowstate("2");
            boolean shared = isShared(scheme, add.getGroupId());
            dyn.setRaterkey(shared ? "SHARED" : "NONE");
            draft.getAfterDynitems().add(dyn);
            draft.getRowKeyByTempId().put(tempId, add.getRowKey());
            if (shared) {
                PerfSharedScore row = new PerfSharedScore();
                initScoreRow(row, cycle, sheet, now);
                row.setId(FarmUUID.getUUID32());
                row.setGroupid(add.getGroupId());
                row.setIndkey(add.getIndkey());
                row.setDynid(tempId);
                row.setValuesjson(JSON.toJSONString(safeValues(add.getSharedValue())));
                row.setModjson("{}");
                row.setSrctype("1");
                row.setSrcids("");
                draft.getAfterShared().add(row);
            } else {
                addScoreChannels(cycle, sheet, scheme, add, tempId, draft, now);
            }
        }

        if (!deleted.isEmpty()) {
            int scoreCount = (int) draft.getAfterScores().stream().filter(r -> deleted.contains(r.getDynid())).count();
            int sharedCount = (int) draft.getAfterShared().stream().filter(r -> deleted.contains(r.getDynid())).count();
            for (String id : deleted) {
                draft.getDeletionWarnings().add("删除动态行将连带删除该行的全部通道值与附件归属");
            }
            if (scoreCount + sharedCount > 0) {
                draft.getDeletionWarnings().add("本次共删除 " + scoreCount + " 条环评通道值、"
                        + sharedCount + " 条共填当前值");
            }
            draft.getAfterScores().removeIf(r -> deleted.contains(r.getDynid()));
            draft.getAfterShared().removeIf(r -> deleted.contains(r.getDynid()));
            draft.getAfterDynitems().removeIf(r -> deleted.contains(r.getId()));
        }

        validateValues(draft, scoreChanges, sharedChanges);
        if (strict && !draft.getCompletenessErrors().isEmpty()) {
            throw new RuntimeException("校准内容未填齐：" + String.join("；", draft.getCompletenessErrors()));
        }
        draft.setChanged(hasChanges(draft));
        return draft;
    }

    /** GET 编辑视图：只返回服务端真实行 ID；匿名单元评价人身份在服务端抹除。 */
    public void fillView(PerfCalibrationSheetView view, PerfCycle cycle, PerfSheet sheet, Scheme scheme) {
        List<PerfScore> scores = scoreMapper.listSubmittedBySheet(sheet.getId());
        List<PerfSharedScore> shared = sharedScoreDao.listBySheet(sheet.getId());
        Map<String, Integer> anonymousChannels = new LinkedHashMap<>();
        for (PerfScore row : scores) {
            Scheme.Unit unit = unit(scheme, row.getUnitid());
            PerfCalibrationSheetView.ScoreRow out = new PerfCalibrationSheetView.ScoreRow();
            out.setId(row.getId());
            out.setGroupId(row.getGroupid());
            out.setUnitId(row.getUnitid());
            out.setUnitName(unit == null ? row.getUnitid() : unit.getName());
            boolean anonymous = unit != null && "1".equals(unit.getAnonymous());
            String actualChannel = row.getUnitid() + "|" + row.getRaterkey();
            String channelKey = actualChannel;
            if (anonymous) {
                Integer sequence = anonymousChannels.computeIfAbsent(actualChannel, key -> anonymousChannels.size() + 1);
                channelKey = row.getUnitid() + "|ANON_" + sequence;
            }
            out.setChannelKey(channelKey);
            out.setRaterKey(anonymous ? null : row.getRaterkey());
            out.setIndkey(row.getIndkey());
            out.setDynId(row.getDynid());
            out.setEtime(row.getEtime());
            out.setReadOnly(unit != null && "7".equals(unit.getEvaltype()));
            out.setValues(PerfScoreValues.parse(row.getValuesjson()));
            view.getScoreRows().add(out);
        }
        for (PerfSharedScore row : shared) {
            PerfCalibrationSheetView.SharedRow out = new PerfCalibrationSheetView.SharedRow();
            out.setId(row.getId());
            out.setGroupId(row.getGroupid());
            out.setIndkey(row.getIndkey());
            out.setDynId(row.getDynid());
            out.setEtime(row.getEtime());
            out.setModjson(row.getModjson());
            out.setReadOnly("2".equals(row.getSrctype()));
            out.setValues(PerfScoreValues.parse(row.getValuesjson()));
            view.getSharedRows().add(out);
        }
        for (PerfDynitem row : listDynitems(cycle.getId(), sheet.getId(), scheme)) {
            PerfCalibrationSheetView.DynRow out = new PerfCalibrationSheetView.DynRow();
            out.setId(row.getId());
            out.setGroupId(row.getGroupid());
            out.setIndkey(row.getIndkey());
            out.setEtime(row.getEtime());
            out.setSortcode(row.getSortcode());
            out.setRowstate(row.getRowstate());
            out.setRowKind("SHARED".equals(row.getRaterkey()) ? "SHARED" : "NONE");
            out.setValues(PerfScoreValues.parse(row.getValuesjson()));
            view.getDynRows().add(out);
        }
        Set<String> fileKeys = attachmentService.collectFileValueKeys(scheme);
        view.getFileMetas().put("score", attachmentService.resolveRowMetas(scores, fileKeys));
        view.getFileMetas().put("shared", attachmentService.resolveSharedRowMetas(shared, fileKeys));
        fillSharedChannels(view, scheme);
    }

    /**
     * 共评组填写通道装配（工作台与评价期共填窗对齐的唯一后端事实源）：
     * 每个 4 型组按活表 perf_eunit 位次列出全部评价人通道，宇宙复用 SchemeSnapshotLoader
     * （与评价期 buildUniverse 同一实现），第一通道判定同 PerfSharedServiceImpl.isFirstUnit。
     */
    private void fillSharedChannels(PerfCalibrationSheetView view, Scheme scheme) {
        if (scheme.getGroups() == null || scheme.getUnits() == null) {
            return;
        }
        Map<String, Map<String, Set<String>>> unitUniverse = schemeSnapshotLoader.buildUniverse(scheme);
        Map<String, Scheme.Unit> unitById = scheme.getUnits().stream()
                .collect(Collectors.toMap(Scheme.Unit::getId, Function.identity(), (a, b) -> a));
        for (Scheme.Group group : scheme.getGroups()) {
            if (!"4".equals(group.getGrouptype())) {
                continue;
            }
            List<PerfEunit> liveUnits = eunitDao.findByGroup(group.getId());
            for (int i = 0; i < liveUnits.size(); i++) {
                PerfEunit live = liveUnits.get(i);
                Scheme.Unit configured = unitById.get(live.getId());
                PerfCalibrationSheetView.SharedChannel channel = new PerfCalibrationSheetView.SharedChannel();
                channel.setGroupId(group.getId());
                channel.setGroupName(group.getName());
                channel.setUnitId(live.getId());
                channel.setUnitName(configured != null && StringUtils.isNotBlank(configured.getName())
                        ? configured.getName() : live.getName());
                channel.setFirstChannel(i == 0);
                //缺省=null 表达整通道全可评（三态语义），与评价期 SharedViewDto.universe 一致
                channel.setUniverse(unitUniverse.get(live.getId()));
                channel.setShowValues(configured == null ? null : configured.getShowValues());
                view.getSharedChannels().add(channel);
            }
        }
    }

    private void addScoreChannels(PerfCycle cycle, PerfSheet sheet, Scheme scheme,
                                  PerfCalibrationRequest.DynAdd add, String tempId,
                                  PerfCalibrationDraft draft, String now) {
        Map<String, PerfScore> templates = new LinkedHashMap<>();
        for (PerfScore row : draft.getBeforeScores()) {
            if (!add.getGroupId().equals(row.getGroupid()) || !add.getIndkey().equals(row.getIndkey())) {
                continue;
            }
            Scheme.Unit unit = unit(scheme, row.getUnitid());
            if (unit != null && "7".equals(unit.getEvaltype())) {
                continue;
            }
            templates.putIfAbsent(row.getId(), row);
        }
        List<PerfCalibrationRequest.ChannelValue> channelValues = safe(add.getChannelValues());
        if (channelValues.isEmpty()) {
            throw new RuntimeException("新增环评行动态至少指定一个目标任务通道");
        }
        Set<String> usedTemplates = new LinkedHashSet<>();
        for (PerfCalibrationRequest.ChannelValue value : channelValues) {
            if (value == null || value.getTemplateId() == null || value.getTemplateId().isBlank()
                    || !usedTemplates.add(value.getTemplateId())) {
                throw new RuntimeException("新增行通道值重复或缺少模板行 ID");
            }
            PerfScore template = templates.get(value.getTemplateId());
            if (template == null) {
                throw new RuntimeException("新增行通道模板不属于该指标，或属于只读数据提取通道");
            }
            PerfScore row = new PerfScore();
            initScoreRow(row, cycle, sheet, now);
            row.setId(FarmUUID.getUUID32());
            row.setGroupid(template.getGroupid());
            row.setUnitid(template.getUnitid());
            row.setIndkey(template.getIndkey());
            row.setRaterkey(template.getRaterkey());
            row.setDynid(tempId);
            row.setValuesjson(JSON.toJSONString(safeValues(value.getValues())));
            row.setSrcids("");
            draft.getAfterScores().add(row);
        }
    }

    private void validateValues(PerfCalibrationDraft draft, Set<String> scoreChanges, Set<String> sharedChanges) {
        Scheme scheme = draft.getScheme();
        Map<String, Map<String, Set<String>>> universe = schemeSnapshotLoader.buildUniverse(scheme);
        Map<String, Map<String, Set<String>>> sharedUniverse =
                schemeSnapshotLoader.buildSharedUniverse(scheme, universe);
        Set<String> addedScoreIds = draft.getAfterScores().stream().map(PerfScore::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        addedScoreIds.removeAll(draft.getBeforeScores().stream().map(PerfScore::getId).toList());
        for (PerfScore row : draft.getAfterScores()) {
            if (!scoreChanges.contains(row.getId()) && !addedScoreIds.contains(row.getId())) {
                continue;
            }
            int rowNo = displayRowNo(draft, row.getGroupid(), row.getUnitid(), row.getIndkey(), row.getDynid());
            DraftSaveDto.ItemInput item = item(scheme, row.getGroupid(), row.getIndkey(), row.getDynid(),
                    PerfScoreValues.parse(row.getValuesjson()), rowNo);
            List<String> errors = valueValidator.validateResultDraft(scheme, universe, row.getUnitid(), List.of(item));
            if (!errors.isEmpty()) {
                throw new RuntimeException("环评内容校验未通过：" + String.join("；", errors));
            }
            draft.addCompletenessErrors(valueValidator.validateRequired(
                    scheme, universe, row.getUnitid(), List.of(item)));
        }
        Set<String> addedSharedIds = draft.getAfterShared().stream().map(PerfSharedScore::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        addedSharedIds.removeAll(draft.getBeforeShared().stream().map(PerfSharedScore::getId).toList());
        for (PerfSharedScore row : draft.getAfterShared()) {
            if (!sharedChanges.contains(row.getId()) && !addedSharedIds.contains(row.getId())) {
                continue;
            }
            Map<String, Map<String, Set<String>>> adapter = new LinkedHashMap<>();
            //整组全可评时 buildSharedUniverse 不含该组键，get 返 null；不得把 null 塞进适配器，
            //否则校验器 getOrDefault 取到显式 null 再 .get 会 NPE。留空=校验器按全值可评处理。
            Map<String, Set<String>> groupUniverse = sharedUniverse.get(row.getGroupid());
            if (groupUniverse != null) {
                adapter.put(row.getGroupid(), groupUniverse);
            }
            DraftSaveDto.ItemInput item = item(scheme, row.getGroupid(), row.getIndkey(), row.getDynid(),
                    PerfScoreValues.parse(row.getValuesjson()));
            List<String> errors = valueValidator.validateResultDraft(scheme, adapter, row.getGroupid(), List.of(item));
            if (!errors.isEmpty()) {
                throw new RuntimeException("共填内容校验未通过：" + String.join("；", errors));
            }
            draft.addCompletenessErrors(valueValidator.validateRequired(
                    scheme, adapter, row.getGroupid(), List.of(item)));
        }
        Set<String> originalDynIds = draft.getBeforeDynitems().stream().map(PerfDynitem::getId).collect(Collectors.toSet());
        for (PerfDynitem row : draft.getAfterDynitems()) {
            PerfDynitem before = draft.getBeforeDynitems().stream().filter(r -> r.getId().equals(row.getId()))
                    .findFirst().orElse(null);
            if (originalDynIds.contains(row.getId()) && before != null
                    && Objects.equals(before.getValuesjson(), row.getValuesjson())) {
                continue;
            }
            // 行本体不带单元列，先反查属主单元：行号按首个属主单元内同指标 SORTCODE 位次计算，
            // 与票级防线、界面行序同源（镜像单元位次同构）；无属主票时回退 1
            List<String> owners = ownerUnitIds(draft, row);
            Integer rowNo = owners.isEmpty() ? null
                    : displayRowNo(draft, row.getGroupid(), owners.get(0), row.getIndkey(), row.getId());
            DraftSaveDto.ItemInput item = item(scheme, row.getGroupid(), row.getIndkey(), row.getId(),
                    PerfScoreValues.parse(row.getValuesjson()), rowNo);
            // 类型/越界/选项/附件合法性与宇宙无关，维持全字段 fail-closed
            List<String> errors = valueValidator.validateResultDraft(scheme, Map.of(), "NONE", List.of(item));
            if (!errors.isEmpty()) {
                throw new RuntimeException("动态行内容校验未通过：" + String.join("；", errors));
            }
            // 必填只能按"拥有该行的评价单元"的可评宇宙校验：dynitem 不带单元列，空宇宙会被校验器当成
            // 全字段必填，误要求窄宇宙单元（如主管只评两个评分值）补齐前排单元负责的工作内容/附件等字段。
            // 无属主票（共填行/孤立行）返回 null，本层免必填——共填另有 shared 校验闸、孤立行只读不会被改。
            Map<String, Map<String, Set<String>>> requiredUniverse = dynRequiredUniverse(universe, draft, row);
            if (requiredUniverse != null) {
                draft.addCompletenessErrors(valueValidator.validateRequired(
                        scheme, requiredUniverse, DYN_OWNER_SCOPE, List.of(item)));
            }
        }
        validateMirrorRowCounts(draft);
    }

    /**
     * 锁行镜像行数契约：showRowLock 单元的每个动态指标行数必须严格等于前排源（showUnits 同组单元，
     * 多源取最大，与实时评价 expectedMirrorRows 同口径）。残票必填只看本单元宇宙内的值，
     * 源加行而镜像不铺行时必填校验发现不了，故单列一道防线；预览进 validationErrors、提交硬拦。
     */
    private void validateMirrorRowCounts(PerfCalibrationDraft draft) {
        Scheme scheme = draft.getScheme();
        if (scheme.getUnits() == null || scheme.getGitems() == null) {
            return;
        }
        List<PerfScore> scores = draft.getAfterScores();
        for (Scheme.Unit mirror : scheme.getUnits()) {
            if (!mirror.isShowRowLock() || mirror.getShowUnits() == null || mirror.getShowUnits().isEmpty()) {
                continue;
            }
            List<Scheme.Unit> sources = scheme.getUnits().stream()
                    .filter(u -> mirror.getGroupId().equals(u.getGroupId())
                            && mirror.getShowUnits().contains(u.getUnitkey()))
                    .toList();
            if (sources.isEmpty()) {
                continue;
            }
            for (Scheme.Gitem gitem : scheme.getGitems()) {
                if (!"1".equals(gitem.getDynamicadd()) || !mirror.getGroupId().equals(gitem.getGroupId())) {
                    continue;
                }
                int mirrorCount = countDynamicRows(scores, mirror.getId(), gitem);
                int sourceMax = sources.stream()
                        .mapToInt(u -> countDynamicRows(scores, u.getId(), gitem)).max().orElse(0);
                if (mirrorCount != sourceMax) {
                    draft.addCompletenessErrors(List.of("锁行单元「" + mirror.getName() + "」指标「"
                            + gitem.getIndname() + "」动态行数（" + mirrorCount
                            + "）与前排源行数（" + sourceMax + "）不一致，请同步增删镜像行"));
                }
            }
        }
    }

    /** 某单元在某动态指标下的不同动态行（DYNID）数；静态 NONE 行不计 */
    private int countDynamicRows(List<PerfScore> scores, String unitId, Scheme.Gitem gitem) {
        return (int) scores.stream()
                .filter(s -> unitId.equals(s.getUnitid())
                        && gitem.getGroupId().equals(s.getGroupid())
                        && gitem.getIndkey().equals(s.getIndkey())
                        && s.getDynid() != null && !"NONE".equals(s.getDynid()))
                .map(PerfScore::getDynid).distinct().count();
    }

    /**
     * 动态行本体必填校验的属主宇宙。经 afterScores 中以 DYNID 引用本行、且属同评价组的环评票反查属主单元；
     * 多通道引用同一行时取各单元可评字段并集，保守不漏。
     * <ul>
     *   <li>返回 {@code null}：无属主票（共填行/孤立行），本层免必填；</li>
     *   <li>返回 {@link Map#of()}：存在整体缺省（全值可评）的属主单元，维持全字段必填旧口径；</li>
     *   <li>返回非空 adapter：键为 {@link #DYN_OWNER_SCOPE}，值为并集窄宇宙，校验器只要求并集内必填字段。</li>
     * </ul>
     */
    private Map<String, Map<String, Set<String>>> dynRequiredUniverse(
            Map<String, Map<String, Set<String>>> universe, PerfCalibrationDraft draft, PerfDynitem row) {
        Scheme scheme = draft.getScheme();
        List<String> ownerUnitIds = ownerUnitIds(draft, row);
        if (ownerUnitIds.isEmpty()) {
            return null;
        }
        Scheme.Gitem gitem = gitem(scheme, row.getGroupid(), row.getIndkey());
        if (gitem == null) {
            return null;
        }
        Set<String> merged = new LinkedHashSet<>();
        for (String unitId : ownerUnitIds) {
            Map<String, Set<String>> unitUni = universe.get(unitId);
            // 单元整体未配 ratablejson、或该挂接缺键=全值可评：该行对该单元负全字段必填义务，维持旧口径
            if (unitUni == null || !unitUni.containsKey(gitem.getId())) {
                return Map.of();
            }
            merged.addAll(unitUni.get(gitem.getId()));
        }
        return Map.of(DYN_OWNER_SCOPE, Map.of(gitem.getId(), merged));
    }

    /**
     * 动态行的属主单元：afterScores 中以 DYNID 引用本行、且属同评价组的环评票单元（去重保序）。
     * 无属主票（共填行/孤立行）返回空列表。
     */
    private List<String> ownerUnitIds(PerfCalibrationDraft draft, PerfDynitem row) {
        Scheme scheme = draft.getScheme();
        scheme.ensureIndexes();
        Set<String> groupUnitIds = scheme.getUnitsByGroup()
                .getOrDefault(row.getGroupid(), List.<Scheme.Unit>of())
                .stream().map(Scheme.Unit::getId).collect(Collectors.toSet());
        if (groupUnitIds.isEmpty()) {
            return List.of();
        }
        return draft.getAfterScores().stream()
                .filter(score -> row.getId().equals(score.getDynid()) && groupUnitIds.contains(score.getUnitid()))
                .map(PerfScore::getUnitid)
                .distinct()
                .toList();
    }

    /**
     * 动态行在指定属主单元、同指标行中的 1 基展示行号：按 dynitem SORTCODE 排序，与界面行序同源。
     * 校准每个校验 item 只含单行，校验器内部计数恒为 1，故在此预算真实位次；静态行/找不到回退 1。
     */
    private int displayRowNo(PerfCalibrationDraft draft, String groupId, String unitId,
                             String indkey, String dynId) {
        if (dynId == null || "NONE".equals(dynId) || unitId == null) {
            return 1;
        }
        List<String> scopedDynIds = draft.getAfterScores().stream()
                .filter(s -> unitId.equals(s.getUnitid()) && groupId.equals(s.getGroupid())
                        && indkey.equals(s.getIndkey()) && s.getDynid() != null
                        && !"NONE".equals(s.getDynid()))
                .map(PerfScore::getDynid).distinct().toList();
        if (!scopedDynIds.contains(dynId)) {
            return 1;
        }
        Map<String, Integer> sortByDyn = new HashMap<>();
        for (PerfDynitem d : draft.getAfterDynitems()) {
            if (scopedDynIds.contains(d.getId())) {
                sortByDyn.put(d.getId(), d.getSortcode() == null ? Integer.MAX_VALUE : d.getSortcode());
            }
        }
        List<String> sorted = scopedDynIds.stream()
                .sorted(Comparator.comparingInt(id -> sortByDyn.getOrDefault(id, Integer.MAX_VALUE)))
                .toList();
        int pos = sorted.indexOf(dynId);
        return pos >= 0 ? pos + 1 : 1;
    }

    private boolean hasChanges(PerfCalibrationDraft draft) {
        if (draft.getRequest().getCoef() != null
                && draft.getRequest().getCoef().compareTo(draft.getBeforeCoef()) != 0) {
            return true;
        }
        return !canonicalRows(draft.getBeforeScores(), draft.getBeforeShared(), draft.getBeforeDynitems())
                .equals(canonicalRows(draft.getAfterScores(), draft.getAfterShared(), draft.getAfterDynitems()));
    }

    private static String canonicalRows(List<PerfScore> scores, List<PerfSharedScore> shared, List<PerfDynitem> dyn) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("scores", scores.stream().map(PerfCalibrationInputService::scoreFacts).toList());
        value.put("shared", shared.stream().map(PerfCalibrationInputService::sharedFacts).toList());
        value.put("dyn", dyn.stream().map(PerfCalibrationInputService::dynFacts).sorted().toList());
        return JSON.toJSONString(value);
    }

    private static String scoreFacts(PerfScore row) {
        return row.getId() + "|" + row.getDynid() + "|" + canonicalJson(row.getValuesjson());
    }

    private static String sharedFacts(PerfSharedScore row) {
        return row.getId() + "|" + row.getDynid() + "|" + canonicalJson(row.getValuesjson());
    }

    private static String dynFacts(PerfDynitem row) {
        return row.getId() + "|" + row.getSortcode() + "|" + canonicalJson(row.getValuesjson());
    }

    private static String canonicalJson(String raw) {
        Map<String, Object> values = PerfScoreValues.parse(raw);
        return JSON.toJSONString(new java.util.TreeMap<>(values));
    }

    private List<PerfDynitem> listDynitems(String cycleId, String sheetId, Scheme scheme) {
        List<PerfDynitem> rows = new ArrayList<>();
        for (Scheme.Gitem gitem : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            if ("1".equals(gitem.getDynamicadd())) {
                rows.addAll(dynitemMapper.listByScope(cycleId, sheetId, gitem.getGroupId(), gitem.getIndkey()));
            }
        }
        rows.sort(Comparator.comparing(PerfDynitem::getGroupid).thenComparing(PerfDynitem::getIndkey)
                .thenComparing(PerfDynitem::getSortcode, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(PerfDynitem::getCtime, Comparator.nullsLast(String::compareTo))
                .thenComparing(PerfDynitem::getId));
        return rows;
    }

    private void assertEditableScore(Scheme scheme, PerfScore row) {
        if (isShared(scheme, row.getGroupid())) {
            throw new RuntimeException("共评组当前值必须走共填值修改清单");
        }
        Scheme.Unit unit = unit(scheme, row.getUnitid());
        if (unit == null || "7".equals(unit.getEvaltype())) {
            throw new RuntimeException("数据提取系统票只读，不能作为人工评分修改");
        }
    }

    private void assertEditableShared(Scheme scheme, PerfSharedScore row) {
        if (!isShared(scheme, row.getGroupid()) || "2".equals(row.getSrctype())) {
            throw new RuntimeException("共填行不存在、不是人工值或属于只读数据提取");
        }
    }

    private Scheme.Gitem assertDynamic(Scheme scheme, String groupId, String indkey) {
        Scheme.Gitem gitem = gitem(scheme, groupId, indkey);
        if (gitem == null || !"1".equals(gitem.getDynamicadd())) {
            throw new RuntimeException("目标指标不存在、跨考核表或不支持动态加行");
        }
        return gitem;
    }

    private static boolean isShared(Scheme scheme, String groupId) {
        Scheme.Group group = scheme.groupById == null ? null : scheme.groupById.get(groupId);
        return group != null && "4".equals(group.getGrouptype());
    }

    private static Scheme.Unit unit(Scheme scheme, String unitId) {
        return scheme.getUnits() == null ? null : scheme.getUnits().stream()
                .filter(u -> u.getId().equals(unitId)).findFirst().orElse(null);
    }

    private static Scheme.Gitem gitem(Scheme scheme, String groupId, String indkey) {
        return scheme.getGitems() == null ? null : scheme.getGitems().stream()
                .filter(g -> groupId.equals(g.getGroupId()) && indkey.equals(g.getIndkey()))
                .findFirst().orElse(null);
    }

    private static DraftSaveDto.ItemInput item(Scheme scheme, String groupId, String indkey, String dynId,
                                               Map<String, Object> values) {
        return item(scheme, groupId, indkey, dynId, values, null);
    }

    /**
     * @param rowNo 1 基展示行号（环评动态行按 SORTCODE 预算）；null=校验器按入参次序计数（共填等旧路径）
     */
    private static DraftSaveDto.ItemInput item(Scheme scheme, String groupId, String indkey, String dynId,
                                               Map<String, Object> values, Integer rowNo) {
        Scheme.Gitem gitem = gitem(scheme, groupId, indkey);
        if (gitem == null) {
            throw new RuntimeException("输入行不属于冻结方案：" + groupId + "/" + indkey);
        }
        DraftSaveDto.RowInput row = new DraftSaveDto.RowInput();
        row.setDynId(dynId);
        row.setValues(values);
        row.setRowNo(rowNo);
        DraftSaveDto.ItemInput item = new DraftSaveDto.ItemInput();
        item.setGitemId(gitem.getId());
        item.setIndkey(indkey);
        item.setRows(List.of(row));
        return item;
    }

    private static void initScoreRow(Object target, PerfCycle cycle, PerfSheet sheet, String now) {
        FarmDbFields.initInsertBean(target, FarmUserContextLoader.getCurrentUser());
        if (target instanceof PerfScore row) {
            row.setCycleid(cycle.getId());
            row.setSheetid(sheet.getId());
            row.setSubmitted("1");
            row.setFrozen("1");
            row.setFreezetime(now);
        } else if (target instanceof PerfSharedScore row) {
            row.setCycleid(cycle.getId());
            row.setSheetid(sheet.getId());
            row.setFrozen("1");
            row.setFreezetime(now);
        }
    }

    private void assertExpected(PerfCalibrationRequest request, Object row, boolean strict) {
        if (row == null) {
            throw new RuntimeException("原始输入行已变化，请重新加载");
        }
        String id = row instanceof PerfScore r ? r.getId()
                : row instanceof PerfSharedScore r ? r.getId() : ((PerfDynitem) row).getId();
        String current = row instanceof PerfScore r ? r.getEtime()
                : row instanceof PerfSharedScore r ? r.getEtime() : ((PerfDynitem) row).getEtime();
        String expected = request.getExpectedInputTimes() == null ? null : request.getExpectedInputTimes().get(id);
        if ((strict && expected == null) || (expected != null && !Objects.equals(expected, current))) {
            throw new RuntimeException("原始输入已在他处修改或缺少版本锚，请重新加载并预览：" + id);
        }
    }

    private static void validateCoef(BigDecimal coef) {
        if (coef == null) {
            return;
        }
        if (coef.compareTo(BigDecimal.ZERO) < 0 || coef.compareTo(new BigDecimal("99999.9999")) > 0) {
            throw new RuntimeException("人员系数须在 0～99999.9999 之间");
        }
        if (coef.stripTrailingZeros().scale() > 4) {
            throw new RuntimeException("人员系数最多保留四位小数");
        }
    }

    private static PerfCalibrationRequest.DynOps ops(PerfCalibrationRequest request) {
        return request.getDynOps() == null ? new PerfCalibrationRequest.DynOps() : request.getDynOps();
    }

    private static Map<String, Object> safeValues(Map<String, Object> values) {
        return values == null ? new LinkedHashMap<>() : new LinkedHashMap<>(values);
    }

    private static <T> T required(Map<String, T> rows, String id, String message) {
        T row = rows.get(id);
        if (row == null) {
            throw new RuntimeException(message + "：" + id);
        }
        return row;
    }

    private static <T> Map<String, T> index(List<T> rows, Function<T, String> id) {
        return rows.stream().collect(Collectors.toMap(id, Function.identity(), (a, b) -> a, LinkedHashMap::new));
    }

    private static <T> List<T> copyList(List<T> rows, Class<T> type) {
        return rows.stream().map(row -> JSON.parseObject(JSON.toJSONString(row), type))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static <T> List<T> safe(List<T> rows) {
        return rows == null ? List.of() : rows;
    }
}
