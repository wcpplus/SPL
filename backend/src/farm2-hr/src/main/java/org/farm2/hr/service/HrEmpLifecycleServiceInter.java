package org.farm2.hr.service;

import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.dto.LifecycleCorrectDto;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 员工生命周期（手工办理与未来工作流共用的编排层：
 * 任职/汇报变动复用 HrEmpPosition/HrEmpManager 服务，账号启停复用 LocalUser 服务）
 *
 * @author farm2-hr
 */
public interface HrEmpLifecycleServiceInter {

    /** 入职：写入职事件，可选同事务定岗，停用账号恢复启用 */
    HrEmpLifecycle onboard(LifecycleOnboardDto dto);

    /** 转正：写转正事件（需有有效主岗且未转过正） */
    HrEmpLifecycle regularize(LifecycleRegularizeDto dto);

    /**
     * 查员工指定类型的有效事件（工作流动作重入判断用）：event 1入职/2转正/3离职/4退休；
     * 无该事件返回 null。
     */
    HrEmpLifecycle findActiveEvent(String userkey, String event);

    /** 离职/退休：同事务结束任职+汇报关系、停用账号、写离职/退休事件 */
    HrEmpLifecycle leave(LifecycleLeaveDto dto);

    /**
     * 批量查询员工当前生命周期状态（列表"员工状态"列富化用）：
     * 返回行 USERKEY/EVENT/EVENTDATE/STATUSCODE；无生命周期记录的员工不出现。
     * STATUSCODE：1试用（已入职未转正）、2正式（已转正）、3离职、4退休
     */
    List<Map<String, Object>> getCurrentStates(List<String> userkeys);

    /**
     * 单用户当前生命周期状态码（工作流发起资格-任职状态维度用）：
     * 与 {@link #getCurrentStates(List)} 同口径取最新有效事件（只追加台账须先过滤作废行再比进展）；
     * 无任何有效生命周期事件返回 null，由调用方再按"当前主岗→正式推定/否则未入职"收口。
     *
     * @return 状态码 "1"~"4"；无事件返回 null
     */
    String getCurrentStatusCode(String userkey);

    /** 纠错：旧记录 STATE='0' 作废 + 重开一条正确记录（不级联任职/汇报） */
    HrEmpLifecycle correct(LifecycleCorrectDto dto);

    /**
     * 司龄文案（v0.18.0 门户头卡数据源）："x年x个月"简化显示，按最近一次有效入职算到今天
     * （连续司龄口径，返聘开放后离职再入职自然重算）；无有效入职事件返回 null（前端显"—"）。
     */
    String getTenureText(String userkey);

    /** 删除（逻辑删 STATE='9'；存在后续生命周期记录时拒删） */
    void delLifecycle(String id);

    /**
     * 清空用户全部 HR 业务数据（任职/汇报/生命周期台账物理删除 + 角色绑定删除）；
     * 账号状态与所属机构不动；同事务提交；PURGE 事件留痕
     */
    void purge(String userkey);

    HrEmpLifecycle getLifecycleById(String id);

    DataResult searchLifecycle(DataQuery query);

    int getNum(DataQuery query);

    /**
     * 区间内有效事件计数（HR 门户驾驶舱"本月人事变动"入职/转正/离职三格用）：
     * STATE='1' 有效事件、EVENTDATE 闭区间 [from, to]（yyyyMMdd）；
     * 预签未来日不提前计入（由调用方传 today 为右端）。
     */
    HrLifeEventMonthCountDto countLifeEventsByRange(String from, String to);

    /**
     * 区间覆盖的每个自然月逐点返回入职/离职计数（HR 门户近 6 月趋势折线用）：
     * from/to 各取前 6 位为起止月（含两端），无事件月份补 0，按时间升序；
     * 调用方通常传"5 个月前的月初 → 今天"得到 6 个点，末月为当月（与本月 KPI 同口径）。
     */
    List<HrLifeTrendPointDto> listMonthlyEntryLeaveTrend(String from, String to);

    /**
     * 区间内发生过指定有效事件的去重员工集合（门户"离职当月"节点、roster 本月预置用）：
     * STATE='1' 且 EVENTDATE 闭区间 [from,to]；事件集合为空返回空集。
     */
    java.util.Set<String> findActiveUserKeysByEventRange(String from, String to,
                                                         java.util.Collection<String> events);
}
