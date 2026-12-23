package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfRversionItem;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationRequest;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfSha256Utils;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 单次「结果变更落账」公共内核（P5-R3c 零行为重构）。
 *
 * <p>校准提交（CSTATE=5/SOURCE=1）与申诉办结（CSTATE=6/SOURCE=2，R3c 功能笔接线）的共同主干：
 * 目标人前后快照、联动影响明细、受影响表锁与 REVISION 闸、冻行窄写、唯一版本与分块快照、
 * 全场结果写、RESULTREV 递增、审计。两个业务 Service 保留各自独立的权限/状态入口与草稿准备，
 * 只构造 {@link Context} 委托本内核，禁止复制本主干。
 *
 * <p>差异全部由上下文显式携带（定稿 P5-详设 §20.5 第 4 条）：允许 CSTATE 集合、SOURCE、APPEALID、
 * 是否要求有变更、结果写入函数、REV 递增函数、系数写入函数（申诉为 null）、完整性策略。
 * SQL 状态谓词平行隔离在 Mapper（writeCalibration 与 writeAppeal 两组前缀方法），内核不拼状态码。
 */
@Component
public class PerfResultChangeKernel {

    /** 校准侧完整性策略：只守目标人有效结果不退步（原 submit 内联行为，原样搬出）。 */
    public static final ResultChangePolicy CALIBRATION_TARGET_POLICY =
            (context, beforeTarget, afterTarget, batch, currentSheets) ->
                    assertTargetNotRegressed(beforeTarget, afterTarget);

    private final PerfSheetDao sheetDao;
    private final PerfRversionDao versionDao;
    private final PerfRversionItemDao versionItemDao;
    private final PerfResultSnapshotService snapshotService;
    private final PerfAuditServiceInter auditService;
    private final PerfCalibrationWriter calibrationWriter;
    private final PerfExternalFactResolver externalFactResolver;

    public PerfResultChangeKernel(PerfSheetDao sheetDao, PerfRversionDao versionDao,
                                  PerfRversionItemDao versionItemDao,
                                  PerfResultSnapshotService snapshotService,
                                  PerfAuditServiceInter auditService,
                                  PerfCalibrationWriter calibrationWriter,
                                  PerfExternalFactResolver externalFactResolver) {
        this.sheetDao = sheetDao;
        this.versionDao = versionDao;
        this.versionItemDao = versionItemDao;
        this.snapshotService = snapshotService;
        this.auditService = auditService;
        this.calibrationWriter = calibrationWriter;
        this.externalFactResolver = externalFactResolver;
    }

