package org.farm2.hr.face;

import org.farm2.flow.face.FlowAssigneeFace;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 工作流 HR 能力 SPI 的 HR 实现（M4.2）：
 * 直属上级取汇报关系台账；上级机构职务按"主岗机构→沿父机构递归"查找；
 * 发起岗位范围按在任任职台账命中。
 *
 * @author SPL
 */
@Service
public class FlowAssigneeFaceImpl implements FlowAssigneeFace {

    @Autowired
    private HrEmpManagerServiceInter hrEmpManagerService;
    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private LocalOrgServiceInter localOrgService;
    @Autowired
    private HrPositionServiceInter hrPositionService;
    @Autowired
    private HrDutyDao hrDutyDao;
    @Autowired
    private HrEmpLifecycleServiceInter hrEmpLifecycleService;

    @Override
    public String getDirectManager(String userkey) {
        HrEmpManager current = hrEmpManagerService.getCurrentManager(userkey);
        if (current == null) {
            return null;
        }
        String managerkey = current.getManagerkey();
        if (managerkey == null || "NONE".equals(managerkey)) {
            return null;
        }
        return managerkey;
    }

    @Override
    public String getDutyUporg(String anchorUserKey, String dutyid) {
        if (dutyid == null || dutyid.isEmpty() || "NONE".equals(dutyid)) {
            return null;
        }
        //从锚点用户当前主岗机构起步；无主岗无法定位递归起点
        String orgid = hrEmpPositionDao.findMainOrgid(anchorUserKey);
        if (orgid == null || "NONE".equals(orgid)) {
            return null;
        }
        return findDutyUpwards(orgid, dutyid, anchorUserKey, null);
    }

    @Override
    public String getManagerByPosition(String positionCode) {
        HrPosition position = positionCode == null ? null : hrPositionService.getByCode(positionCode);
        if (position == null) {
            return null;
        }
        //岗位当前主岗在任者；空挂则按岗位所在机构推导负责人
        //（调岗审批等场景基准岗位常空挂：人还没调入，仍需解析出"该岗位的上级"）
        String holder = hrEmpPositionDao.findCurrentHolder(position.getId());
        if (holder == null || "NONE".equals(holder)) {
            String orgid = position.getOrgid();
            if (orgid == null || "NONE".equals(orgid)) {
                return null;
            }
            //锚点=岗位职务（职务级别口径）：同职务级别互不指认，沿机构子树就近找更高级别管理者
            String charge = hrEmpManagerService.deriveChargeOfOrg(orgid, position.getDutyid());
            return "NONE".equals(charge) ? null : charge;
        }
        //在任者的直属上级（复用人员基准的汇报线）
        return getDirectManager(holder);
    }

    @Override
    public String getDutyUporgByPosition(String positionCode, String dutyid) {
        if (dutyid == null || dutyid.isEmpty() || "NONE".equals(dutyid)) {
            return null;
        }
        HrPosition position = positionCode == null ? null : hrPositionService.getByCode(positionCode);
        //岗位不存在或无所属机构：无法定位递归起点
        if (position == null || position.getOrgid() == null || "NONE".equals(position.getOrgid())) {
            return null;
        }
        //岗位所属机构起步，沿父链向上；不排除任何人（岗位基准没有"本人"语义）
        return findDutyUpwards(position.getOrgid(), dutyid, null, null);
    }

    @Override
    public String getDirectManagerTrace(String userkey) {
        //汇报线=定岗/换上级时落库的快照：轨迹只能讲台账事实（类型/备注/生效日），非重演推导
        HrEmpManager line = hrEmpManagerService.getCurrentManager(userkey);
        if (line == null || line.getManagerkey() == null || "NONE".equals(line.getManagerkey())) {
            return "无有效汇报线（该用户将解析为空）";
        }
        String type = "2".equals(line.getReltype()) ? "手工指定" : "自动推导";
        StringBuilder text = new StringBuilder("汇报线[").append(type).append("]：")
                .append(userkey).append("→").append(line.getManagerkey())
                .append("（生效日 ").append(line.getStartdate()).append("）");
        if (line.getNote() != null && !line.getNote().isBlank()) {
            text.append("；备注：").append(line.getNote());
        }
        return text.toString();
    }

