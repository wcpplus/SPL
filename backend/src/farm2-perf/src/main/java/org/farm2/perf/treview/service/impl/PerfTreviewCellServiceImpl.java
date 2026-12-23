package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewAuditDao;
import org.farm2.perf.treview.dao.PerfTreviewCellDao;
import org.farm2.perf.treview.dao.PerfTreviewDao;
import org.farm2.perf.treview.domain.CycleGradeRow;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewAudit;
import org.farm2.perf.treview.domain.PerfTreviewCell;
import org.farm2.perf.treview.dto.TreviewCellKeyDto;
import org.farm2.perf.treview.dto.TreviewMoveDto;
import org.farm2.perf.treview.dto.TreviewRecalcDto;
import org.farm2.perf.treview.service.PerfTreviewCellServiceInter;
import org.farm2.perf.treview.utils.AxisConfig;
import org.farm2.perf.treview.utils.TreviewAxisUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 盘点校准服务实现。行级 REVISION CAS（返 0 抛中文冲突）+ 硬留痕。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewCellServiceImpl implements PerfTreviewCellServiceInter {

    @Resource
    private PerfTreviewDao treviewDao;
    @Resource
    private PerfTreviewAccessService accessService;
    @Resource
    private PerfTreviewCellDao cellDao;
    @Resource
    private PerfTreviewAuditDao auditDao;

    @Transactional
    @Override
    public PerfTreviewCell move(TreviewMoveDto dto, String login) {
        requireRunning(dto.getTreviewId());
        PerfTreviewCell cell = requireCell(dto.getTreviewId(), dto.getMemberKey());
        String beforeX = cell.getCurx();
        String beforeY = cell.getCury();
        String targetX = noneIfBlank(dto.getTargetX());
        String targetY = noneIfBlank(dto.getTargetY());

        boolean beforePlaced = isPlaced(beforeX, beforeY);
        boolean targetPlaced = isPlaced(targetX, targetY);
        // 待归置→正式格=安置(3)；其余拖动=挪格(2)
        String action = (!beforePlaced && targetPlaced)
                ? PerfTreviewConstants.Action.PLACE : PerfTreviewConstants.Action.MOVE;
        String sourcetype = (!beforePlaced && targetPlaced)
                ? PerfTreviewConstants.SOURCE_MANUAL : PerfTreviewConstants.SOURCE_MOVED;

        int rows = cellDao.casUpdateCurrent(cell.getId(), targetX, targetY, sourcetype,
                dto.getExpectedRevision(), now(), login);
        if (rows == 0) {
            throw new RuntimeException("数据已被他人更新，请刷新后重试");
        }
        writeAudit(dto.getTreviewId(), dto.getMemberKey(), action,
                beforeX + "," + beforeY, targetX + "," + targetY, dto.getReason(), login);
        return cellDao.findByBiz(dto.getTreviewId(), dto.getMemberKey());
    }

    @Transactional
    @Override
    public PerfTreviewCell restore(TreviewCellKeyDto dto, String login) {
        requireRunning(dto.getTreviewId());
        PerfTreviewCell cell = requireCell(dto.getTreviewId(), dto.getMemberKey());
        if (PerfTreviewConstants.NONE.equals(cell.getOrigx()) && PerfTreviewConstants.NONE.equals(cell.getOrigy())) {
            throw new RuntimeException("该成员没有系统原始格（纯手工安置），无法一键恢复");
        }
        int rows = cellDao.casUpdateCurrent(cell.getId(), cell.getOrigx(), cell.getOrigy(),
                PerfTreviewConstants.SOURCE_AUTO, dto.getExpectedRevision(), now(), login);
        if (rows == 0) {
            throw new RuntimeException("数据已被他人更新，请刷新后重试");
        }
        writeAudit(dto.getTreviewId(), dto.getMemberKey(), PerfTreviewConstants.Action.RESTORE,
                cell.getCurx() + "," + cell.getCury(), cell.getOrigx() + "," + cell.getOrigy(),
                dto.getReason(), login);
        return cellDao.findByBiz(dto.getTreviewId(), dto.getMemberKey());
    }

    @Transactional
    @Override
    public void recalc(TreviewRecalcDto dto, String login) {
        PerfTreview treview = requireRunning(dto.getTreviewId());
        AxisConfig axisX = TreviewAxisUtils.parse(treview.getAxisxjson());
        AxisConfig axisY = TreviewAxisUtils.parse(treview.getAxisyjson());
        Map<String, CycleGradeRow> gradeX = axisX.isBindCycle() ? gradeMap(treview.getCyclexid()) : Map.of();
        Map<String, CycleGradeRow> gradeY = axisY.isBindCycle() ? gradeMap(treview.getCycleyid()) : Map.of();

        List<PerfTreviewCell> cells = cellDao.listByTreview(dto.getTreviewId());
        for (PerfTreviewCell cell : cells) {
            AxisLocate lx = locate(axisX, gradeX.get(cell.getMemberkey()));
            AxisLocate ly = locate(axisY, gradeY.get(cell.getMemberkey()));
            // TR-36：系统原始格对全员随最新绑定刷新
            String origx = lx.binId;
            String origy = ly.binId;
            String curx;
            String cury;
            String sourcetype;
            boolean manual = PerfTreviewConstants.SOURCE_MOVED.equals(cell.getSourcetype())
                    || PerfTreviewConstants.SOURCE_MANUAL.equals(cell.getSourcetype());
            if (dto.isForce() || !manual) {
                // 全部重算，或未人工动过：当前格刷新为最新原始格
                curx = origx;
                cury = origy;
                sourcetype = PerfTreviewConstants.SOURCE_AUTO;
            } else {
                // 保留人工调整：当前格不动，来源保持
                curx = cell.getCurx();
                cury = cell.getCury();
                sourcetype = cell.getSourcetype();
            }
            cell.setGradex(lx.gradeKey);
            cell.setGradey(ly.gradeKey);
            cell.setMissx(lx.miss);
            cell.setMissy(ly.miss);
            cell.setOrigx(origx);
            cell.setOrigy(origy);
            cell.setCurx(curx);
            cell.setCury(cury);
            cell.setSourcetype(sourcetype);
            int rows = cellDao.casRecalcRow(cell, cell.getRevision(), now(), login);
            if (rows == 0) {
                throw new RuntimeException("成员「" + cell.getMemberkey() + "」格位已被他人更新，重算已整笔回滚，请刷新后重试");
            }
        }
        writeAudit(dto.getTreviewId(), PerfTreviewConstants.NONE, PerfTreviewConstants.Action.RECALC,
                null, null, dto.isForce() ? "全部重算（覆盖人工结果）" : "按最新绑定重算（保留人工调整）", login);
    }

    @Override
    public List<PerfTreviewAudit> listAudit(String treviewId) {
        accessService.requireReadable(treviewId);
        return auditDao.listByTreview(treviewId);
    }

    @Override
    public List<PerfTreviewAudit> personAudit(String treviewId, String memberKey) {
        accessService.requireReadable(treviewId);
        return auditDao.listByMember(treviewId, memberKey);
    }

    // ============================ 内部辅助 ============================

    private record AxisLocate(String binId, String gradeKey, String miss) {
    }

    /** 与 generate 同口径的单轴定位：纯命名轴 NONE；绑定轴按等次/缺数态定位，漏绑归 NONE */
    private AxisLocate locate(AxisConfig axis, CycleGradeRow row) {
        if (!axis.isBindCycle()) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE, PerfTreviewConstants.MISS_NORMAL);
        }
        if (row == null) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE, PerfTreviewConstants.MISS_NO_DATA);
        }
        if (row.getExempttype() != null && !"0".equals(row.getExempttype()) && "9".equals(row.getSstate())) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE, PerfTreviewConstants.MISS_EXEMPT);
        }
        if (row.getGrade() == null || PerfTreviewConstants.NONE.equals(row.getGrade())) {
            return new AxisLocate(PerfTreviewConstants.NONE, PerfTreviewConstants.NONE, PerfTreviewConstants.MISS_NO_DATA);
        }
        return new AxisLocate(TreviewAxisUtils.locateBin(axis, row.getGrade()), row.getGrade(), PerfTreviewConstants.MISS_NORMAL);
    }

    private Map<String, CycleGradeRow> gradeMap(String cycleId) {
        Map<String, CycleGradeRow> map = new LinkedHashMap<>();
        for (CycleGradeRow row : treviewDao.listCycleGradeRows(cycleId)) {
            map.put(row.getObjkey(), row);
        }
        return map;
    }

    private boolean isPlaced(String x, String y) {
        return !PerfTreviewConstants.NONE.equals(x) && !PerfTreviewConstants.NONE.equals(y);
    }

    private void writeAudit(String treviewId, String memberKey, String action,
                            String before, String after, String reason, String login) {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        PerfTreviewAudit audit = new PerfTreviewAudit();
        audit.setTreviewid(treviewId);
        audit.setMemberkey(memberKey);
        audit.setOperkey(login);
        audit.setOpername(user != null ? user.getName() : login);
        audit.setAction(action);
        audit.setBeforeval(before);
        audit.setAfterval(after);
        audit.setReason(reason);
        FarmDbFields.initInsertBean(audit, user);
        auditDao.insert(audit);
    }

    private PerfTreview requireRunning(String treviewId) {
        PerfTreview treview = accessService.requireReadable(treviewId);
        if (!PerfTreviewConstants.TSTATE_RUNNING.equals(treview.getTstate())) {
            throw new RuntimeException("只有盘点中的项目可以校准");
        }
        return treview;
    }

    private PerfTreviewCell requireCell(String treviewId, String memberKey) {
        PerfTreviewCell cell = cellDao.findByBiz(treviewId, memberKey);
        if (cell == null) {
            throw new RuntimeException("该成员格位不存在，请刷新矩阵");
        }
        return cell;
    }

    private String noneIfBlank(String s) {
        return s == null || s.isBlank() ? PerfTreviewConstants.NONE : s.trim();
    }

    private String now() {
        return FarmTimeTool.getTimeDate14();
    }
}