    /**
     * 执行一次结果变更落账。调用方必须已持周期锁、完成状态闸与草稿试算。
     * 任一步骤失败即抛异常，由外层事务整体回滚，内核不吞异常。
     */
    public Outcome applyChange(Context ctx) {
        PerfCycle cycle = ctx.getCycle();
        PerfSheet sheet = ctx.getTargetSheet();
        if (!ctx.getAllowedCstates().contains(cycle.getCstate())) {
            //防御性断言：状态闸在各业务 Service 已先行，此处理论上不可达
            throw new RuntimeException("周期状态已变化，结果变更已回滚");
        }

        //先保留当前完整结果，再叠加草稿；联动人的主版本快照在他人版本里，不能错读成自己的目标快照。
        PerfSheetResultSnapshot beforeResult = resultSnapshot(
                targetMember(ctx.getBeforeBatch(), sheet.getObjkey()), ctx.getBeforeBatch().getScheme());
        beforeResult.setResultVersionId(currentSnapshot(sheet).getResultVersionId());

        PerfCalibrationDraft draft = ctx.getDraft();
        PerfFormalResultBatch batch = ctx.getBatch();
        if (ctx.isRequireChange() && !draft.isChanged()) {
            throw new RuntimeException("没有可提交的实际修改，请先在草稿中调整内容");
        }
        RosterGradeContext.Member target = targetMember(batch, sheet.getObjkey());
        PerfSheetResultSnapshot afterTarget = resultSnapshot(target, batch.getScheme());
        ctx.getCompletenessPolicy().verify(ctx, beforeResult, afterTarget, batch, ctx.getCurrentSheets());

        List<PerfSheet> currentSheets = ctx.getCurrentSheets();
        Map<String, PerfSheet> sheetById = new LinkedHashMap<>();
        for (PerfSheet current : currentSheets) {
            sheetById.put(current.getId(), current);
        }
        FarmUserContext user = ctx.getUser();
        String now = ctx.getNow();
        String versionId = FarmUUID.getUUID32();
        List<PerfRversionItem> impacts = buildImpacts(versionId, currentSheets,
                batch, sheet.getId(), user, true);
        impacts.sort(Comparator.comparing(PerfRversionItem::getSheetid));
        Map<String, Integer> revisions = new LinkedHashMap<>();
        for (PerfSheet current : currentSheets) {
            revisions.put(current.getId(), current.getRevision());
        }
        for (PerfRversionItem impact : impacts) {
            PerfSheet locked = sheetDao.lockById(impact.getSheetid());
            if (locked == null || !Objects.equals(revisions.get(impact.getSheetid()), locked.getRevision())) {
                throw new RuntimeException("受影响考核表结果版本已变化，请重新预览");
            }
        }

        Map<String, String> realIds = calibrationWriter.write(draft);
        remapDraftInput(batch.getInputs().get(sheet.getObjkey()), realIds);
        attachRowSnapshots(batch.getInputs().get(sheet.getObjkey()), draft, false);
        afterTarget.setResultVersionId(versionId);
        String confHash = PerfSha256Utils.sha256OfCanonical(JSON.parse(cycle.getConfjson()));
        String extHash = externalFactResolver.hash(batch.getExternalFacts());
        int nextResultRev = cycle.getResultrev() + 1;
        PerfRversion version = new PerfRversion();
        FarmDbFields.initInsertBean(version, user);
        version.setId(versionId);
        version.setCycleid(cycle.getId());
        version.setSheetid(sheet.getId());
        version.setSource(ctx.getSource());
        version.setAppealid(ctx.getAppealId());
        version.setVersionno(versionDao.nextVersionNo(sheet.getId()));
        version.setResultrev(nextResultRev);
        version.setReason(ctx.getReason());
        version.setConfhash(confHash);
        version.setExthash(extHash);
        Map<String, Object> snapshots = new LinkedHashMap<>();
        snapshots.put("BEFOREINPUT", ctx.getBeforeInput());
        snapshots.put("AFTERINPUT", batch.getInputs().get(sheet.getObjkey()));
        snapshots.put("BEFORERESULT", beforeResult);
        snapshots.put("AFTERRESULT", afterTarget);
        version.setSnapjson(snapshotService.save("VERSION", versionId, snapshots));
        version.setWarnjson(warningSummary(target.getOutput().getWarnings()));
        versionDao.insert(version);
        for (PerfRversionItem impact : impacts) {
            versionItemDao.insert(impact);
        }

        //系数写口仅校准宿主注入；申诉 DTO 不含 coef，coefWriter 为 null 整块跳过
        PerfCalibrationRequest request = draft.getRequest();
        if (ctx.getCoefWriter() != null && request.getCoef() != null
                && request.getCoef().compareTo(draft.getBeforeCoef()) != 0
                && ctx.getCoefWriter().write(sheet.getId(), request.getCoef(),
                revisions.get(sheet.getId()), now, editorOf(user)) != 1) {
            throw new RuntimeException("人员系数写入冲突，校准提交已回滚");
        }
        for (PerfRversionItem impact : impacts) {
            PerfSheet current = sheetById.get(impact.getSheetid());
            RosterGradeContext.Member member = targetMember(batch, current.getObjkey());
            PerfSheetResultSnapshot after = current.getId().equals(sheet.getId()) ? afterTarget
                    : resultSnapshot(member, batch.getScheme());
            after.setResultVersionId(versionId);
            EngineOutput output = member.getOutput();
            EngineOutput.GradeResult grade = output.getGrade();
            Integer rank = grade == null || grade.getRankNo() == null ? null : grade.getRankNo().intValue();
            if (ctx.getSheetResultWriter().write(current.getId(), output.getTotalScore(),
                    grade == null ? null : grade.getFinalGrade(),
                    grade == null ? null : grade.getGradeByScoreOnly(), rank, currentResultJson(after),
                    revisions.get(current.getId()), now, editorOf(user)) != 1) {
                throw new RuntimeException("「" + current.getObjname() + "」结果写入冲突，校准提交已回滚");
            }
        }
        if (ctx.getResultRevBumper().bump(cycle.getId(), cycle.getResultrev(), now, editorOf(user)) != 1) {
            throw new RuntimeException("全场结果版本已变化，请重新预览");
        }
        auditService.append("CYCLE", cycle.getId(), ctx.getAuditAction(),
                Map.of("resultRev", cycle.getResultrev()),
                Map.of("resultRev", nextResultRev, "sheetId", sheet.getId(), "versionId", versionId,
                        "impactCount", impacts.size(), "reason", ctx.getReason()),
                ctx.getAuditLabel());
        return Outcome.builder()
                .versionId(versionId)
                .versionNo(version.getVersionno())
                .nextResultRev(nextResultRev)
                .impacts(impacts)
                .realIds(realIds)
                .afterTarget(afterTarget)
                .build();
    }

