package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrJobSeriesDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrJobLevel;
import org.farm2.hr.domain.HrJobSeries;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.domain.HrPositionRole;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.dto.EmpCorrectDto;
import org.farm2.hr.dto.EmpEndDto;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工任职（12 条应用层规则的主落点；所有写操作一个事务一次提交）
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrEmpPositionServiceImpl implements HrEmpPositionServiceInter {

    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private HrPositionDao hrPositionDao;
    @Autowired
    private HrEmpManagerServiceInter hrEmpManagerServiceImpl;
    @Autowired
    private HrPositionRoleServiceInter hrPositionRoleServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private HrJobSeriesDao hrJobSeriesDao;
    @Autowired
    private HrJobLevelDao hrJobLevelDao;
    @Autowired
    private HrDutyDao hrDutyDao;
    @Autowired
    private HrEmpLifecycleDao hrEmpLifecycleDao;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    @Transactional
    @Override
    public HrEmpPosition assign(EmpAssignDto dto) {
        HrPosition position = checkPosition(dto.getPositionid());
        //超编软门控：未二次确认直接拒绝，已确认须带原因并随备注留痕（编制未维护不限制）
        guardHeadcount(position, dto, false);
        checkUser(dto.getUserkey());
        // 最新生命周期为离职/退休则拒绝（否则形成"有岗位+账号停用+状态离职"矛盾数据；返聘未开放）
        assertNotDeparted(dto.getUserkey());
        // 规则 1：已有有效主岗必须走调岗
        if (getCurrentMain(dto.getUserkey()) != null) {
            throw new RuntimeException(I18n.msg("员工已有有效主岗位，请使用调岗:?", dto.getUserkey()));
        }
        // 规则 4：时段不与历史记录重叠
        validateOverlap(dto.getUserkey(), null, dto.getStartdate(), "NONE");
        HrEmpPosition entity = insertEmpPosition(dto.getUserkey(), position, dto.getStartdate(), "NONE",
                dto.getChangetype(), "1", dto.getNote());
        afterAssign(dto.getUserkey(), position, dto.getStartdate(), dto.getManagerkey());
        return entity;
    }

    @Transactional
    @Override
    public HrEmpPosition transfer(EmpAssignDto dto) {
        HrPosition position = checkPosition(dto.getPositionid());
        checkUser(dto.getUserkey());
        // 离职/退休人员不能调岗（返聘未开放）
        assertNotDeparted(dto.getUserkey());
        HrEmpPosition old = getCurrentMain(dto.getUserkey());
        FarmExceptionUtils.throwNullEx(old, I18n.msg("员工当前无有效主岗位，请使用定岗:?", dto.getUserkey()));
        //超编软门控（同岗调岗不改变在岗人数，跳过）
        guardHeadcount(position, dto, old.getPositionid().equals(position.getId()));
        // 规则 4：禁止倒签（新生效日早于旧生效日=改写历史，绝无灵活空间）
        int cmp = dto.getStartdate().compareTo(old.getStartdate());
        if (cmp < 0) {
            throw new RuntimeException(I18n.msg("新生效日不能早于原任职生效日:?", old.getStartdate()));
        }
        if (cmp == 0) {
            // 同日调岗=当天定错的即时修正（纠错语义）：旧记录作废（STATE='0'）而非填结束日
            // ——若照旧填 ENDDATE=前一天会产生"结束日<开始日"的负寿命记录
            old.setState("0");
            old.setNote(appendNote(old.getNote(), "同日调岗作废"));
            FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
            hrEmpPositionDao.update(old);
        } else {
            // 规则 3/4：旧记录只填 ENDDATE（新生效日前一天，LocalDate 计算），不改业务字段
            old.setEnddate(HrDates.dayBefore(dto.getStartdate()));
            FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
            hrEmpPositionDao.update(old);
        }
        validateOverlap(dto.getUserkey(), old.getId(), dto.getStartdate(), "NONE");
        HrEmpPosition entity = insertEmpPosition(dto.getUserkey(), position, dto.getStartdate(), "NONE",
                dto.getChangetype(), "1", dto.getNote());
        afterAssign(dto.getUserkey(), position, dto.getStartdate(), dto.getManagerkey());
        // 自动线指向本人的员工（含下级机构经父级推导来的跨机构线）逐一重推导；
        // 同机构调岗推导结果不变（空操作）
        hrEmpManagerServiceImpl.rederiveLinesPointingTo(dto.getUserkey(), dto.getStartdate());
        // 规则 13：调离原机构（可能是负责人离开），原机构自动线级联重推导
        if (!old.getOrgid().equals(position.getOrgid())) {
            hrEmpManagerServiceImpl.rederiveAutoLines(old.getOrgid(), dto.getStartdate());
        }
        // v0.18.0 USER.TRANSFER 平台事件：流程 HR_TRANSFER 与手工调岗共用此发射点（近期动态/通知规则消费）；
        // 参数类型与 EventDefinitionRegistry 规格同版钉死；事务内 emit=afterCommit 派发，回滚不发
        HrPosition oldPosition = hrPositionDao.findById(old.getPositionid());
        LocalUser transferUser = localUserServiceImpl.getLocalUserByLoginName(dto.getUserkey());
        String empName = transferUser == null ? dto.getUserkey() : transferUser.getName();
        //同日调岗=纠错语义（旧记录作废、该岗位从未有效任职），描述加标记防动态读者误认"曾任职原岗位"
        String sameDayMark = cmp == 0 ? "（同日纠错）" : "";
        Farm2Events.builder(F2EObjectT.USER, dto.getUserkey(), F2EActionT.TRANSFER)
                .content(I18n.msg("?：? → ?（生效?）", empName,
                                oldPosition == null ? "-" : oldPosition.getName(),
                                position.getName(), dto.getStartdate())
                        + sameDayMark
                        + (StringUtils.isBlank(dto.getNote()) ? "" : "：" + dto.getNote()))
                .text("emp_name", empName)
                .text("from_position", oldPosition == null ? "-" : oldPosition.getName())
                .text("to_position", position.getName())
                .date("start_date", dto.getStartdate() + "000000")
                .emit();
        return entity;
    }

    @Transactional
    @Override
    public void endEmpPosition(EmpEndDto dto) {
        HrEmpPosition target = getEmpPositionById(dto.getId());
        FarmExceptionUtils.throwNullEx(target, I18n.msg("任职记录不存在:?", dto.getId()));
        if (!HrDates.isNone(target.getEnddate())) {
            throw new RuntimeException(I18n.msg("该任职记录已结束，不能重复结束:?", dto.getId()));
        }
        if (!"1".equals(target.getState())) {
            throw new RuntimeException(I18n.msg("该任职记录非有效状态，不能结束:?", dto.getId()));
        }
        // 规则 4：结束日不能早于生效日
        if (dto.getEnddate().compareTo(target.getStartdate()) < 0) {
            throw new RuntimeException(I18n.msg("结束日不能早于生效日:?", target.getStartdate()));
        }
        // 规则 6：离职=填 ENDDATE（NOTE 注明），不插新行
        target.setEnddate(dto.getEnddate());
        target.setNote(appendNote(target.getNote(), dto.getNote()));
        FarmDbFields.initUpdateBean(target, FarmUserContextLoader.getCurrentUser());
        hrEmpPositionDao.update(target);
        // 规则 6：同事务结束该员工有效汇报关系
        hrEmpManagerServiceImpl.endCurrentManager(target.getUserkey(), dto.getEnddate(), dto.getNote());
        // 规则 13：任职结束（可能是负责人离开），该机构自动线于结束日次日起级联重推导
        hrEmpManagerServiceImpl.rederiveAutoLines(target.getOrgid(), HrDates.dayAfter(dto.getEnddate()));
        // 跨机构（下级机构经父级推导）指向本人的自动线也一并重推导，避免悬空
        hrEmpManagerServiceImpl.rederiveLinesPointingTo(target.getUserkey(), HrDates.dayAfter(dto.getEnddate()));
    }

    @Transactional
    @Override
    public HrEmpPosition correct(EmpCorrectDto dto) {
        HrEmpPosition old = getEmpPositionById(dto.getId());
        FarmExceptionUtils.throwNullEx(old, I18n.msg("任职记录不存在:?", dto.getId()));
        // 仅有效（STATE=1）记录可纠错；作废/删除态拒绝（防止已删除记录借纠错复活）
        if (!"1".equals(old.getState())) {
            throw new RuntimeException(I18n.msg("仅有效记录可以纠错，该记录状态为?，请重新查询:?", old.getState(), dto.getId()));
        }
        HrPosition position = checkPosition(dto.getPositionid());
        if (!HrDates.isNone(dto.getEnddate()) && dto.getEnddate().compareTo(dto.getStartdate()) < 0) {
            throw new RuntimeException(I18n.msg("结束日不能早于生效日:?", dto.getStartdate()));
        }
        // 规则 4：新记录时段不与其他有效记录重叠（排除被纠错记录自身）
        validateOverlap(old.getUserkey(), old.getId(), dto.getStartdate(), dto.getEnddate());
        // 规则 1：重开记录若是在职主岗，不能有其他有效主岗
        if ("1".equals(old.getIsmain()) && HrDates.isNone(dto.getEnddate())) {
            HrEmpPosition current = getCurrentMain(old.getUserkey());
            if (current != null && !current.getId().equals(old.getId())) {
                throw new RuntimeException(I18n.msg("员工已存在其他有效主岗位:?", old.getUserkey()));
            }
        }
        // 规则 5：作废旧记录（STATE='0'，备注说明）
        old.setState("0");
        old.setNote(appendNote(old.getNote(), "作废：" + StringUtils.defaultString(dto.getNote())));
        FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
        hrEmpPositionDao.update(old);
        // 规则 5：重开一条正确记录（NOTE 注明"纠错自 {原记录ID}"）
        HrEmpPosition entity = insertEmpPosition(old.getUserkey(), position, dto.getStartdate(), dto.getEnddate(),
                dto.getChangetype(), old.getIsmain(),
                "纠错自 " + old.getId() + (StringUtils.isNotBlank(dto.getNote()) ? "：" + dto.getNote() : ""));
        // 规则 12：纠错重开也补齐默认角色（幂等差量）
        fillDefaultRoles(entity.getUserkey(), position.getId());
        return entity;
    }

    /** 定岗/调岗共有收尾：规则 8 汇报关系默认推导 + 规则 12 默认角色差量补齐 + 规则 13 机构自动线级联重推导 */
    private void afterAssign(String userkey, HrPosition position, String startdate, String managerkey) {
        hrEmpManagerServiceImpl.ensureDefaultManager(userkey, position.getOrgid(), startdate, managerkey);
        fillDefaultRoles(userkey, position.getId());
        // 规则 13：该机构任职变动（新人到任可能是负责人），自动推导的汇报关系跟随调整
        hrEmpManagerServiceImpl.rederiveAutoLines(position.getOrgid(), startdate);
        // 账号 ORGID 同步为岗位机构（跨机构调岗后账号所属机构跟随；无变化跳过）
        localUserServiceImpl.editLocalUserOrgid(userkey, position.getOrgid(), FarmUserContextLoader.getCurrentUser());
    }

    /** 规则 12：岗位默认角色差量补齐到 farm2_auth_userrole（已存在跳过，只增不收） */
    private void fillDefaultRoles(String userkey, String positionId) {
        List<HrPositionRole> mappings = hrPositionRoleServiceImpl.getByPosition(positionId);
        if (mappings.isEmpty()) {
            return;
        }
        List<String> existingRoleIds = roleServiceImpl.getUserRoleIds(userkey);
        for (HrPositionRole mapping : mappings) {
            if (existingRoleIds.contains(mapping.getRoleid())) {
                continue;
            }
            UserRole userRole = new UserRole();
            userRole.setUserkey(userkey);
            userRole.setRoleid(mapping.getRoleid());
            userRoleServiceImpl.insertUserRoleEntity(userRole);
        }
    }

    /** 插入任职记录（规则 7：ORGID 强制=岗位机构；规则 1：在职主岗唯一性兜底校验） */
    private HrEmpPosition insertEmpPosition(String userkey, HrPosition position, String startdate, String enddate,
                                            String changetype, String ismain, String note) {
        if ("1".equals(ismain) && HrDates.isNone(enddate)) {
            HrEmpPosition current = getCurrentMain(userkey);
            if (current != null) {
                throw new RuntimeException(I18n.msg("员工已有有效主岗位，违反单一主岗位约束:?", userkey));
            }
        }
        HrEmpPosition entity = new HrEmpPosition();
        entity.setUserkey(userkey);
        entity.setPositionid(position.getId());
        entity.setOrgid(position.getOrgid());
        entity.setIsmain(ismain);
        entity.setStartdate(startdate);
        entity.setEnddate(HrDates.isNone(enddate) ? "NONE" : enddate);
        entity.setChangetype(changetype);
        entity.setBillid("NONE");
        entity.setNote(note);
        entity.setState("1");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpPositionDao.insert(entity);
        return entity;
    }

    /** 规则 4：同一 USERKEY 的 STATE='1' 记录时间段不重叠（允许空档） */
    private void validateOverlap(String userkey, String excludeId, String startdate, String enddate) {
        List<HrEmpPosition> records = hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        //setPageSizeAll：离职只填 ENDDATE 不改 STATE，历史任职段会累积，多次调岗后可能 >10
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpPosition.class);
        String newEnd = HrDates.endOrMax(enddate);
        for (HrEmpPosition record : records) {
            if (record.getId().equals(excludeId)) {
                continue;
            }
            String recordEnd = HrDates.endOrMax(record.getEnddate());
            boolean overlap = !(newEnd.compareTo(record.getStartdate()) < 0
                    || startdate.compareTo(recordEnd) > 0);
            if (overlap) {
                throw new RuntimeException(I18n.msg("任职时间段与历史记录重叠:?", record.getStartdate() + "~" + record.getEnddate()));
            }
        }
    }

    private HrPosition checkPosition(String positionId) {
        HrPosition position = hrPositionDao.findById(positionId);
        FarmExceptionUtils.throwNullEx(position, I18n.msg("岗位不存在:?", positionId));
        if (!"1".equals(position.getState())) {
            throw new RuntimeException(I18n.msg("岗位已停用或删除，不能任职:?", position.getName()));
        }
        // 岗位所属机构也必须有效（跨机构调入停用机构的场景），与入职口径一致
        LocalOrg org = localOrgServiceImpl.getLocalOrgById(position.getOrgid());
        if (org == null || !"1".equals(org.getState())) {
            throw new RuntimeException(I18n.msg("岗位所属组织机构不存在或已停用，不能任职:?", position.getOrgid()));
        }
        return position;
    }

    /**
     * 校验员工最新生命周期不是离职/退休（定岗/调岗护栏）。
     * 取全部有效事件按 事件次序→日期 比较出最新
     */
    private void assertNotDeparted(String userkey) {
        List<HrEmpLifecycle> events = hrEmpLifecycleDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        //必须 setPageSizeAll：默认分页仅 10 条，多事件累积时"最新事件"可能落在截断页外
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpLifecycle.class);
        HrEmpLifecycle latest = null;
        for (HrEmpLifecycle event : events) {
            if (latest == null || compareLifecycle(event, latest) > 0) {
                latest = event;
            }
        }
        if (latest != null && ("3".equals(latest.getEvent()) || "4".equals(latest.getEvent()))) {
            throw new RuntimeException(I18n.msg("员工已办理离职/退休，不能定岗或调岗（返聘功能暂未开放）:?", userkey));
        }
    }

    /** 生命周期进展比较：先比事件次序（入职<转正<离职/退休），再比日期，最后比事件码 */
    private int compareLifecycle(HrEmpLifecycle a, HrEmpLifecycle b) {
        int cmp = Integer.compare(lifecycleOrder(a.getEvent()), lifecycleOrder(b.getEvent()));
        if (cmp != 0) {
            return cmp;
        }
        cmp = a.getEventdate().compareTo(b.getEventdate());
        if (cmp != 0) {
            return cmp;
        }
        return a.getEvent().compareTo(b.getEvent());
    }

    /** 事件次序：离职/退休同属第 3 级 */
    private int lifecycleOrder(String event) {
        return "3".equals(event) || "4".equals(event) ? 3 : Integer.parseInt(event);
    }

    private void checkUser(String userkey) {
        FarmExceptionUtils.throwNullEx(localUserServiceImpl.getLocalUserByLoginName(userkey),
                I18n.msg("员工不存在:?", userkey));
    }

    private String appendNote(String oldNote, String append) {
        String result;
        if (StringUtils.isBlank(append)) {
            result = oldNote;
        } else {
            result = StringUtils.isBlank(oldNote) ? append : oldNote + "；" + append;
        }
        // 落库前截断到列宽 512（两段备注拼接可能超长，strict 模式会报错）
        return result != null && result.length() > 512 ? result.substring(0, 512) : result;
    }

    @Override
    public HrEmpPosition getCurrentMain(String userkey) {
        List<HrEmpPosition> list = hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("ISMAIN", "1", "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false))
                .getData(HrEmpPosition.class);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 批量在任任职装配：入参键全量垫底（无任职者保留空列表，不丢键），
     * Dao 行按 USERKEY 分组；LinkedHashMap 保入参顺序，结果可预期。
     */
    @Override
    public Map<String, List<HrEmpPosition>> findCurrentPostsByUserKeys(java.util.Collection<String> userKeys) {
        Map<String, List<HrEmpPosition>> grouped = new java.util.LinkedHashMap<>();
        if (userKeys == null || userKeys.isEmpty()) {
            return grouped;
        }
        for (String key : userKeys) {
            if (key != null && !key.isBlank()) {
                grouped.putIfAbsent(key, new ArrayList<>());
            }
        }
        if (grouped.isEmpty()) {
            return grouped;
        }
        for (HrEmpPosition post : hrEmpPositionDao.findCurrentPostsByUserKeys(grouped.keySet())) {
            grouped.computeIfAbsent(post.getUserkey(), k -> new ArrayList<>()).add(post);
        }
        return grouped;
    }

    @Override
    public List<HrEmpPosition> getCurrentByPosition(String positionId) {
        return hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("POSITIONID", positionId, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false))
                .getData(HrEmpPosition.class);
    }

    @Override
    public int getCurrentEmpNum(String positionId) {
        return hrEmpPositionDao.countData(DataQuery.getInstance()
                .addRule(new DBRule("POSITIONID", positionId, "="))
                .addRule(new DBRule("STATE", "1", "="))
                .addRule(new DBRule("ENDDATE", "NONE", "=")));
    }

    @Override
    public Map<String, Object> checkHeadcount(String positionId) {
        HrPosition position = checkPosition(positionId);
        Integer headcount = position.getHeadcount();
        int currentNum = getCurrentEmpNum(positionId);
        boolean overStaff = headcount != null && headcount > 0 && currentNum >= headcount;
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("positionid", positionId);
        result.put("positionName", position.getName());
        result.put("headcount", headcount);
        result.put("currentNum", currentNum);
        result.put("overStaff", overStaff);
        return result;
    }

    /**
     * 超编软门控：在岗数已达编制即超编，不硬拦（兼容新老经理交接期一岗两人），
     * 但要求前端二次确认并填写原因，原因随任职备注留痕；未确认直接拒绝（后端双保险，防绕过页面）。
     * headcount 为空/≤0=未维护编制，不限制。同岗调岗（员工本就在目标岗）不改变在岗人数，跳过。
     */
    private void guardHeadcount(HrPosition position, EmpAssignDto dto, boolean samePosition) {
        Integer headcount = position.getHeadcount();
        if (samePosition || headcount == null || headcount <= 0) {
            return;
        }
        int currentNum = getCurrentEmpNum(position.getId());
        if (currentNum < headcount) {
            return;
        }
        if (!"1".equals(dto.getHeadcountConfirmed())) {
            throw new RuntimeException(I18n.msg(
                    "岗位[?]编制?人、当前在岗?人，继续办理将超编，请确认并填写超编原因",
                    position.getName(), headcount, currentNum));
        }
        if (StringUtils.isBlank(dto.getHeadcountReason())) {
            throw new RuntimeException(I18n.msg("超编任职必须填写超编原因:?", position.getName()));
        }
        dto.setNote(appendNote(dto.getNote(),
                "【超编任职】编制" + headcount + "人/在岗" + currentNum + "人：" + dto.getHeadcountReason()));
    }

    @Override
    public List<Map<String, Object>> getCurrentMainsInfo(List<String> userkeys) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (userkeys == null || userkeys.isEmpty()) {
            return rows;
        }
        Set<String> keySet = new HashSet<>(userkeys);
        //当前主岗总量小，一次取出后在内存按目标员工过滤（避免 in 规则拼装）
        //必须 setPageSizeAll：默认分页仅 10 条，主岗记录超 10 条时会漏取
        List<HrEmpPosition> mains = hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("ISMAIN", "1", "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpPosition.class);
        for (HrEmpPosition main : mains) {
            if (!keySet.contains(main.getUserkey())) {
                continue;
            }
            Map<String, Object> row = new HashMap<>();
            row.put("USERKEY", main.getUserkey());
            row.put("POSITIONID", main.getPositionid());
            HrPosition position = hrPositionDao.findById(main.getPositionid());
            row.put("POSITIONNAME", position == null ? "无" : position.getName());
            row.put("SERIESNAME", position == null ? "" : seriesName(position.getSeriesid()));
            row.put("LEVELNAME", position == null ? "" : levelName(position.getLevelid()));
            row.put("DUTYNAME", position == null ? "" : dutyName(position.getDutyid()));
            rows.add(row);
        }
        return rows;
    }

    /** 维度名称解析（NONE/找不到返回空串） */
    private String seriesName(String id) {
        if (id == null || "NONE".equals(id)) {
            return "";
        }
        HrJobSeries entity = hrJobSeriesDao.findById(id);
        return entity == null ? "" : entity.getName();
    }

    private String levelName(String id) {
        if (id == null || "NONE".equals(id)) {
            return "";
        }
        HrJobLevel entity = hrJobLevelDao.findById(id);
        return entity == null ? "" : entity.getName();
    }

    private String dutyName(String id) {
        if (id == null || "NONE".equals(id)) {
            return "";
        }
        HrDuty entity = hrDutyDao.findById(id);
        return entity == null ? "" : entity.getName();
    }

    @Transactional
    @Override
    public void delEmpPosition(String id) {
        HrEmpPosition entity = getEmpPositionById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("任职记录不存在:?", id));
        // 护栏：当前有效任职禁止直接删除（删了员工成无岗状态且无留痕），应先结束任职
        if ("1".equals(entity.getState()) && "NONE".equals(entity.getEnddate())) {
            throw new RuntimeException(I18n.msg("当前有效任职禁止删除，请先结束任职:?", id));
        }
        entity.setState("9");
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpPositionDao.update(entity);
    }

    @Transactional
    @Override
    public void purgeAllByUserkey(String userkey) {
        hrEmpPositionDao.deleteAllByUserkey(userkey);
    }

    @Override
    public HrEmpPosition getEmpPositionById(String id) {
        return hrEmpPositionDao.findById(id);
    }

    @Override
    public DataResult searchEmpPosition(DataQuery query) {
        return hrEmpPositionDao.queryData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrEmpPositionDao.countData(query);
    }

    @Override
    public int countTransferUsers(String from, String to) {
        return hrEmpPositionDao.countTransferUsersInRange(from, to);
    }

    @Override
    public List<org.farm2.hr.dto.HrSeriesStructureItemDto> listSeriesStructure() {
        List<org.farm2.hr.dto.HrSeriesStructureItemDto> items = new ArrayList<>();
        for (Map<String, Object> row : hrEmpPositionDao.countCurrentMainsGroupBySeries()) {
            items.add(new org.farm2.hr.dto.HrSeriesStructureItemDto(
                    String.valueOf(row.get("SERIESID")),
                    String.valueOf(row.get("SERIESNAME")),
                    ((Number) row.get("CNT")).intValue()));
        }
        return items;
    }
}
