package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.PersonProfile;
import org.farm2.perf.service.impl.PerfScopeResolver;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewAuditDao;
import org.farm2.perf.treview.dao.PerfTreviewCellDao;
import org.farm2.perf.treview.dao.PerfTreviewDao;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.domain.*;
import org.farm2.perf.treview.dto.TreviewCopyDto;
import org.farm2.perf.treview.dto.TreviewGapView;
import org.farm2.perf.treview.dto.TreviewMatrixView;
import org.farm2.perf.treview.dto.TreviewSaveDto;
import org.farm2.perf.treview.service.PerfTreviewServiceInter;
import org.farm2.perf.treview.utils.AxisConfig;
import org.farm2.perf.treview.utils.TreviewAxisUtils;
import org.farm2.perf.treview.utils.TreviewGapUtils;
import org.farm2.perf.treview.utils.TreviewScopeUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 盘点项目服务实现。自动落格三形态零分支（{@link #locate} 统一处理），
 * 状态机/乐观锁/两本账口径见 P6-1 详设 §3。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewServiceImpl implements PerfTreviewServiceInter {

    @Resource
    private PerfTreviewDao treviewDao;
    @Resource
    private PerfTreviewAccessService accessService;
    @Resource
    private PerfTreviewMemberDao memberDao;
    @Resource
    private PerfTreviewCellDao cellDao;
    @Resource
    private PerfTreviewAuditDao auditDao;
    @Resource
    private org.farm2.perf.treview.dao.PerfTreviewTagDao tagDao;
    @Resource
    private PerfScopeMapper scopeMapper;
    @Resource
    private PerfScopeResolver scopeResolver;
    @Resource
    private HrEmpStatusClassifier hrStatusClassifier;
    @Resource
    private org.farm2.perf.dao.PerfPtypeDao perfPtypeDao;
    @Resource
    private org.farm2.perf.dao.PerfProjectDao perfProjectDao;

    @Override
    public DataResult search(DataQuery query) {
        accessService.restrictQuery(query);
        query.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        return treviewDao.queryData(query);
    }

    @Override
    public PerfTreview detail(String id) {
        return requireProject(id);
    }

    @Transactional
    @Override
    public String add(TreviewSaveDto dto, String login) {
        if (dto.getName() == null || dto.getName().isBlank()) {
            throw new RuntimeException("盘点项目名称必填");
        }
        AxisConfig axisX = TreviewAxisUtils.validate(TreviewAxisUtils.parse(dto.getAxisxjson()));
        AxisConfig axisY = TreviewAxisUtils.validate(TreviewAxisUtils.parse(dto.getAxisyjson()));

        PerfTreview entity = new PerfTreview();
        entity.setName(dto.getName().trim());
        entity.setNote(blankToNull(dto.getNote()));
        entity.setCyclexid(noneIfBlank(dto.getCyclexid()));
        entity.setCycleyid(noneIfBlank(dto.getCycleyid()));
        entity.setAxisxjson(TreviewAxisUtils.stringify(axisX));
        entity.setAxisyjson(TreviewAxisUtils.stringify(axisY));
        entity.setScopesnapjson(TreviewScopeUtils.normalize(dto.getScopesnapjson()));
        entity.setQuotajson(dto.getQuotajson());
        entity.setTstate(PerfTreviewConstants.TSTATE_DRAFT);
        entity.setRevision(0);
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        treviewDao.insert(entity);
        return entity.getId();
    }

    @Transactional
    @Override
    public void edit(TreviewSaveDto dto, String login) {
        PerfTreview entity = requireProject(dto.getId());
        if (entity.getRevision() == null || !entity.getRevision().equals(dto.getRevision())) {
            throw new RuntimeException("数据已被他人更新，请刷新后重试");
        }
        String tstate = entity.getTstate();
        if (PerfTreviewConstants.TSTATE_FINALIZED.equals(tstate)
                || PerfTreviewConstants.TSTATE_VOID.equals(tstate)) {
            throw new RuntimeException("已定稿或作废的项目不可编辑");
        }

        AxisConfig axisX = TreviewAxisUtils.validate(TreviewAxisUtils.parse(dto.getAxisxjson()));
        AxisConfig axisY = TreviewAxisUtils.validate(TreviewAxisUtils.parse(dto.getAxisyjson()));

        if (PerfTreviewConstants.TSTATE_RUNNING.equals(tstate)) {
            // TR-34 锁轴结构：态1 只许改绑定与档名，档数/档身份不可变
            assertStructureLocked(TreviewAxisUtils.parse(entity.getAxisxjson()), axisX, "横轴");
            assertStructureLocked(TreviewAxisUtils.parse(entity.getAxisyjson()), axisY, "纵轴");
            if (!safeEquals(entity.getCyclexid(), noneIfBlank(dto.getCyclexid()))
                    || !safeEquals(entity.getCycleyid(), noneIfBlank(dto.getCycleyid()))) {
                throw new RuntimeException("矩阵生成后周期绑定已锁定，调整结构请作废重建");
            }
        } else {
            // 草稿态可全改
            entity.setCyclexid(noneIfBlank(dto.getCyclexid()));
            entity.setCycleyid(noneIfBlank(dto.getCycleyid()));
            entity.setScopesnapjson(TreviewScopeUtils.normalize(dto.getScopesnapjson()));
        }
        entity.setName(dto.getName().trim());
        entity.setNote(blankToNull(dto.getNote()));
        entity.setAxisxjson(TreviewAxisUtils.stringify(axisX));
        entity.setAxisyjson(TreviewAxisUtils.stringify(axisY));
        entity.setQuotajson(dto.getQuotajson());
        entity.setRevision(entity.getRevision() + 1);
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        treviewDao.update(entity);
    }

    @Transactional
    @Override
    public void voidProject(String id, String login) {
        PerfTreview entity = requireProject(id);
        if (PerfTreviewConstants.TSTATE_VOID.equals(entity.getTstate())) {
            throw new RuntimeException("项目已是作废状态");
        }
        entity.setTstate(PerfTreviewConstants.TSTATE_VOID);
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        treviewDao.update(entity);
        writeProjectAudit(entity.getId(), PerfTreviewConstants.Action.VOID, null, login);
    }

    @Override
    public List<CycleOptionRow> cycleOptions() {
        return treviewDao.listPublishedGradeCycles();
    }

    @Override
    public List<AxisConfig.GradeOption> cycleGrades(String cycleId) {
        String gradeJson = treviewDao.findCycleGradeJson(cycleId);
        if (gradeJson == null || gradeJson.isBlank()) {
            throw new RuntimeException("所选周期不是已发布定档周期，或等次配置不存在");
        }
        com.alibaba.fastjson2.JSONArray grades = com.alibaba.fastjson2.JSON.parseObject(gradeJson)
                .getJSONArray("grades");
        List<AxisConfig.GradeOption> out = new ArrayList<>();
        if (grades == null || grades.isEmpty()) {
            throw new RuntimeException("所选周期的等次配置为空，无法快捷生成");
        }
        for (int i = 0; i < grades.size(); i++) {
            com.alibaba.fastjson2.JSONObject g = grades.getJSONObject(i);
            AxisConfig.GradeOption opt = new AxisConfig.GradeOption();
            opt.setGradeKey(g.getString("key"));
            opt.setGradeName(g.getString("name"));
            out.add(opt);
        }
        return out;
    }

    @Override
    public Map<String, Object> cyclePage(org.farm2.perf.treview.dto.CyclePageDto dto) {
        int page = dto.getPage() == null || dto.getPage() < 1 ? 1 : dto.getPage();
        int pageSize = dto.getPageSize() == null || dto.getPageSize() < 1 ? 10 : dto.getPageSize();
        String keyword = dto.getKeyword() == null || dto.getKeyword().isBlank() ? null : dto.getKeyword().trim();
        String projectId = dto.getProjectId() == null || dto.getProjectId().isBlank() ? null : dto.getProjectId().trim();
        List<String> projectIds = null;
        boolean emptyResult = false;
        String categoryId = dto.getCategoryId() == null || dto.getCategoryId().isBlank() ? null : dto.getCategoryId().trim();
        // 分类子树过滤（借 perfcycle 口径：treecode 前缀解析子树分类 → 分类下项目 IN）；单项目优先
        if (categoryId != null && projectId == null) {
            List<org.farm2.perf.domain.PerfPtype> subtree = perfPtypeDao.findById(categoryId) == null
                    ? List.of() : perfPtypeDao.findSubNodes(categoryId);
            List<String> catIds = subtree.stream().map(org.farm2.perf.domain.PerfPtype::getId).toList();
            projectIds = perfProjectDao.findIdsByCategories(catIds);
            if (projectIds.isEmpty()) {
                emptyResult = true;
            }
        }
        long offset = (long) (page - 1) * pageSize;
        List<CycleOptionRow> rows = emptyResult ? List.of()
                : treviewDao.cyclePage(keyword, projectId, projectIds, emptyResult, offset, pageSize);
        int total = emptyResult ? 0 : treviewDao.cyclePageCount(keyword, projectId, projectIds, emptyResult);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("data", rows);
        result.put("totalSize", total);
        result.put("totalPage", (total + pageSize - 1) / pageSize);
        result.put("page", page);
        result.put("pageSize", pageSize);
        return result;
    }

    @Transactional
    @Override
    public void generate(String id, String login) {
        PerfTreview treview = requireProject(id);
        if (!PerfTreviewConstants.TSTATE_DRAFT.equals(treview.getTstate())) {
            throw new RuntimeException("只有草稿态项目可以生成矩阵");
        }
        List<PerfTreviewMember> members = memberDao.listActiveByTreview(id);
        if (members.isEmpty()) {
            throw new RuntimeException("成员名单为空，请先圈定成员再生成矩阵");
        }
        AxisConfig axisX = TreviewAxisUtils.parse(treview.getAxisxjson());
        AxisConfig axisY = TreviewAxisUtils.parse(treview.getAxisyjson());
        Map<String, CycleGradeRow> gradeX = axisX.isBindCycle()
                ? gradeMap(treview.getCyclexid()) : Map.of();
        Map<String, CycleGradeRow> gradeY = axisY.isBindCycle()
                ? gradeMap(treview.getCycleyid()) : Map.of();

        List<PerfTreviewCell> cells = new ArrayList<>();
        for (PerfTreviewMember member : members) {
            String key = member.getMemberkey();
            AxisLocate lx = locate(axisX, gradeX.get(key));
            AxisLocate ly = locate(axisY, gradeY.get(key));

            PerfTreviewCell cell = new PerfTreviewCell();
            cell.setTreviewid(id);
            cell.setMemberkey(key);
            cell.setGradex(lx.gradeKey);
            cell.setGradey(ly.gradeKey);
            cell.setMissx(lx.miss);
            cell.setMissy(ly.miss);
            cell.setOrigx(lx.binId);
            cell.setOrigy(ly.binId);
            cell.setCurx(lx.binId);
            cell.setCury(ly.binId);
            cell.setSourcetype(PerfTreviewConstants.SOURCE_AUTO);
            cell.setRevision(0);
            FarmDbFields.initInsertBean(cell, FarmUserContextLoader.getCurrentUser());
            cells.add(cell);
        }
        // 草稿态理论无 cell，删除仅为重复生成兜底
        cellDao.deleteByTreview(id);
        cellDao.batchInsert(cells);

        treview.setTstate(PerfTreviewConstants.TSTATE_RUNNING);
        FarmDbFields.initUpdateBean(treview, FarmUserContextLoader.getCurrentUser());
        treviewDao.update(treview);
    }

    @Override
    public TreviewMatrixView matrix(String id) {
        PerfTreview treview = requireProject(id);
        TreviewMatrixView view = new TreviewMatrixView();
        view.setTreview(treview);
        view.setAxisX(TreviewAxisUtils.parse(treview.getAxisxjson()));
        view.setAxisY(TreviewAxisUtils.parse(treview.getAxisyjson()));

        List<PerfTreviewMember> members = memberDao.listActiveByTreview(id);
        List<PerfTreviewCell> cells = cellDao.listByTreview(id);
        Map<String, PerfTreviewCell> cellMap = new LinkedHashMap<>();
        for (PerfTreviewCell c : cells) {
            cellMap.put(c.getMemberkey(), c);
        }

        List<String> keys = members.stream().map(PerfTreviewMember::getMemberkey).toList();
        Map<String, PersonProfile> profileMap = loadProfileMap(keys);
        Map<String, String> nameMap = scopeResolver.nameMap(keys);
        HrEmpStatusClassifier.Snapshot snapshot = hrStatusClassifier.load();
        Map<String, String> statusMap = snapshot.statusCodes();
        Set<String> universe = snapshot.universe();

        List<TreviewMatrixView.MemberRow> rows = new ArrayList<>();
        int placed = 0;
        for (PerfTreviewMember member : members) {
            String key = member.getMemberkey();
            TreviewMatrixView.MemberRow row = new TreviewMatrixView.MemberRow();
            row.setMemberkey(key);

            PersonProfile profile = profileMap.get(key);
            boolean canceled = !universe.contains(key) && profile == null;
            row.setAccountCanceled(canceled);
            if (canceled) {
                // TR-29 双轨兜底：实时查无此人，回退入册冗余快照
                row.setName(member.getNamesnap());
                row.setOrgname(member.getOrgnamesnap());
                row.setPostname(member.getPostnamesnap());
            } else if (profile != null) {
                row.setName(profile.getName());
                row.setOrgname(profile.getOrgname());
                row.setPostname(profile.getPostname());
            } else {
                // 无主岗但账号在：姓名投影兜底，机构/岗位回退快照
                row.setName(nameMap.getOrDefault(key, member.getNamesnap()));
                row.setOrgname(member.getOrgnamesnap());
                row.setPostname(member.getPostnamesnap());
            }
            row.setEmpstatus(statusMap.get(key));

            PerfTreviewCell cell = cellMap.get(key);
            if (cell != null) {
                row.setGradex(cell.getGradex());
                row.setGradey(cell.getGradey());
                row.setMissx(cell.getMissx());
                row.setMissy(cell.getMissy());
                row.setOrigx(cell.getOrigx());
                row.setOrigy(cell.getOrigy());
                row.setCurx(cell.getCurx());
                row.setCury(cell.getCury());
                row.setSourcetype(cell.getSourcetype());
                row.setRevision(cell.getRevision());
                if (!PerfTreviewConstants.NONE.equals(cell.getCurx())
                        && !PerfTreviewConstants.NONE.equals(cell.getCury())) {
                    placed++;
                }
            }
            rows.add(row);
        }
        view.setMembers(rows);
        view.setTotal(rows.size());
        view.setPlaced(placed);
        return view;
    }

    @Override
    public TreviewGapView gaps(String id) {
        return TreviewGapUtils.build(matrix(id));
    }

    @Transactional
    @Override
    public String copy(TreviewCopyDto dto, String login) {
        PerfTreview source = requireProject(dto.getSourceId());
        if (PerfTreviewConstants.TSTATE_VOID.equals(source.getTstate())) {
            throw new RuntimeException("作废项目不可复制");
        }
        AxisConfig axisX = TreviewAxisUtils.parse(source.getAxisxjson());
        AxisConfig axisY = TreviewAxisUtils.parse(source.getAxisyjson());
        regenerateBinIds(axisX);
        regenerateBinIds(axisY);

        PerfTreview entity = new PerfTreview();
        entity.setName(dto.getNewName() != null && !dto.getNewName().isBlank()
                ? dto.getNewName().trim() : source.getName() + "-副本");
        entity.setNote(null);
        entity.setCyclexid(source.getCyclexid());
        entity.setCycleyid(source.getCycleyid());
        entity.setAxisxjson(TreviewAxisUtils.stringify(axisX));
        entity.setAxisyjson(TreviewAxisUtils.stringify(axisY));
        entity.setScopesnapjson(source.getScopesnapjson());
        entity.setQuotajson(source.getQuotajson());
        entity.setTstate(PerfTreviewConstants.TSTATE_DRAFT);
        entity.setRevision(0);
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        treviewDao.insert(entity);
        // 复制连名单一起带（2026-11-28 拍板）：复制所有在名单成员（STATE=1），
        // 不复制格位/标签/留痕等运行结果；快照与入册方式原样保留
        for (PerfTreviewMember sm : memberDao.listActiveByTreview(source.getId())) {
            PerfTreviewMember nm = new PerfTreviewMember();
            nm.setTreviewid(entity.getId());
            nm.setMemberkey(sm.getMemberkey());
            nm.setNamesnap(sm.getNamesnap());
            nm.setOrgnamesnap(sm.getOrgnamesnap());
            nm.setPostnamesnap(sm.getPostnamesnap());
            nm.setJoinsource(sm.getJoinsource());
            FarmDbFields.initInsertBean(nm, FarmUserContextLoader.getCurrentUser());
            memberDao.insert(nm);
        }
        return entity.getId();
    }

    @Transactional
    @Override
    public void finalizeProject(String id, String login) {
        PerfTreview treview = requireProject(id);
        if (!PerfTreviewConstants.TSTATE_RUNNING.equals(treview.getTstate())) {
            throw new RuntimeException("只有盘点中的项目可以定稿");
        }
        treview.setTstate(PerfTreviewConstants.TSTATE_FINALIZED);
        FarmDbFields.initUpdateBean(treview, FarmUserContextLoader.getCurrentUser());
        treviewDao.update(treview);
        writeProjectAudit(id, PerfTreviewConstants.Action.FINALIZE, null, login);
    }

    @Transactional
    @Override
    public void reopenProject(String id, String login) {
        PerfTreview treview = requireProject(id);
        if (!PerfTreviewConstants.TSTATE_FINALIZED.equals(treview.getTstate())) {
            throw new RuntimeException("只有已定稿的项目可以退回修订");
        }
        // TR-33：退回不解锁名单，仅重开格位/标签/配额修订
        treview.setTstate(PerfTreviewConstants.TSTATE_RUNNING);
        FarmDbFields.initUpdateBean(treview, FarmUserContextLoader.getCurrentUser());
        treviewDao.update(treview);
        writeProjectAudit(id, PerfTreviewConstants.Action.REOPEN, null, login);
    }

    @Transactional
    @Override
    public void batchPurge(List<String> ids, String login) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请先勾选要删除的作废项目");
        }
        for (String id : ids) {
            PerfTreview treview = accessService.requireReadable(id);
            if (!PerfTreviewConstants.TSTATE_VOID.equals(treview.getTstate())) {
                throw new RuntimeException("只能删除已作废的项目，请刷新后重选");
            }
            memberDao.deleteByTreview(id);
            cellDao.deleteByTreview(id);
            tagDao.deleteByTreview(id);
            auditDao.deleteByTreview(id);
            treviewDao.physicalDelete(id);
        }
    }

    // ============================ 内部辅助 ============================

    /** 单轴定位结果：轴档 binId（NONE=未归置）、源等次、缺数态 */
    private record AxisLocate(String binId, String gradeKey, String miss) {
    }

    /**
     * 三形态统一落格：纯命名轴直接 NONE；绑定轴按参与人行的等次/缺数态定位。
     * 无参与人行（无 sheet/离职）=无考核数据；依法不定档=EXEMPT；有等次走绑定映射，漏绑归 NONE。
     */
    private AxisLocate locate(AxisConfig axis, CycleGradeRow row) {
        if (!axis.isBindCycle()) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE,
                    PerfTreviewConstants.MISS_NORMAL);
        }
        if (row == null) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE,
                    PerfTreviewConstants.MISS_NO_DATA);
        }
        if (row.getExempttype() != null && !"0".equals(row.getExempttype())
                && "9".equals(row.getSstate())) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE,
                    PerfTreviewConstants.MISS_EXEMPT);
        }
        if (row.getGrade() == null || PerfTreviewConstants.NONE.equals(row.getGrade())) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE,
                    PerfTreviewConstants.MISS_NO_DATA);
        }
        return new AxisLocate(TreviewAxisUtils.locateBin(axis, row.getGrade()), row.getGrade(),
                PerfTreviewConstants.MISS_NORMAL);
    }

    private Map<String, CycleGradeRow> gradeMap(String cycleId) {
        Map<String, CycleGradeRow> map = new LinkedHashMap<>();
        for (CycleGradeRow row : treviewDao.listCycleGradeRows(cycleId)) {
            map.put(row.getObjkey(), row);
        }
        return map;
    }

    private Map<String, PersonProfile> loadProfileMap(List<String> keys) {
        Map<String, PersonProfile> map = new LinkedHashMap<>();
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(keys));
        for (int from = 0; from < distinct.size(); from += 500) {
            List<String> batch = distinct.subList(from, Math.min(from + 500, distinct.size()));
            for (PersonProfile p : scopeMapper.findPersonProfiles(batch)) {
                map.putIfAbsent(p.getUserkey(), p);
            }
        }
        return map;
    }

    /** 态1 结构锁校验：档数与 binId 集合必须与生成时一致（TR-34） */
    private void assertStructureLocked(AxisConfig oldAxis, AxisConfig newAxis, String label) {
        if (oldAxis.getBins().size() != newAxis.getBins().size()) {
            throw new RuntimeException(label + "轴档数量已锁定，矩阵生成后不可增减轴档，调整结构请作废重建");
        }
        Set<String> oldIds = new HashSet<>();
        for (AxisConfig.AxisBin b : oldAxis.getBins()) {
            oldIds.add(b.getBinId());
        }
        for (AxisConfig.AxisBin b : newAxis.getBins()) {
            if (!oldIds.contains(b.getBinId())) {
                throw new RuntimeException(label + "轴档身份已锁定，不可新增/替换轴档，调整结构请作废重建");
            }
        }
    }

    private void regenerateBinIds(AxisConfig axis) {
        for (AxisConfig.AxisBin bin : axis.getBins()) {
            bin.setBinId(TreviewAxisUtils.newBinId());
        }
    }

    private void writeProjectAudit(String treviewId, String action, String reason, String login) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        PerfTreviewAudit audit = new PerfTreviewAudit();
        audit.setTreviewid(treviewId);
        audit.setMemberkey(PerfTreviewConstants.NONE);
        audit.setOperkey(login);
        audit.setOpername(user != null ? user.getName() : login);
        audit.setAction(action);
        audit.setReason(reason);
        FarmDbFields.initInsertBean(audit, user);
        auditDao.insert(audit);
    }

    private PerfTreview requireProject(String id) {
        return accessService.requireReadable(id);
    }

    private String noneIfBlank(String s) {
        return s == null || s.isBlank() ? PerfTreviewConstants.NONE : s.trim();
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private boolean safeEquals(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
}