    private static String editorOf(FarmUserContext user) {
        return user == null || user.getLoginname() == null ? "NONE" : user.getLoginname();
    }

    /* ============================== 落账前策略与判定 ============================== */

    /** 落账前完整性策略：校准只守目标人不退步，申诉守全场（R3c 功能笔提供实现）。 */
    @FunctionalInterface
    public interface ResultChangePolicy {
        void verify(Context context, PerfSheetResultSnapshot beforeTarget,
                    PerfSheetResultSnapshot afterTarget, PerfFormalResultBatch batch,
                    List<PerfSheet> currentSheets);
    }

    private static void assertTargetNotRegressed(PerfSheetResultSnapshot before,
                                                 PerfSheetResultSnapshot after) {
        if (resultValid(before) && !resultValid(after)) {
            EngineOutput output = after.getOutput();
            String reason = output == null ? "无计算结果"
                    : output.getPendingReason() != null ? output.getPendingReason()
                    : output.getGrade() != null && output.getGrade().isNotEntered() ? "未进入最终等次" : "结果不完整";
            throw new RuntimeException("本次修改会使目标人的有效结果失效（" + reason + "），已整笔取消");
        }
    }

    private static boolean resultValid(PerfSheetResultSnapshot snapshot) {
        if (snapshot == null) {
            return false;
        }
        if (!snapshot.isExpectedResult() || snapshot.isPureRecordProject()) {
            return true;
        }
        EngineOutput output = snapshot.getOutput();
        if (output == null || !output.isComputable() || output.getTotalScore() == null) {
            return false;
        }
        if (snapshot.isGradeRequired()) {
            EngineOutput.GradeResult grade = output.getGrade();
            return grade != null && !grade.isNotEntered()
                    && grade.getFinalGrade() != null && !grade.getFinalGrade().isBlank();
        }
        return true;
    }

    /* ============================== 影响明细构建（预览/落账共用） ============================== */

    /** 构建联动影响明细；forWrite=false 时不初始化行 ID/审计字段，供预览响应复用。 */
    public List<PerfRversionItem> buildImpacts(String versionId, List<PerfSheet> sheets,
                                               PerfFormalResultBatch batch, String targetSheetId,
                                               FarmUserContext user, boolean forWrite) {
        List<PerfRversionItem> items = new ArrayList<>();
        for (PerfSheet sheet : sheets) {
            RosterGradeContext.Member member = targetMember(batch, sheet.getObjkey());
            boolean target = sheet.getId().equals(targetSheetId);
            PerfSheetResultSnapshot beforeSnapshot = currentSnapshot(sheet);
            EngineOutput before = beforeSnapshot.getOutput();
            EngineOutput after = member.getOutput();
            if (!target && !impactChanged(sheet, before, after)) {
                continue;
            }
            PerfRversionItem item = new PerfRversionItem();
            if (forWrite) {
                FarmDbFields.initInsertBean(item, user);
                item.setId(FarmUUID.getUUID32());
            }
            item.setVersionid(versionId);
            item.setCycleid(sheet.getCycleid());
            item.setSheetid(sheet.getId());
            item.setObjname(sheet.getObjname());
            item.setImpacttype(target ? "1" : "2");
            item.setBeforescore(sheet.getTotalscore());
            item.setBeforegrade(sheet.getGrade());
            item.setBeforeorigrade(sheet.getOrigrade());
            item.setBeforerank(sheet.getRankno());
            item.setBeforepending(before == null ? "NO_RESULT" : before.getPendingReason());
            item.setBeforeevidence(before == null ? null : JSON.toJSONString(compactEvidence(before)));
            item.setAfterscore(after.getTotalScore());
            EngineOutput.GradeResult grade = after.getGrade();
            item.setAftergrade(grade == null ? null : grade.getFinalGrade());
            item.setAfterorigrade(grade == null ? null : grade.getGradeByScoreOnly());
            item.setAfterrank(grade == null || grade.getRankNo() == null ? null : grade.getRankNo().intValue());
            item.setAfterpending(after.getPendingReason());
            item.setAfterevidence(JSON.toJSONString(compactEvidence(after)));
            items.add(item);
        }
        return items;
    }

