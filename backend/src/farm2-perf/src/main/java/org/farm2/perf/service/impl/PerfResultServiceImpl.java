package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfRversion;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.cycle.PerfFormalResultBatch;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.dto.result.PerfMineHistoryView;
import org.farm2.perf.dto.result.PerfMineResultView;
import org.farm2.perf.engine.grade.RosterGradeContext;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfResultServiceInter;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * 本人结果域服务（P5-R2c，详设 §6.1）。
 *
 * <p>与校准「结果依据」同源：同一 {@link PerfFormalResultCalculator} 正式计算器、
 * 同一 {@link PerfCalibrationInputService#fillView} 匿名脱敏（匿名票 raterKey 置空、
 * 只给 ANON_N 稳定编号）。区别在白名单边界：不返回 PerfSheet 实体、校准版本与校准原因，
 * input 只取本人键，Scheme 副本剥除引用项目里的他人成绩。
 * 阶段闸与公示名单解耦：只要 CSTATE∈(6,7) 且本人有考核表即可读，不在名单内也完整可见。
 */
@Service
public class PerfResultServiceImpl implements PerfResultServiceInter {

    private final PerfCycleDao cycleDao;
    private final PerfSheetMapper sheetMapper;
    private final PerfPublicMapper publicMapper;
    private final PerfFormalResultCalculator calculator;
    private final PerfCalibrationInputService inputService;
    private final ConfSnapshotParser snapshotParser;
    /** R3c：按结果锚点版本识别申诉办结重算（来源标签） */
    private final PerfRversionDao rversionDao;
    /** 历次结果装配（本人 history 与用户详情绩效 tab 共用，规则单点） */
    private final PerfHistoryAssembler historyAssembler;
    /** 按 sheetId 查考核表（他人结果通道 viewBySheetId） */
    private final PerfSheetDao sheetDao;

    public PerfResultServiceImpl(PerfCycleDao cycleDao, PerfSheetMapper sheetMapper,
                                 PerfPublicMapper publicMapper, PerfFormalResultCalculator calculator,
                                 PerfCalibrationInputService inputService,
                                 ConfSnapshotParser snapshotParser,
                                 PerfRversionDao rversionDao,
                                 PerfHistoryAssembler historyAssembler,
                                 PerfSheetDao sheetDao) {
        this.cycleDao = cycleDao;
        this.sheetMapper = sheetMapper;
        this.publicMapper = publicMapper;
        this.calculator = calculator;
        this.inputService = inputService;
        this.snapshotParser = snapshotParser;
        this.rversionDao = rversionDao;
        this.historyAssembler = historyAssembler;
        this.sheetDao = sheetDao;
    }

    @Override
    public PerfMineResultView mine(String cycleId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        String login = loginname.trim();
        PerfCycle cycle = validateReadableCycle(cycleId);
        PerfSheet sheet = sheetMapper.findByCycleAndObjkey(cycleId, login);
        if (sheet == null) {
            throw new RuntimeException("你不在本周期考核花名册中，无权查看考核结果");
        }
        return assembleResultView(cycle, sheet);
    }

    @Override
    public PerfMineResultView viewBySheetId(String sheetId) {
        if (StringUtils.isBlank(sheetId)) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        PerfSheet sheet = sheetDao.findById(sheetId.trim());
        if (sheet == null || !"1".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已失效");
        }
        //周期阶段闸与 mine 完全同尺（仅 6/7 可读、强停/归档拒绝）；属主条不做，147 权限在控制器层闸
        PerfCycle cycle = validateReadableCycle(sheet.getCycleid());
        return assembleResultView(cycle, sheet);
    }

    /** 结果读取统一周期闸：有效周期＋非归档＋CSTATE 严格仅 6/7（D1 公示前保密、D2 强停拒绝）。 */
    private PerfCycle validateReadableCycle(String cycleId) {
        PerfCycle cycle = cycleDao.findById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        org.farm2.perf.archive.PerfCycleArchiveGuard.requireNotArchived(cycle);
        String cstate = cycle.getCstate();
        if ("8".equals(cstate)) {
            throw new RuntimeException("周期已停止，考核结果不可查看");
        }
        if (!"6".equals(cstate) && !"7".equals(cstate)) {
            throw new RuntimeException("考核结果尚未开始公示，暂不可查看");
        }
        return cycle;
    }

    /**
     * 周期＋考核表 → 本人结果白名单视图。mine 与 viewBySheetId 共用同一装配，
     * 目标人一律取考核表 OBJKEY（mine 场景即登录人本人），保证两条通道口径零漂移。
     */
    private PerfMineResultView assembleResultView(PerfCycle cycle, PerfSheet sheet) {
        String cycleId = cycle.getId();
        String cstate = cycle.getCstate();
        String login = sheet.getObjkey();

        //与校准结果依据同算法重算（只读，不落库）；trace 只给目标人开，他人输出短路零构串
        PerfFormalResultBatch batch = calculator.calculate(cycle, UnaryOperator.identity(), Set.of(login));
        RosterGradeContext.Member member = targetMember(batch, login);
        Scheme publicScheme = publicScheme(batch.getScheme());
        ConfSnapshot snapshot = snapshotParser.parse(cycle);
        boolean noGrade = snapshot.getProject() != null && snapshot.getProject().isNoGrade();
        Map<String, String> gradeNames = PerfGradeOptionUtils.gradeNameMap(snapshot);

        PerfMineResultView view = new PerfMineResultView();
        view.setCycleId(cycle.getId());
        view.setCycleName(cycle.getName());
        view.setCstate(cstate);
        view.setBeginDate(cycle.getBegindate());
        view.setEndDate(cycle.getEnddate());
        view.setPublishEnd(cycle.getPublishend());
        view.setAppealEnd(cycle.getAppealend());
        view.setSheetId(sheet.getId());
        view.setObjname(sheet.getObjname());
        view.setOrgname(sheet.getOrgname());
        view.setSstate(sheet.getSstate());
        view.setExempttype(sheet.getExempttype());
        view.setInPublicList(publicMapper.listSheetIdsByCycle(cycleId).contains(sheet.getId()));
        view.setNoGrade(noGrade);
        view.setResultRev(cycle.getResultrev());

        EngineOutput output = member.getOutput();
        view.setTotalscore(output == null ? null : output.getTotalScore());
        if (output != null && output.getGrade() != null) {
            view.setRankNo(output.getGrade().getRankNo());
            view.setRosterSize(output.getGrade().getRosterSize());
            String finalGrade = output.getGrade().getFinalGrade();
            view.setGrade(finalGrade);
            view.setGradeName(PerfGradeOptionUtils.displayName(noGrade, finalGrade, gradeNames));
        } else if (noGrade) {
            view.setGradeName(PerfGradeOptionUtils.NO_GRADE_TEXT);
        }

        view.setScheme(publicScheme);
        //只取本人 input，禁止把全场 inputs Map 带出
        view.setInput(batch.getInputs().getOrDefault(login, new LinkedHashMap<>()));
        PerfSheetResultSnapshot result = resultSnapshot(member, publicScheme);
        String resultVersionId = readResultVersionId(sheet);
        result.setResultVersionId(resultVersionId);
        view.setResult(result);
        view.setResigned(result.isResigned());
        view.setExpectedReason(result.getExpectedReason());
        //R3c：锚点版本为申诉办结时打"因申诉处理重算"来源标签（只给事实与时间，不带申诉内容）
        if (StringUtils.isNotBlank(resultVersionId)) {
            PerfRversion anchored = rversionDao.findById(resultVersionId);
            if (anchored != null && "2".equals(anchored.getSource())) {
                view.setAppealAdjusted(true);
                view.setAppealAdjustedTime(anchored.getCtime());
            }
        }

        //证据行复用校准填充器（匿名脱敏单点），经白名单行 DTO 转一道，不直接外发校准视图
        PerfCalibrationSheetView scratch = new PerfCalibrationSheetView();
        inputService.fillView(scratch, cycle, sheet, publicScheme);
        for (PerfCalibrationSheetView.ScoreRow row : scratch.getScoreRows()) {
            PerfMineResultView.ScoreRow mine = new PerfMineResultView.ScoreRow();
            mine.setId(row.getId());
            mine.setGroupId(row.getGroupId());
            mine.setUnitId(row.getUnitId());
            mine.setUnitName(row.getUnitName());
            mine.setChannelKey(row.getChannelKey());
            mine.setRaterKey(row.getRaterKey());
            mine.setIndkey(row.getIndkey());
            mine.setDynId(row.getDynId());
            mine.setEtime(row.getEtime());
            mine.setReadOnly(row.isReadOnly());
            mine.setValues(row.getValues());
            view.getScoreRows().add(mine);
        }
        for (PerfCalibrationSheetView.SharedRow row : scratch.getSharedRows()) {
            PerfMineResultView.SharedRow mine = new PerfMineResultView.SharedRow();
            mine.setId(row.getId());
            mine.setGroupId(row.getGroupId());
            mine.setIndkey(row.getIndkey());
            mine.setDynId(row.getDynId());
            mine.setEtime(row.getEtime());
            mine.setModjson(row.getModjson());
            mine.setReadOnly(row.isReadOnly());
            mine.setValues(row.getValues());
            view.getSharedRows().add(mine);
        }
        for (PerfCalibrationSheetView.DynRow row : scratch.getDynRows()) {
            PerfMineResultView.DynRow mine = new PerfMineResultView.DynRow();
            mine.setId(row.getId());
            mine.setGroupId(row.getGroupId());
            mine.setIndkey(row.getIndkey());
            mine.setEtime(row.getEtime());
            mine.setSortcode(row.getSortcode());
            mine.setRowstate(row.getRowstate());
            mine.setRowKind(row.getRowKind());
            mine.setValues(row.getValues());
            view.getDynRows().add(mine);
        }
        view.setFileMetas(scratch.getFileMetas());
        return view;
    }

    @Override
    public PerfMineHistoryView history(String loginname) {
        PerfMineHistoryView view = new PerfMineHistoryView();
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        String login = loginname.trim();
        //SQL 已做 CSTATE=6/7＋OBJKEY 本人＋总分非空三闸；含归档周期（主档在线保留）
        List<Map<String, Object>> rows = sheetMapper.listMyHistoryScores(login);
        if (rows.isEmpty()) {
            return view;
        }
        //行→图点、快照→标尺全部走共享组装器，与用户详情绩效 tab 同尺
        PerfHistoryAssembler.HistoryAssembly assembly = historyAssembler.assemble(rows);
        view.setPoints(assembly.points());
        //统一等次标尺：以序列最新周期（SQL 按考核期间升序，末位即最新）的冻结字典为准
        PerfCycle latestCycle = assembly.snapshotMap()
                .get(assembly.points().get(assembly.points().size() - 1).getCycleId());
        view.setGradeScale(historyAssembler.gradeScaleOf(latestCycle));
        return view;
    }

    /*--------------------------------- 私有辅助（与校准服务同口径） ---------------------------------*/

    private static RosterGradeContext.Member targetMember(PerfFormalResultBatch batch, String objkey) {
        return batch.getMembers().stream()
                .filter(m -> objkey.equals(m.getPerson().getObjkey()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("正式计算缺少本人结果：" + objkey));
    }

    /** 同校准 publicScheme：深拷贝后剥除引用项目的他人已发布成绩，再重建索引 */
    private static Scheme publicScheme(Scheme scheme) {
        Scheme copy = JSON.parseObject(JSON.toJSONString(scheme), Scheme.class);
        for (Scheme.RefLine ref : copy.getRefs() == null ? List.<Scheme.RefLine>of() : copy.getRefs()) {
            ref.setResolvedScores(null);
        }
        copy.ensureIndexes();
        return copy;
    }

    private static PerfSheetResultSnapshot resultSnapshot(RosterGradeContext.Member member, Scheme scheme) {
        PerfSheetResultSnapshot snapshot = new PerfSheetResultSnapshot();
        boolean special = member.getPerson().getExempttype() != null
                && !"0".equals(member.getPerson().getExempttype());
        snapshot.setResigned(member.getPerson().isResigned());
        snapshot.setExpectedResult(!special && !member.getPerson().isResigned());
        snapshot.setExpectedReason(special ? "EXEMPT"
                : member.getPerson().isResigned() ? "RESIGNED" : "NORMAL_REQUIRED");
        snapshot.setGradeRequired(!scheme.isNoGrade());
        snapshot.setPureRecordProject(isPureRecordProject(scheme));
        snapshot.setOutput(member.getOutput());
        return snapshot;
    }

    private static String readResultVersionId(PerfSheet sheet) {
        if (StringUtils.isBlank(sheet.getResultjson())) {
            return null;
        }
        try {
            return JSON.parseObject(sheet.getResultjson(), PerfSheetResultSnapshot.class).getResultVersionId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 纯记录项目看方案结构，不看顶层 TOTAL_NULL/NO_SCORABLE 文案（口径同校准服务） */
    private static boolean isPureRecordProject(Scheme scheme) {
        if (!scheme.isNoGrade() || (scheme.getRefs() != null && !scheme.getRefs().isEmpty())) {
            return false;
        }
        for (Scheme.Gitem item : scheme.getGitems() == null ? List.<Scheme.Gitem>of() : scheme.getGitems()) {
            for (Scheme.ValueDef value : item.getValues() == null ? List.<Scheme.ValueDef>of() : item.getValues()) {
                if (!value.isAssist() && ("3".equals(value.getValuetype()) || "11".equals(value.getValuetype()))) {
                    return false;
                }
            }
        }
        return true;
    }

}
