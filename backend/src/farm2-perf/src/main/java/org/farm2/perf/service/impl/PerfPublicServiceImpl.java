package org.farm2.perf.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfPublicMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfPublic;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.publicity.PerfPublicPageView;
import org.farm2.perf.dto.publicity.PerfPublicRowView;
import org.farm2.perf.dto.publicity.PerfPublicSaveResult;
import org.farm2.perf.dto.publicity.PerfPublicSearchQuery;
import org.farm2.perf.dto.publicity.PerfPublicSearchRecord;
import org.farm2.perf.dto.publicity.PerfPublicStartView;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.service.PerfPublicServiceInter;
import org.farm2.perf.utils.PerfGradeOptionUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 对外公示与本人反馈域服务（P5-R2）。
 *
 * <p>锁序遵循详设 §12.1 第一顺位周期锁：名单全量保存先锁周期行，
 * 锁内只写周期行与 perf_public 自有表，不触碰申诉/原始值等他表锁。
 * 开始公示的状态机推进收口在 {@link PublicityTransitionService}，本类仅做硬闸后委托；
 * 管理端候选筛选/勾选工作台已并入校准 sheets 接口（考核结果页签），
 * OBJKEY 绝不离开服务端。
 */
@Service
public class PerfPublicServiceImpl implements PerfPublicServiceInter {

    /** 批量 IN/INSERT 单批上限（同仓 500 纪律） */
    private static final int BATCH = 500;
    private static final String NONE = "NONE";

    private final PerfCycleDao cycleDao;
    private final PerfSheetMapper sheetMapper;
    private final PerfPublicMapper publicMapper;
    private final ConfSnapshotParser snapshotParser;
    private final PerfCalibrationServiceInter calibrationService;
    private final PerfAuditServiceInter auditService;
    private final PublicityTransitionService publicityTransition;

    public PerfPublicServiceImpl(PerfCycleDao cycleDao, PerfSheetMapper sheetMapper,
                                 PerfPublicMapper publicMapper,
                                 ConfSnapshotParser snapshotParser,
                                 PerfCalibrationServiceInter calibrationService,
                                 PerfAuditServiceInter auditService,
                                 PublicityTransitionService publicityTransition) {
        this.cycleDao = cycleDao;
        this.sheetMapper = sheetMapper;
        this.publicMapper = publicMapper;
        this.snapshotParser = snapshotParser;
        this.calibrationService = calibrationService;
        this.auditService = auditService;
        this.publicityTransition = publicityTransition;
    }

    /*--------------------------------- R2a 开始公示（委托状态机组件） ---------------------------------*/

    @Transactional(rollbackFor = Exception.class)
    @Override
    public PerfPublicStartView start(String cycleId) {
        //手动入口仍先跑完整性硬闸；完成校准自动入口在 CalibrationServiceImpl 内已跑过
        calibrationService.assertResultComplete(cycleId);
        return publicityTransition.start(cycleId);
    }

    /*--------------------------------- R2b 全量保存 ---------------------------------*/

