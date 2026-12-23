package org.farm2.hr.service.impl;

import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.luser.domain.LocalUser;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工导入逐行写入器：每行一个独立事务（REQUIRES_NEW），单行失败回滚该行、
 * 不影响其他行；所有写操作走既有服务收口（建档/onboard/regularize/档案保存），不直插业务表。
 *
 * @author SPL
 */
@Component
public class HrEmpImportRowWriter {

    public static final String ACTION_NEW = "NEW";
    public static final String ACTION_UPDATE = "UPDATE";
    /** 员工状态：未入职/试用/正式 */
    public static final String STATUS_NOT_JOINED = "0";
    public static final String STATUS_PROBATION = "1";
    public static final String STATUS_ONJOB = "2";

    private final LocalUserServiceInter localUserService;
    private final HrEmpLifecycleServiceInter lifecycleService;
    private final HrEmpProfileServiceInter profileService;

    public HrEmpImportRowWriter(LocalUserServiceInter localUserService,
                                HrEmpLifecycleServiceInter lifecycleService,
                                HrEmpProfileServiceInter profileService) {
        this.localUserService = localUserService;
        this.lifecycleService = lifecycleService;
        this.profileService = profileService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(HrEmpImportRowPlan plan) {
        if (ACTION_NEW.equals(plan.action)) {
            writeNew(plan);
        } else {
            writeUpdate(plan);
        }
    }

    private void writeNew(HrEmpImportRowPlan plan) {
        //1. 建账号（默认密码/默认头像/查重/USER.ADD 事件均在收口内）
        LocalUser user = new LocalUser();
        user.setLoginname(plan.loginname);
        user.setName(plan.name);
        user.setOrgid(plan.orgid);
        user.setNote(plan.note);
        user.setType("1");
        user.setState("1");
        localUserService.insertLocalUserEntity(user);

        //2. 任职（未入职=只建档；试用/正式都走事件路径，入职日即定岗生效日）
        if (STATUS_PROBATION.equals(plan.status)) {
            LifecycleOnboardDto onboard = new LifecycleOnboardDto();
            onboard.setUserkey(plan.loginname);
            onboard.setOrgid(plan.orgid);
            onboard.setEventdate(plan.eventdate8);
            onboard.setPositionid(plan.positionid);
            onboard.setChangetype("1");
            onboard.setNote(plan.note);
            lifecycleService.onboard(onboard);
        } else if (STATUS_ONJOB.equals(plan.status)) {
            //正式（历史已转正员工）：入职 + 同日转正 → 事件态正式（无"推定"标记），入职日期有值
            LifecycleOnboardDto onboard = new LifecycleOnboardDto();
            onboard.setUserkey(plan.loginname);
            onboard.setOrgid(plan.orgid);
            onboard.setEventdate(plan.eventdate8);
            onboard.setPositionid(plan.positionid);
            onboard.setChangetype("1");
            onboard.setNote(plan.note);
            lifecycleService.onboard(onboard);
            LifecycleRegularizeDto regularize = new LifecycleRegularizeDto();
            regularize.setUserkey(plan.loginname);
            regularize.setEventdate(plan.eventdate8);
            regularize.setNote(plan.note);
            lifecycleService.regularize(regularize);
        }

        //3. 档案（新人无旧值，直接保存；空 map 也允许——模板无必填档案列时）
        profileService.saveImportProfile(plan.loginname, plan.profileValues, true);
    }

    private void writeUpdate(HrEmpImportRowPlan plan) {
        //更新只动姓名/机构(可选)/备注 + 档案合并；不重置密码、不触发生命周期/任职变动。
        //editLocalUserByImport：只更新导入允许的字段，不处理用户类型/状态，
        //USER.UPDATE 事件由收口内发一条（objectId=登录名），此处不重复补发
        localUserService.editLocalUserByImport(plan.loginname, plan.name,
                plan.updateOrg ? plan.orgid : null, plan.note);
        profileService.saveImportProfile(plan.loginname, plan.profileValues, false);
    }
}