    private static boolean impactChanged(PerfSheet sheet, EngineOutput before, EngineOutput after) {
        if (before == null || decimalChanged(sheet.getTotalscore(), after.getTotalScore())) {
            return true;
        }
        EngineOutput.GradeResult grade = after.getGrade();
        String finalGrade = grade == null ? null : grade.getFinalGrade();
        String oriGrade = grade == null ? null : grade.getGradeByScoreOnly();
        Integer rank = grade == null || grade.getRankNo() == null ? null : grade.getRankNo().intValue();
        return !Objects.equals(sheet.getGrade(), finalGrade)
                || !Objects.equals(sheet.getOrigrade(), oriGrade)
                || !Objects.equals(sheet.getRankno(), rank)
                || !Objects.equals(before.getPendingReason(), after.getPendingReason())
                || before.isComputable() != after.isComputable()
                || !JSON.toJSONString(compactEvidence(before)).equals(JSON.toJSONString(compactEvidence(after)));
    }

    private static boolean decimalChanged(BigDecimal before, BigDecimal after) {
        return before == null ? after != null : after == null || before.compareTo(after) != 0;
    }

    /* ============================== 快照与证据静态工具（原 Service 机械迁入） ============================== */

    public static RosterGradeContext.Member targetMember(PerfFormalResultBatch batch, String objkey) {
        return batch.getMembers().stream().filter(m -> objkey.equals(m.getPerson().getObjkey()))
                .findFirst().orElseThrow(() -> new RuntimeException("正式计算缺少目标被考核人：" + objkey));
    }

    public static PerfSheetResultSnapshot currentSnapshot(PerfSheet sheet) {
        if (sheet.getResultjson() == null || sheet.getResultjson().isBlank()) {
            throw new RuntimeException("「" + sheet.getObjname() + "」缺少评价收口基线");
        }
        return JSON.parseObject(sheet.getResultjson(), PerfSheetResultSnapshot.class);
    }

    public static PerfSheetResultSnapshot resultSnapshot(RosterGradeContext.Member member, Scheme scheme) {
        PerfSheetResultSnapshot snapshot = new PerfSheetResultSnapshot();
        boolean special = member.getPerson().getExempttype() != null
                && !"0".equals(member.getPerson().getExempttype());
        snapshot.setResigned(member.getPerson().isResigned());
        snapshot.setExpectedResult(!special && !member.getPerson().isResigned());
        snapshot.setExpectedReason(special ? "EXEMPT" : member.getPerson().isResigned() ? "RESIGNED" : "NORMAL_REQUIRED");
        snapshot.setGradeRequired(!scheme.isNoGrade());
        snapshot.setPureRecordProject(isPureRecordProject(scheme));
        snapshot.setOutput(member.getOutput());
        return snapshot;
    }

