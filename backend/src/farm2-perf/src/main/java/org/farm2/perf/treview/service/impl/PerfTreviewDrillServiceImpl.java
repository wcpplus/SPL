package org.farm2.perf.treview.service.impl;

import jakarta.annotation.Resource;
import org.farm2.perf.constant.PerfR4Constants;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.service.PerfCalibrationServiceInter;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.dto.TreviewDrillSheetView;
import org.farm2.perf.treview.service.PerfTreviewDrillServiceInter;
import org.farm2.perf.treview.utils.AxisConfig;
import org.farm2.perf.treview.utils.TreviewAxisUtils;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * 人才盘点结果依据钻取实现。请求不接收 cycleId/sheetId，二者只能由项目绑定轴与名单成员推导；
 * 所有硬校都在调用正式计算器前完成，避免越权请求触发昂贵的全场计算。
 *
 * @author farm2-perf
 */
@Service
public class PerfTreviewDrillServiceImpl implements PerfTreviewDrillServiceInter {

    @Resource
    private PerfTreviewAccessService accessService;
    @Resource
    private PerfTreviewMemberDao memberDao;
    @Resource
    private PerfCycleDao cycleDao;
    @Resource
    private PerfProjectDao projectDao;
    @Resource
    private PerfSheetDao sheetDao;
    @Resource
    private PerfCalibrationServiceInter calibrationService;

    @Override
    public TreviewDrillSheetView sheet(String treviewId, String memberKey, String axis, String login) {
        PerfTreview project = requireReadableProject(treviewId, login);
        requireActiveMember(treviewId, memberKey);
        String cycleId = requireBoundCycle(project, axis);
        PerfCycle cycle = cycleDao.findById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())
                || !PerfR4Constants.CSTATE_PUBLISHED.equals(cycle.getCstate())) {
            throw new RuntimeException("绑定周期不存在或不是已发布状态，不能查看结果依据");
        }
        PerfSheet sheet = sheetDao.findByCycleAndObjkey(cycleId, memberKey);
        if (sheet == null) {
            throw new RuntimeException("该成员在此绑定周期没有考核结果依据");
        }

        // 复用正式只读装配：publicScheme + 仅目标人开 traces 的当前完整结果。
        PerfCalibrationSheetView full = calibrationService.sheet(sheet.getId());
        PerfProject perfProject = projectDao.findById(cycle.getProjectid());
        TreviewDrillSheetView view = new TreviewDrillSheetView();
        view.setCycleId(cycleId);
        view.setCycleName(cycle.getName());
        view.setProjectName(perfProject == null ? null : perfProject.getName());
        view.setCstate(PerfR4Constants.CSTATE_PUBLISHED);
        view.setScheme(full.getScheme());
        view.setResult(full.getResult());
        return view;
    }

    private PerfTreview requireReadableProject(String treviewId, String login) {
        PerfTreview project = accessService.requireReadable(treviewId, login);
        if (PerfTreviewConstants.TSTATE_VOID.equals(project.getTstate())) {
            throw new RuntimeException("作废项目不能查看结果依据");
        }
        return project;
    }

    private void requireActiveMember(String treviewId, String memberKey) {
        PerfTreviewMember member = memberKey == null ? null : memberDao.findByBiz(treviewId, memberKey);
        if (member == null || !"1".equals(member.getState())) {
            throw new RuntimeException("该成员不在当前盘点项目名单中");
        }
    }

    private String requireBoundCycle(PerfTreview project, String rawAxis) {
        String axis = rawAxis == null ? "" : rawAxis.trim().toUpperCase(Locale.ROOT);
        if (!"X".equals(axis) && !"Y".equals(axis)) {
            throw new RuntimeException("钻取轴只能是 X 或 Y");
        }
        boolean x = "X".equals(axis);
        String cycleId = x ? project.getCyclexid() : project.getCycleyid();
        AxisConfig config = TreviewAxisUtils.parse(x ? project.getAxisxjson() : project.getAxisyjson());
        if (!config.isBindCycle() || cycleId == null || PerfTreviewConstants.NONE.equals(cycleId)) {
            throw new RuntimeException("该轴未绑定考核周期，没有可钻取的结果依据");
        }
        if (!cycleId.equals(config.getCycleId())) {
            throw new RuntimeException("轴配置与项目周期绑定不一致，请先修正盘点配置");
        }
        return cycleId;
    }
}