    @Override
    public String getDutyUporgTrace(String anchorUserKey, String dutyid) {
        String orgid = hrEmpPositionDao.findMainOrgid(anchorUserKey);
        if (orgid == null || "NONE".equals(orgid)) {
            return "基准人员 " + anchorUserKey + " 无当前主岗，无法定位机构链起点";
        }
        StringBuilder trace = new StringBuilder("机构链重演（自主岗机构沿父链向上）：");
        findDutyUpwards(orgid, dutyid, anchorUserKey, trace);
        return trace.toString();
    }

    @Override
    public String getDutyUporgByPositionTrace(String positionCode, String dutyid) {
        HrPosition position = hrPositionService.getByCode(positionCode);
        if (position == null) {
            return "基准岗位编码不存在：" + positionCode;
        }
        StringBuilder trace = new StringBuilder("机构链重演（自岗位所属机构沿父链向上）：");
        findDutyUpwards(position.getOrgid(), dutyid, null, trace);
        return trace.toString();
    }

    @Override
    public String getPositionNameByCode(String positionCode) {
        HrPosition position = positionCode == null ? null : hrPositionService.getByCode(positionCode);
        return position == null ? null : position.getName();
    }

    /**
     * 从起始机构沿父链向上，返回首个担任目标职务的在任者。
     * visited 防机构树异常成环；excludeUser 非空时排除该用户（人员基准不把自己当上级）。
     * trace 非空时同步拼装机构链重演步骤（执行人测试面板用；传 null=运行时路径零开销）。
     */
    private String findDutyUpwards(String startOrgid, String dutyid, String excludeUser,
                                   StringBuilder trace) {
        Set<String> visited = new HashSet<>();
        String cursor = startOrgid;
        String dutyName = dutyNameOf(dutyid);
        while (cursor != null && !"NONE".equals(cursor) && visited.add(cursor)) {
            String holder = hrEmpPositionDao.findDutyHolderInOrg(cursor, dutyid, excludeUser);
            String orgName = orgNameOf(cursor);
            if (holder != null && !"NONE".equals(holder)) {
                if (trace != null) {
                    trace.append(orgName).append("（命中 职务[").append(dutyName).append("]=")
                            .append(holder).append("）");
                }
                return holder;
            }
            if (trace != null) {
                trace.append(orgName).append("（职务[").append(dutyName).append("]未命中）→ ");
            }
            LocalOrg org = localOrgService.getLocalOrgById(cursor);
            cursor = org == null ? null : org.getParentid();
        }
        if (trace != null) {
            trace.append("机构链到顶，未找到职务[").append(dutyName).append("]在任者");
        }
        return null;
    }

    /** 机构显示名（取不到退化机构 ID） */
    private String orgNameOf(String orgid) {
        LocalOrg org = localOrgService.getLocalOrgById(orgid);
        return org == null || org.getName() == null ? orgid : org.getName();
    }

    /** 职务显示名（取不到退化职务 ID） */
    private String dutyNameOf(String dutyid) {
        HrDuty duty = hrDutyDao.findById(dutyid);
        return duty == null || duty.getName() == null ? dutyid : duty.getName();
    }

    @Override
    public List<String> getPositionHolders(java.util.Collection<String> positionIds) {
        if (positionIds == null || positionIds.isEmpty()) {
            return List.of();
        }
        //sanitize：去空白/NONE，免把占位值喂进 IN
        Set<String> ids = new HashSet<>();
        for (String id : positionIds) {
            if (id != null && !id.isBlank() && !"NONE".equals(id.trim())) {
                ids.add(id.trim());
            }
        }
        return ids.isEmpty() ? List.of() : hrEmpPositionDao.findHoldersByPositionIds(ids);
    }

    @Override
    public String getEmpStatus(String userkey) {
        //与 HrEmpStatusClassifier 单点同口径：最新有效生命周期事件优先
        String code = hrEmpLifecycleService.getCurrentStatusCode(userkey);
        if (code != null) {
            return code;
        }
        //无事件但有当前主岗 → 正式(推定)；两者皆无（含管理员等无档案账号）→ 未入职(0)
        String mainOrgid = hrEmpPositionDao.findMainOrgid(userkey);
        if (mainOrgid != null && !"NONE".equals(mainOrgid)) {
            return HrEmpStatusClassifier.STATUS_REGULAR;
        }
        return HrEmpStatusClassifier.STATUS_NOT_ONBOARD;
    }

    @Override
    public boolean userHoldsPosition(String userkey, String positionId) {
        List<?> rows = hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("POSITIONID", positionId, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false))
                .getData();
        return !rows.isEmpty();
    }
}