    /** 纯记录项目看方案结构，不看顶层 TOTAL_NULL/NO_SCORABLE 文案。 */
    private static boolean isPureRecordProject(Scheme scheme) {
        if (!scheme.isNoGrade() || (scheme.getRefs() != null && !scheme.getRefs().isEmpty())) {
            return false;
        }
        for (Scheme.Gitem item
                : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            for (Scheme.ValueDef value
                    : item.getValues() == null ? List.<Scheme.ValueDef>of() : item.getValues()) {
                if (!value.isAssist() && ("3".equals(value.getValuetype()) || "11".equals(value.getValuetype()))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** sheet.RESULTJSON 只存轻量判定与版本锚点，完整输出统一进 AFTERRESULT 分块快照。 */
    public static String currentResultJson(PerfSheetResultSnapshot snapshot) {
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("resigned", snapshot.isResigned());
        current.put("expectedResult", snapshot.isExpectedResult());
        current.put("expectedReason", snapshot.getExpectedReason());
        current.put("gradeRequired", snapshot.isGradeRequired());
        current.put("pureRecordProject", snapshot.isPureRecordProject());
        current.put("resultVersionId", snapshot.getResultVersionId());
        current.put("output", compactEvidence(snapshot.getOutput()));
        return JSON.toJSONString(current);
    }

    /** WARNJSON 只存有界摘要；完整 warnings 已随 AFTERRESULT 进分块。 */
    public static String warningSummary(List<EngineOutput.Warning> warnings) {
        List<EngineOutput.Warning> source = warnings == null ? List.of() : warnings;
        List<Map<String, Object>> items = new ArrayList<>();
        for (EngineOutput.Warning warning : source.stream().limit(20).toList()) {
            String message = warning.getMessage() == null ? "" : warning.getMessage();
            items.add(Map.of("code", String.valueOf(warning.getCode()),
                    "message", message.length() <= 256 ? message : message.substring(0, 256)));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("count", source.size());
        summary.put("truncated", source.size() > 20);
        summary.put("items", items);
        return JSON.toJSONString(summary);
    }

    public static Map<String, Object> compactEvidence(EngineOutput output) {
        Map<String, Object> compact = new LinkedHashMap<>();
        compact.put("computable", output.isComputable());
        compact.put("pendingReason", output.getPendingReason());
        compact.put("totalScore", output.getTotalScore());
        compact.put("segmentKey", output.getSegmentKey());
        EngineOutput.GradeResult grade = output.getGrade();
        if (grade != null) {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("finalGrade", grade.getFinalGrade());
            g.put("gradeByScoreOnly", grade.getGradeByScoreOnly());
            g.put("notEntered", grade.isNotEntered());
            g.put("notEnteredPath", grade.getNotEnteredPath());
            g.put("rankNo", grade.getRankNo());
            g.put("rosterSize", grade.getRosterSize());
            compact.put("grade", g);
        }
        return compact;
    }

    /* ============================== 行快照与草稿正式 ID 回写 ============================== */

    public static void attachRowSnapshots(Map<String, Object> input, PerfCalibrationDraft draft, boolean before) {
        if (input == null) {
            return;
        }
        List<PerfScore> scores = before ? draft.getBeforeScores() : draft.getAfterScores();
        List<PerfSharedScore> shared = before ? draft.getBeforeShared() : draft.getAfterShared();
        List<PerfDynitem> dyn = before ? draft.getBeforeDynitems() : draft.getAfterDynitems();
        input.put("scoreRows", scores.stream().map(PerfResultChangeKernel::snapshotScore).toList());
        input.put("sharedRows", shared.stream().map(PerfResultChangeKernel::snapshotShared).toList());
        input.put("dynItems", dyn.stream().map(PerfResultChangeKernel::snapshotDyn).toList());
    }

    /**
     * 评价收口基线版本（v1）专用：直接用库内三类正式行实体挂载工作台行快照。
     * 收口无校准草稿（不走 draft 重载），但人工输入已全部落库，实体即 after 状态；
     * 必须与 {@link #attachRowSnapshots} 产出同形状，否则 v1 基线缺行集合，
     * 申诉恢复会把全部动态行误判为"后加行"而生成全删草稿（2026-11-24 真机缺陷）。
     */
    public static void attachRowSnapshotsFromRows(Map<String, Object> input,
                                                  List<PerfScore> scores,
                                                  List<PerfSharedScore> shared,
                                                  List<PerfDynitem> dynitems) {
        if (input == null) {
            return;
        }
        input.put("scoreRows", scores.stream().map(PerfResultChangeKernel::snapshotScore).toList());
        input.put("sharedRows", shared.stream().map(PerfResultChangeKernel::snapshotShared).toList());
        input.put("dynItems", dynitems.stream().map(PerfResultChangeKernel::snapshotDyn).toList());
    }

    private static Map<String, Object> snapshotScore(PerfScore row) {
        Map<String, Object> out = baseRow(row.getId(), row.getGroupid(), row.getIndkey(), row.getDynid(),
                PerfScoreValues.parse(row.getValuesjson()));
        out.put("unitId", row.getUnitid());
        out.put("etime", row.getEtime());
        return out;
    }

    private static Map<String, Object> snapshotShared(PerfSharedScore row) {
        Map<String, Object> out = baseRow(row.getId(), row.getGroupid(), row.getIndkey(), row.getDynid(),
                PerfScoreValues.parse(row.getValuesjson()));
        out.put("etime", row.getEtime());
        out.put("modjson", row.getModjson());
        return out;
    }

    private static Map<String, Object> snapshotDyn(PerfDynitem row) {
        Map<String, Object> out = baseRow(row.getId(), row.getGroupid(), row.getIndkey(), row.getId(),
                PerfScoreValues.parse(row.getValuesjson()));
        out.put("sortcode", row.getSortcode());
        out.put("rowstate", row.getRowstate());
        out.put("etime", row.getEtime());
        return out;
    }

    private static Map<String, Object> baseRow(String id, String groupId, String indkey, String dynId,
                                               Map<String, Object> values) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("groupId", groupId);
        out.put("indkey", indkey);
        out.put("dynId", dynId);
        out.put("values", values);
        return out;
    }

    private static void remapDraftInput(Map<String, Object> input, Map<String, String> realIds) {
        if (input == null || realIds.isEmpty()) {
            return;
        }
        for (String key : List.of("votes", "sharedVotes")) {
            if (!(input.get(key) instanceof List<?> tickets)) {
                continue;
            }
            for (Object ticketObject : tickets) {
                if (!(ticketObject instanceof RawTicket ticket) || ticket.getItems() == null) {
                    continue;
                }
                for (RawTicket.RawItem item : ticket.getItems()) {
                    for (RawTicket.RawRow row : item.getRows() == null ? List.<RawTicket.RawRow>of() : item.getRows()) {
                        String real = realIds.get(row.getDynId());
                        if (real != null) {
                            row.setDynId(real);
                        }
                    }
                }
            }
        }
    }

    /* ============================== 上下文与产出 ============================== */

    /** 一次结果变更的全部差异策略与运行数据；业务 Service 装配，内核只读。 */
    @lombok.Data
    @lombok.Builder
    public static class Context {
        /** 允许落账的周期状态集合（校准 {"5"}，申诉 {"6"}），内核入口防御性断言 */
        private Set<String> allowedCstates;
        /** 版本来源："1" 校准 / "2" 申诉 */
        private String source;
        /** 关联申诉单 ID，校准恒为 "NONE" */
        private String appealId;
        /** true=草稿无实际变化即拒绝（校准）；false=零修改也允许出版本（申诉维持原值） */
        private boolean requireChange;
        /** 单表结果写口，状态谓词由 Mapper 平行 SQL 承载（5 态/6 态） */
        private SheetResultWriter sheetResultWriter;
        /** 全场 RESULTREV 递增口 */
        private ResultRevBumper resultRevBumper;
        /** 人员系数写口；申诉宿主传 null，内核整块跳过 */
        private CoefWriter coefWriter;
        /** 落账前完整性策略 */
        private ResultChangePolicy completenessPolicy;

        private PerfCycle cycle;
        private PerfSheet targetSheet;
        private List<PerfSheet> currentSheets;
        private PerfFormalResultBatch beforeBatch;
        private PerfFormalResultBatch batch;
        private Map<String, Object> beforeInput;
        private PerfCalibrationDraft draft;
        private String reason;
        private FarmUserContext user;
        private String now;
        private String auditAction;
        private String auditLabel;
    }

    /** 内核落账产出，供业务 Service 装配各自的响应视图。 */
    @lombok.Data
    @lombok.Builder
    public static class Outcome {
        private String versionId;
        /** 主 sheet 内连续版本号（评价收口=1，后续校准/申诉连续递增），供宿主装配响应视图。 */
        private Integer versionNo;
        private int nextResultRev;
        private List<PerfRversionItem> impacts;
        private Map<String, String> realIds;
        private PerfSheetResultSnapshot afterTarget;
    }

    /** 单表结果写口（对齐 PerfSheetMapper writeCalibrationResult/writeAppealResult 签名）。 */
    @FunctionalInterface
    public interface SheetResultWriter {
        int write(String sheetId, BigDecimal totalScore, String grade, String oriGrade, Integer rankNo,
                  String resultJson, Integer expectedRevision, String now, String editor);
    }

    /** 全场结果版本递增口（对齐 PerfCycleMapper bump*ResultRev 签名）。 */
    @FunctionalInterface
    public interface ResultRevBumper {
        int bump(String cycleId, Integer expectedResultRev, String now, String editor);
    }

    /** 人员系数写口（对齐 PerfSheetMapper.writeCalibrationCoef 签名）。 */
    @FunctionalInterface
    public interface CoefWriter {
        int write(String sheetId, BigDecimal coef, Integer expectedRevision, String now, String editor);
    }
}
