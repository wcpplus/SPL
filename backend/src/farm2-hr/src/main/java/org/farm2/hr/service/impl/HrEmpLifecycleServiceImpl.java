package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.dto.EmpEndDto;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.dto.LifecycleCorrectDto;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工生命周期（手工 UI 与未来工作流共用入口：所有写操作一个事务一次提交；
 * 任职/汇报动作委派 HrEmpPosition 服务，账号启停委派 LocalUser 服务）
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrEmpLifecycleServiceImpl implements HrEmpLifecycleServiceInter {

    @Autowired
    private HrEmpLifecycleDao hrEmpLifecycleDao;
    @Autowired
    private HrEmpPositionServiceInter hrEmpPositionServiceImpl;
    @Autowired
    private HrEmpManagerServiceInter hrEmpManagerServiceImpl;
    @Autowired
    private HrPositionServiceInter hrPositionServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    @Transactional
    @Override
    public HrEmpLifecycle onboard(LifecycleOnboardDto dto) {
        LocalUser user = checkUser(dto.getUserkey());
        // 已删除账号不能入职（fail-fast，避免写完台账/定岗后最后一步才失败）
        if ("9".equals(user.getState())) {
            throw new RuntimeException(I18n.msg("已删除用户不能办理入职:?", dto.getUserkey()));
        }
        // 组织机构必填：校验机构存在且有效
        LocalOrg org = localOrgServiceImpl.getLocalOrgById(dto.getOrgid());
        FarmExceptionUtils.throwNullEx(org, I18n.msg("组织机构不存在:?", dto.getOrgid()));
        if (!"1".equals(org.getState())) {
            throw new RuntimeException(I18n.msg("组织机构已停用，不能入职:?", org.getName()));
        }
        List<HrEmpLifecycle> events = getActiveEvents(dto.getUserkey());
        // 返聘（离职后再次入职）一期不做
        if (!events.isEmpty()) {
            throw new RuntimeException(I18n.msg("员工已有生命周期记录，不能重复入职（返聘功能暂未开放）:?", dto.getUserkey()));
        }
        // 岗位（可选）必须属于所选机构——规则 7：任职机构强制=岗位机构
        boolean skipAssign = false;
        if (StringUtils.isNotBlank(dto.getPositionid())) {
            HrPosition position = hrPositionServiceImpl.getPositionById(dto.getPositionid());
            FarmExceptionUtils.throwNullEx(position, I18n.msg("岗位不存在:?", dto.getPositionid()));
            if (!position.getOrgid().equals(dto.getOrgid())) {
                throw new RuntimeException(I18n.msg("岗位不属于所选组织机构:?", position.getName()));
            }
            // 补办入职场景（页面定岗产生的"正式推定"员工，无事件有主岗）：
            // 所选岗位=现任主岗 → 只补入职事件，跳过定岗（岗位无变化）；
            // 所选岗位≠现任主岗 → 引导两步走（补入职不选岗 → 再调岗），不在这里隐式换岗
            HrEmpPosition currentMain = hrEmpPositionServiceImpl.getCurrentMain(dto.getUserkey());
            if (currentMain != null) {
                if (currentMain.getPositionid().equals(dto.getPositionid())) {
                    skipAssign = true;
                } else {
                    HrPosition currentPos = hrPositionServiceImpl.getPositionById(currentMain.getPositionid());
                    String currentName = currentPos == null ? currentMain.getPositionid() : currentPos.getName();
                    throw new RuntimeException(I18n.msg(
                            "员工已有主岗位?，补办入职请不要选择岗位；如需换岗，请先补入职（不选岗位）再办理调岗:?",
                            currentName, dto.getUserkey()));
                }
            }
        }
        HrEmpLifecycle entity = insertEvent(dto.getUserkey(), "1", dto.getEventdate(), "NONE", dto.getNote());
        if (StringUtils.isNotBlank(dto.getPositionid()) && !skipAssign) {
            EmpAssignDto assignDto = new EmpAssignDto();
            assignDto.setUserkey(dto.getUserkey());
            assignDto.setPositionid(dto.getPositionid());
            assignDto.setStartdate(dto.getEventdate());
            assignDto.setChangetype(StringUtils.defaultIfBlank(dto.getChangetype(), "1"));
            assignDto.setNote(dto.getNote());
            //入职经流程/审批办理，视同超编二次确认；原因随任职备注留痕（软门控不阻断入职）
            assignDto.setHeadcountConfirmed("1");
            assignDto.setHeadcountReason("入职办理自动确认（流程/人工审批）");
            hrEmpPositionServiceImpl.assign(assignDto);
        }
        // 账号曾被停用（如历史导入停用）则随入职恢复；已是启用状态跳过
        if (!"1".equals(user.getState())) {
            localUserServiceImpl.enableLocalUser(dto.getUserkey(), FarmUserContextLoader.getCurrentUser());
        }
        // 账号 ORGID 同步为入职机构（选了岗位时 assign 收尾已同步，此处无变化跳过）
        localUserServiceImpl.editLocalUserOrgid(dto.getUserkey(), dto.getOrgid(), FarmUserContextLoader.getCurrentUser());
        Farm2Events.builder(F2EObjectT.USER, dto.getUserkey(), F2EActionT.ONBOARD)
                .content(user.getName()).emit();
        return entity;
    }

    @Override
    public HrEmpLifecycle findActiveEvent(String userkey, String event) {
        return findEvent(getActiveEvents(userkey), event);
    }

    @Override
    public String getTenureText(String userkey) {
        HrEmpLifecycle onboard = null;
        HrEmpLifecycle departure = null;
        for (HrEmpLifecycle event : getActiveEvents(userkey)) {
            if ("1".equals(event.getEvent())
                    && (onboard == null || event.getEventdate().compareTo(onboard.getEventdate()) > 0)) {
                onboard = event;//最近一次入职（连续司龄口径）
            }
            if (("3".equals(event.getEvent()) || "4".equals(event.getEvent()))
                    && (departure == null || event.getEventdate().compareTo(departure.getEventdate()) > 0)) {
                departure = event;//最近一次离职/退休
            }
        }
        if (onboard == null) {
            return null;
        }
        //连续司龄：已离职/退休且晚于最近入职时，司龄停算在离职日（不再随今天虚增）
        String endYmd = departure != null && departure.getEventdate().compareTo(onboard.getEventdate()) >= 0
                ? departure.getEventdate()
                : FarmTimeTool.getTimeDate14().substring(0, 8);
        return HrDates.tenureText(onboard.getEventdate(), endYmd);
    }

    @Transactional
    @Override
    public HrEmpLifecycle regularize(LifecycleRegularizeDto dto) {
        LocalUser user = checkUser(dto.getUserkey());
        List<HrEmpLifecycle> events = getActiveEvents(dto.getUserkey());
        if (findEvent(events, "1") == null) {
            throw new RuntimeException(I18n.msg("员工尚未办理入职，不能转正:?", dto.getUserkey()));
        }
        if (findEvent(events, "2") != null) {
            throw new RuntimeException(I18n.msg("员工已办理过转正，不能重复转正:?", dto.getUserkey()));
        }
        if (findEvent(events, "3") != null || findEvent(events, "4") != null) {
            throw new RuntimeException(I18n.msg("员工已离职，不能转正:?", dto.getUserkey()));
        }
        HrEmpPosition currentMain = hrEmpPositionServiceImpl.getCurrentMain(dto.getUserkey());
        if (currentMain == null) {
            throw new RuntimeException(I18n.msg("员工当前无有效主岗位，请先定岗再转正:?", dto.getUserkey()));
        }
        HrEmpLifecycle onboardEvent = findEvent(events, "1");
        if (dto.getEventdate().compareTo(onboardEvent.getEventdate()) < 0) {
            throw new RuntimeException(I18n.msg("转正日期不能早于入职日期:?", onboardEvent.getEventdate()));
        }
        HrEmpLifecycle entity = insertEvent(dto.getUserkey(), "2", dto.getEventdate(), "NONE", dto.getNote());
        Farm2Events.builder(F2EObjectT.USER, dto.getUserkey(), F2EActionT.REGULARIZE)
                .content(user.getName()).emit();
        return entity;
    }

    @Transactional
    @Override
    public HrEmpLifecycle leave(LifecycleLeaveDto dto) {
        LocalUser user = checkUser(dto.getUserkey());
        if (!"3".equals(dto.getEvent()) && !"4".equals(dto.getEvent())) {
            throw new RuntimeException(I18n.msg("离职类型只能是 3离职 或 4退休:?", dto.getEvent()));
        }
        List<HrEmpLifecycle> events = getActiveEvents(dto.getUserkey());
        if (findEvent(events, "1") == null) {
            throw new RuntimeException(I18n.msg("员工尚未办理入职，不能办理离职:?", dto.getUserkey()));
        }
        if (findEvent(events, "3") != null || findEvent(events, "4") != null) {
            throw new RuntimeException(I18n.msg("员工已办理过离职，不能重复离职:?", dto.getUserkey()));
        }
        HrEmpPosition currentMain = hrEmpPositionServiceImpl.getCurrentMain(dto.getUserkey());
        if (currentMain != null) {
            // 有主岗：结束任职（其内部同时结束汇报关系、重推导自动线）
            EmpEndDto endDto = new EmpEndDto();
            endDto.setId(currentMain.getId());
            endDto.setEnddate(dto.getEventdate());
            endDto.setNote(dto.getNote());
            hrEmpPositionServiceImpl.endEmpPosition(endDto);
        }
        // 无主岗（无岗入职/已单独结束任职）也可离职：直接停用账号+写事件（离职是任意员工可达的终态）
        // 停用账号：离职后不可登录
        localUserServiceImpl.disableLocalUser(dto.getUserkey(), FarmUserContextLoader.getCurrentUser());
        HrEmpLifecycle entity = insertEvent(dto.getUserkey(), dto.getEvent(), dto.getEventdate(), "NONE", dto.getNote());
        Farm2Events.builder(F2EObjectT.USER, dto.getUserkey(),
                        "4".equals(dto.getEvent()) ? F2EActionT.RETIRE : F2EActionT.LEAVE)
                .content(user.getName()).emit();
        return entity;
    }

    @Transactional
    @Override
    public HrEmpLifecycle correct(LifecycleCorrectDto dto) {
        HrEmpLifecycle old = hrEmpLifecycleDao.findById(dto.getId());
        FarmExceptionUtils.throwNullEx(old, I18n.msg("生命周期记录不存在:?", dto.getId()));
        // 仅有效（STATE=1）记录可纠错；作废/已删记录拒绝（防止已删记录借纠错复活）
        if (!"1".equals(old.getState())) {
            throw new RuntimeException(I18n.msg("仅有效记录可以纠错，该记录状态为?，请重新查询:?", old.getState(), dto.getId()));
        }
        if (!"1234".contains(dto.getEvent())) {
            throw new RuntimeException(I18n.msg("生命周期事件只能是 1入职 2转正 3离职 4退休:?", dto.getEvent()));
        }
        // 校验纠正后的事件在时间序列中的位置（排除被纠错记录自身）
        List<HrEmpLifecycle> siblings = getActiveEvents(old.getUserkey());
        siblings.removeIf(item -> item.getId().equals(old.getId()));
        for (HrEmpLifecycle sibling : siblings) {
            int orderDiff = Integer.compare(orderOf(sibling.getEvent()), orderOf(dto.getEvent()));
            if (orderDiff == 0) {
                throw new RuntimeException(I18n.msg("已存在同类生命周期事件:?", sibling.getEvent()));
            }
            if (orderDiff < 0 && sibling.getEventdate().compareTo(dto.getEventdate()) > 0) {
                throw new RuntimeException(I18n.msg("纠正日期不能早于前序事件日期:?", sibling.getEventdate()));
            }
            if (orderDiff > 0 && sibling.getEventdate().compareTo(dto.getEventdate()) < 0) {
                throw new RuntimeException(I18n.msg("纠正日期不能晚于后续事件日期:?", sibling.getEventdate()));
            }
        }
        // 纠错后活跃事件必须仍包含入职（否则该员工入职/转正/离职端点全部走不通）
        if (!"1".equals(dto.getEvent()) && findEvent(siblings, "1") == null) {
            throw new RuntimeException(I18n.msg("纠错后必须保留入职事件，不能把唯一的入职记录改为其他事件:?", old.getUserkey()));
        }
        // 作废旧记录
        old.setState("0");
        old.setNote(trimNote(appendNote(old.getNote(), "作废：" + StringUtils.defaultString(dto.getNote()))));
        FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
        hrEmpLifecycleDao.update(old);
        // 重开正确记录（保留原来源单据号，NOTE 注明纠错自原记录；不级联任职/汇报）
        HrEmpLifecycle entity = insertEvent(old.getUserkey(), dto.getEvent(), dto.getEventdate(), old.getBillid(),
                trimNote("纠错自 " + old.getId() + (StringUtils.isNotBlank(dto.getNote()) ? "：" + dto.getNote() : "")));
        return entity;
    }

    @Transactional
    @Override
    public void purge(String userkey) {
        LocalUser user = checkUser(userkey);
        // 三张 HR 台账物理删除 + 角色绑定删除（账号状态/所属机构不动）
        hrEmpLifecycleDao.deleteAllByUserkey(userkey);
        hrEmpPositionServiceImpl.purgeAllByUserkey(userkey);
        hrEmpManagerServiceImpl.purgeAllByUserkey(userkey);
        userRoleServiceImpl.deleteUserRolesByUserkey(userkey);
        // 跨机构重推导所有指向本人的自动线（下级机构经父级推导来的线也覆盖），避免悬空
        hrEmpManagerServiceImpl.rederiveLinesPointingTo(userkey,
                FarmTimeTool.getTimeDate14().substring(0, 8));
        // PURGE 审计留痕（事件日志不删，记录谁在何时清空了数据）
        Farm2Events.builder(F2EObjectT.USER, userkey, F2EActionT.PURGE)
                .content(user.getName()).emit();
    }

    @Transactional
    @Override
    public void delLifecycle(String id) {
        HrEmpLifecycle entity = hrEmpLifecycleDao.findById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("生命周期记录不存在:?", id));
        // 终态事件禁止逻辑删：离职/退休的副作用（账号停用、任职/汇报结束）无法随删除回滚，需改用纠错
        if ("3".equals(entity.getEvent()) || "4".equals(entity.getEvent())) {
            throw new RuntimeException(I18n.msg("离职/退休事件不能删除（账号停用等副作用无法回滚），请使用纠错修改:?", id));
        }
        // 护栏：后续还有生命周期记录时先删后续（倒序清理），避免序列断裂。
        // "后续"按进展判断：日期更晚，或同日事件次序更高（同日入职+转正互不锁死）
        for (HrEmpLifecycle sibling : getActiveEvents(entity.getUserkey())) {
            boolean later = sibling.getEventdate().compareTo(entity.getEventdate()) > 0
                    || (sibling.getEventdate().equals(entity.getEventdate())
                    && orderOf(sibling.getEvent()) > orderOf(entity.getEvent()));
            if (!sibling.getId().equals(id) && later) {
                throw new RuntimeException(I18n.msg("请先删除该员工后续的生命周期记录:?", sibling.getId()));
            }
        }
        entity.setState("9");
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpLifecycleDao.update(entity);
    }

    @Override
    public List<Map<String, Object>> getCurrentStates(List<String> userkeys) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (userkeys == null || userkeys.isEmpty()) {
            return rows;
        }
        Set<String> keySet = new HashSet<>(userkeys);
        // 生命周期事件总量小，一次取出后在内存按员工取最新事件（避免按人 N 次查询）
        //必须 setPageSizeAll：默认分页仅 10 条，事件超 10 条时离职等最新事件会漏取，状态误判
        List<HrEmpLifecycle> all = hrEmpLifecycleDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpLifecycle.class);
        Map<String, HrEmpLifecycle> latestMap = new HashMap<>();
        for (HrEmpLifecycle event : all) {
            if (!keySet.contains(event.getUserkey())) {
                continue;
            }
            HrEmpLifecycle current = latestMap.get(event.getUserkey());
            if (current == null || compareProgression(event, current) > 0) {
                latestMap.put(event.getUserkey(), event);
            }
        }
        for (Map.Entry<String, HrEmpLifecycle> entry : latestMap.entrySet()) {
            HrEmpLifecycle event = entry.getValue();
            Map<String, Object> row = new HashMap<>();
            row.put("USERKEY", entry.getKey());
            row.put("EVENT", event.getEvent());
            row.put("EVENTDATE", event.getEventdate());
            // 1入职→试用、2转正→正式、3离职、4退休
            row.put("STATUSCODE", "4".equals(event.getEvent()) ? "4" : event.getEvent());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public String getCurrentStatusCode(String userkey) {
        if (userkey == null || userkey.isBlank()) {
            return null;
        }
        //与批量 getCurrentStates 同口径：STATE=1 作废行已过滤，按进展程度（次序→日期→事件码）取最新
        List<HrEmpLifecycle> events = getActiveEvents(userkey);
        if (events.isEmpty()) {
            return null;
        }
        HrEmpLifecycle latest = events.get(0);
        for (HrEmpLifecycle event : events) {
            if (compareProgression(event, latest) > 0) {
                latest = event;
            }
        }
        // 1入职→试用、2转正→正式、3离职、4退休
        return "4".equals(latest.getEvent()) ? "4" : latest.getEvent();
    }

    @Override
    public HrEmpLifecycle getLifecycleById(String id) {
        return hrEmpLifecycleDao.findById(id);
    }

    @Override
    public DataResult searchLifecycle(DataQuery query) {
        return hrEmpLifecycleDao.queryData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrEmpLifecycleDao.countData(query);
    }

    @Override
    public HrLifeEventMonthCountDto countLifeEventsByRange(String from, String to) {
        HrLifeEventMonthCountDto dto = new HrLifeEventMonthCountDto();
        for (Map<String, Object> row : hrEmpLifecycleDao.countEventsByRange(from, to)) {
            String event = String.valueOf(row.get("EVENT"));
            int cnt = ((Number) row.get("CNT")).intValue();
            switch (event) {
                case "1" -> dto.setEntry(cnt);
                case "2" -> dto.setRegular(cnt);
                //离职(3)+退休(4) 合并为"离职"格
                case "3", "4" -> dto.setLeave(dto.getLeave() + cnt);
                default -> { }
            }
        }
        return dto;
    }

    @Override
    public List<HrLifeTrendPointDto> listMonthlyEntryLeaveTrend(String from, String to) {
        if (from == null || to == null || from.length() < 6 || to.length() < 6) {
            throw new RuntimeException(I18n.msg("趋势区间参数非法（需 yyyyMMdd）:?~?", from, to));
        }
        java.time.format.DateTimeFormatter ymFmt = java.time.format.DateTimeFormatter.ofPattern("yyyyMM");
        java.time.YearMonth cursor = java.time.YearMonth.parse(from.substring(0, 6), ymFmt);
        java.time.YearMonth end = java.time.YearMonth.parse(to.substring(0, 6), ymFmt);
        if (end.isBefore(cursor)) {
            throw new RuntimeException(I18n.msg("趋势区间起止颠倒:?~?", from, to));
        }
        //SQL 只返回有事件的月份，入表后逐月补 0
        Map<String, int[]> raw = new HashMap<>();
        for (Map<String, Object> row : hrEmpLifecycleDao.monthlyEntryLeave(from, to)) {
            raw.put(String.valueOf(row.get("MON")), new int[]{
                    ((Number) row.get("ENTRY_CNT")).intValue(),
                    ((Number) row.get("LEAVE_CNT")).intValue()});
        }
        List<HrLifeTrendPointDto> points = new ArrayList<>();
        for (java.time.YearMonth m = cursor; !m.isAfter(end); m = m.plusMonths(1)) {
            String key = m.format(ymFmt);
            int[] v = raw.get(key);
            points.add(new HrLifeTrendPointDto(key,
                    v == null ? 0 : v[0], v == null ? 0 : v[1]));
        }
        return points;
    }

    @Override
    public Set<String> findActiveUserKeysByEventRange(String from, String to,
                                                      Collection<String> events) {
        return hrEmpLifecycleDao.findActiveUserKeysByEventRange(from, to, events);
    }

    //----------------私有辅助----------------

    /** STATE='1' 的生命周期事件，按事件日期先后排列 */
    private List<HrEmpLifecycle> getActiveEvents(String userkey) {
        List<HrEmpLifecycle> list = hrEmpLifecycleDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        //必须 setPageSizeAll：默认分页仅 10 条，纠错/返聘累积超 10 条有效事件时会漏取
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpLifecycle.class);
        list.sort(Comparator.comparing(HrEmpLifecycle::getEventdate));
        return list;
    }

    private HrEmpLifecycle findEvent(List<HrEmpLifecycle> events, String eventCode) {
        for (HrEmpLifecycle event : events) {
            if (event.getEvent().equals(eventCode)) {
                return event;
            }
        }
        return null;
    }

    /** 事件在生命周期中的先后次序：入职1 < 转正2 < 离职/退休3 */
    private int orderOf(String event) {
        return "3".equals(event) || "4".equals(event) ? 3 : Integer.parseInt(event);
    }

    /** 比较两个事件的进展程度（先比次序，再比日期，最后比事件码） */
    private int compareProgression(HrEmpLifecycle a, HrEmpLifecycle b) {
        int cmp = Integer.compare(orderOf(a.getEvent()), orderOf(b.getEvent()));
        if (cmp != 0) {
            return cmp;
        }
        cmp = a.getEventdate().compareTo(b.getEventdate());
        if (cmp != 0) {
            return cmp;
        }
        return a.getEvent().compareTo(b.getEvent());
    }

    private HrEmpLifecycle insertEvent(String userkey, String event, String eventdate, String billid, String note) {
        HrEmpLifecycle entity = new HrEmpLifecycle();
        entity.setUserkey(userkey);
        entity.setEvent(event);
        entity.setEventdate(eventdate);
        entity.setBillid(StringUtils.defaultIfBlank(billid, "NONE"));
        entity.setNote(StringUtils.defaultString(note));
        entity.setState("1");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpLifecycleDao.insert(entity);
        return entity;
    }

    private LocalUser checkUser(String userkey) {
        LocalUser user = localUserServiceImpl.getLocalUserByLoginName(userkey);
        FarmExceptionUtils.throwNullEx(user, I18n.msg("员工不存在:?", userkey));
        return user;
    }

    private String appendNote(String oldNote, String append) {
        if (StringUtils.isBlank(append)) {
            return oldNote;
        }
        return StringUtils.isBlank(oldNote) ? append : oldNote + "；" + append;
    }

    /** 备注截断到列宽 512（纠错拼接可能超长，MySQL strict 模式下会报错） */
    private String trimNote(String note) {
        return note != null && note.length() > 512 ? note.substring(0, 512) : note;
    }
}