    @Transactional(rollbackFor = Exception.class)
    @Override
    public PerfPublicSaveResult save(String cycleId, List<String> sheetIds) {
        if (sheetIds == null) {
            throw new RuntimeException("请求体缺少 sheetIds");
        }
        //全量保存必须锁周期并在锁内重查状态与截止时刻，不能用页面打开时的旧状态写入（详设 §6.2）
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        String now = FarmTimeTool.getTimeDate14();
        assertListWritable(cycle, now);

        Map<String, PerfSheet> universe = new LinkedHashMap<>();
        for (PerfSheet sheet : sheetMapper.listByCycle(cycleId)) {
            universe.put(sheet.getId(), sheet);
        }
        //去重保序 + 逐 ID 归属硬校，防跨周期/已删考核表混入
        Set<String> wanted = new LinkedHashSet<>();
        for (String raw : sheetIds) {
            if (isBlank(raw)) {
                continue;
            }
            String id = raw.trim();
            if (!universe.containsKey(id)) {
                throw new RuntimeException("部分考核表不存在或不属于当前周期，拒绝保存");
            }
            wanted.add(id);
        }

        List<PerfPublic> existing = publicMapper.listByCycle(cycleId);
        Set<String> existingIds = new LinkedHashSet<>();
        Map<String, PerfPublic> existingBySheet = new LinkedHashMap<>();
        for (PerfPublic row : existing) {
            existingIds.add(row.getSheetid());
            existingBySheet.put(row.getSheetid(), row);
        }
        List<String> toInsert = wanted.stream().filter(id -> !existingIds.contains(id)).toList();
        List<String> toDelete = existingIds.stream().filter(id -> !wanted.contains(id)).toList();
        if (toInsert.isEmpty() && toDelete.isEmpty()) {
            //零变更短路：不写库不审计
            return new PerfPublicSaveResult(0, 0, existingIds.size());
        }

        String editor = currentEditor();
        List<PerfPublic> rows = new ArrayList<>(toInsert.size());
        for (String sheetId : toInsert) {
            PerfSheet sheet = universe.get(sheetId);
            PerfPublic row = new PerfPublic();
            row.setId(FarmUUID.getUUID32());
            row.setCtime(now);
            row.setEtime(now);
            row.setCuserkey(editor);
            row.setEuserkey(editor);
            row.setState("1");
            row.setCycleid(cycleId);
            row.setSheetid(sheetId);
            //四个业务快照全部服务端取自考核表，请求体无法夹带
            row.setObjkey(sheet.getObjkey());
            row.setObjname(sheet.getObjname());
            row.setOrgid(isBlank(sheet.getOrgid()) ? NONE : sheet.getOrgid());
            row.setOrgname(sheet.getOrgname());
            rows.add(row);
        }
        for (List<PerfPublic> batch : partition(rows)) {
            publicMapper.batchInsert(batch);
        }
        for (List<String> batch : partition(toDelete)) {
            publicMapper.deleteByCycleAndSheetIds(cycleId, batch);
        }

        //逐行审计：入选/移除都留痕，冻结后无写口可改写历史
        for (PerfPublic row : rows) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("sheetId", row.getSheetid());
            after.put("objname", row.getObjname());
            after.put("orgname", row.getOrgname());
            auditService.append("PUBLIC", row.getSheetid(), "PUBLIC_ADD", null, after, null);
        }
        for (String sheetId : toDelete) {
            PerfPublic removed = existingBySheet.get(sheetId);
            Map<String, Object> before = new LinkedHashMap<>();
            before.put("sheetId", sheetId);
            before.put("objname", removed == null ? null : removed.getObjname());
            before.put("orgname", removed == null ? null : removed.getOrgname());
            auditService.append("PUBLIC", sheetId, "PUBLIC_REMOVE", before, null, null);
        }
        return new PerfPublicSaveResult(toInsert.size(), toDelete.size(), wanted.size());
    }

    /*--------------------------------- 绩效公示独立菜单：跨周期查询 ---------------------------------*/

    @Override
    public PerfPublicPageView search(PerfPublicSearchQuery request) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String login = user == null ? null : user.getLoginname();
        if (isBlank(login)) {
            throw new RuntimeException("登录状态已失效，请重新登录");
        }
        PerfPublicSearchQuery query = request == null ? new PerfPublicSearchQuery() : request;
        validatePublishDates(query);

        int page = query.getPage() != null && query.getPage() > 0 ? query.getPage() : 1;
        int pageSize = query.getPagesize() != null && query.getPagesize() > 0
                ? Math.min(query.getPagesize(), 200) : 10;
        long offset = (long) (page - 1) * pageSize;
        login = login.trim();
        String gradeKeyword = isBlank(query.getGrade()) ? null : query.getGrade().trim().toLowerCase();

        if (gradeKeyword == null) {
            //普通浏览/翻页：SQL 直接 COUNT+LIMIT，只取当前页，避免历史公示全量及全部大快照进内存。
            int total = publicMapper.countPublicRows(query, login);
            if (offset >= total) {
                return new PerfPublicPageView(List.of(), page, pageSize, total);
            }
            List<PerfPublicSearchRecord> records = publicMapper.searchPublicPage(
                    query, login, pageSize, (int) offset);
            Map<String, ConfSnapshot> snapshots = loadSnapshots(records);
            List<PerfPublicRowView> rows = new ArrayList<>(records.size());
            for (PerfPublicSearchRecord record : records) {
                rows.add(toPublicRow(record, snapshots.get(record.getCycleid())));
            }
            return new PerfPublicPageView(rows, page, pageSize, total);
        }

        //等次中文名只存在各周期冻结字典中，显式按等次筛选时才取候选，翻译后过滤并手工分页。
        List<PerfPublicSearchRecord> candidates = publicMapper.searchPublicRows(query, login);
        Map<String, ConfSnapshot> snapshots = loadSnapshots(candidates);
        List<PerfPublicRowView> filtered = new ArrayList<>(candidates.size());
        for (PerfPublicSearchRecord record : candidates) {
            PerfPublicRowView row = toPublicRow(record, snapshots.get(record.getCycleid()));
            if (containsGrade(record.getGrade(), row.getGrade(), gradeKeyword)) {
                filtered.add(row);
            }
        }
        int from = (int) Math.min(offset, filtered.size());
        int to = Math.min(from + pageSize, filtered.size());
        return new PerfPublicPageView(new ArrayList<>(filtered.subList(from, to)),
                page, pageSize, filtered.size());
    }

    @Override
    public Map<String, Integer> publicCountsByCycles(List<String> cycleIds) {
        if (cycleIds == null || cycleIds.isEmpty()) {
            return Map.of();
        }
        List<String> distinctIds = cycleIds.stream().filter(id -> !isBlank(id)).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : publicMapper.countPublicByCycleIds(distinctIds)) {
            Object cycleId = row.get("CYCLEID");
            Object cnt = row.get("CNT");
            if (cycleId != null) {
                counts.put(String.valueOf(cycleId), cnt == null ? 0 : ((Number) cnt).intValue());
            }
        }
        return counts;
    }

    private static PerfPublicRowView toPublicRow(PerfPublicSearchRecord record, ConfSnapshot snapshot) {
        boolean noGrade = snapshot.getProject() != null && snapshot.getProject().isNoGrade();
        PerfPublicRowView row = new PerfPublicRowView();
        row.setCycleName(record.getCyclename());
        row.setObjname(record.getObjname());
        row.setOrgname(record.getOrgname());
        row.setGrade(PerfGradeOptionUtils.displayName(noGrade, record.getGrade(),
                PerfGradeOptionUtils.gradeNameMap(snapshot)));
        //仅不定档项目对外回填总分：定档项目恒 null（不公开精确分数），无总分人员同样 null 前端显“—”
        if (noGrade) {
            row.setTotalScore(record.getTotalScore());
        }
        row.setPublishBegin(record.getPublishbegin());
        row.setPublishEnd(record.getPublishend());
        return row;
    }

    /** 一批候选只按周期 ID 批量取快照，禁止逐行查询，也避免在每行重复携带 CONFJSON 大字段。 */
    private Map<String, ConfSnapshot> loadSnapshots(List<PerfPublicSearchRecord> records) {
        List<String> cycleIds = records.stream().map(PerfPublicSearchRecord::getCycleid).distinct().toList();
        Map<String, PerfCycle> cycles = new LinkedHashMap<>();
        for (List<String> batch : partition(cycleIds)) {
            for (PerfCycle cycle : cycleDao.findSnapshotsByIds(batch)) {
                cycles.put(cycle.getId(), cycle);
            }
        }
        Map<String, ConfSnapshot> snapshots = new LinkedHashMap<>();
        for (String cycleId : cycleIds) {
            PerfCycle cycle = cycles.get(cycleId);
            if (cycle == null) {
                throw new RuntimeException("考核周期数据异常，无法读取公示等次");
            }
            snapshots.put(cycleId, snapshotParser.parse(cycle));
        }
        return snapshots;
    }

    private static boolean containsGrade(String rawGrade, String displayGrade, String keyword) {
        return (rawGrade != null && rawGrade.toLowerCase().contains(keyword))
                || (displayGrade != null && displayGrade.toLowerCase().contains(keyword));
    }

    private static void validatePublishDates(PerfPublicSearchQuery query) {
        String from = validDateOrNull(query.getPublishDateFrom());
        String to = validDateOrNull(query.getPublishDateTo());
        if (from != null && to != null && from.compareTo(to) > 0) {
            throw new RuntimeException("公示开始日期的起日不能晚于止日");
        }
    }

    private static String validDateOrNull(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
            return value;
        } catch (DateTimeParseException e) {
            throw new RuntimeException("公示日期格式应为 yyyyMMdd");
        }
    }

    /*--------------------------------- 私有辅助 ---------------------------------*/

    /** 名单写入门禁（锁内调用）：5 预选；6 截止前增删；截止后/7/8/其余态全拒绝 */
    private void assertListWritable(PerfCycle cycle, String now) {
        String cstate = cycle.getCstate();
        if ("5".equals(cstate)) {
            return;
        }
        if ("6".equals(cstate)) {
            String end = cycle.getPublishend();
            if (end == null || now.compareTo(end) > 0) {
                throw new RuntimeException("公示已截止，名单成员已冻结，不能增删");
            }
            return;
        }
        if ("7".equals(cstate)) {
            throw new RuntimeException("周期已发布，公示名单已冻结");
        }
        if ("8".equals(cstate)) {
            throw new RuntimeException("周期已停止，不能修改公示名单");
        }
        throw new RuntimeException("当前周期状态不允许预选公示名单（仅校准中可预选）");
    }

    private static String currentEditor() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        if (user == null || user.getLoginname() == null || user.getLoginname().isBlank()) {
            return NONE;
        }
        return user.getLoginname();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static <T> List<List<T>> partition(List<T> all) {
        List<List<T>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }
}
