package org.farm2.openplatform.channel.dingtalk;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.openplatform.channel.TpChannel;
import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.openplatform.support.TpApiException;
import org.farm2.openplatform.support.TpConfig;
import org.farm2.openplatform.support.TpTimes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 钉钉渠道实现（官方开放接口 topapi）
 * <p>
 * <b>接口版本</b>：钉钉通讯录「部门管理 1.0 / 用户管理 1.0」旧版接口（{@code /topapi/department/listsub}、
 * {@code /topapi/user/list} 等）已被钉钉下线，调用返回 {@code errcode=22「不合法ApiName」}
 * （网关按路径反推 ApiName，服务端已无此注册项）。故机构与人员一律走 <b>2.0 版</b>
 * （{@code /topapi/v2/...}，HTTP Method 为 POST，参数走表单体）。
 * 考勤打卡详情接口不在 {@code /topapi/} 命名空间下，正确地址为 {@code /attendance/listRecord}（驼峰），
 * 写成 {@code /topapi/attendance/listrecord} 会反推出未注册的 ApiName 而同样返回 {@code errcode=22}。
 * <p>
 * 取数口径：
 * <ul>
 *     <li>机构：{@code POST /topapi/v2/department/listsub} 自根部门(dept_id=1) 递归取下一级部门
 *     （2.0 版无分页、一次返回全部同级）；根部门名取 {@code POST /topapi/v2/department/get}；</li>
 *     <li>人员：{@code POST /topapi/v2/user/list}。2.0 版<b>只返回本部门直属员工</b>且无 {@code fetch_child} 语义，
 *     故须先递归出全部部门再逐部门拉取；分页为游标式（{@code cursor} + {@code next_cursor}），按 userid 去重；</li>
 * 打卡：四接口编排（均按时间窗批量调用）：
 * <ol>
 *     <li>{@code POST /attendance/listRecord}：打卡流水（userIds ≤50 人/批，跨度 ≤7 天/段）；</li>
 *     <li>{@code GET /v1.0/workflow/processInstances}（新版 2.0）：按 procInstId 回填审批类型（请假/出差/加班）；</li>
 *     <li>{@code POST /topapi/attendance/getleavestatus}：按 (人,日) 回填请假状态码；</li>
 *     <li>{@code POST /topapi/attendance/schedule/listbyusers}：按 (人,日) 回填排班ID与当班起止时间。
 *     （{@code /topapi/attendance/listschedule} 是按「天」查全企业排班，必有 workDate 参数、
 *     且固定班制只能查未来 15 天，无法回溯历史窗口，不能用于本场景）</li>
 * </ol>
 * 审批/请假/排班信息只做"挂到流水上"，天级状态合并由调用方（farm2-hr）完成。
 * <p>
 * 打卡接口按精确时间点过滤（官方说明：传 10:00:00 则取不到员工 09:00 的打卡），
 * 时间参数必须为 {@code yyyy-MM-dd HH:mm:ss}，只传日期会返回 {@code errcode=41100「时间参数不合法」}；
 * 故直接以时间窗边界作为查询边界、按 ≤7 天分段（段间首尾相接不留空隙），取回后再按窗口时间戳本地二次校验。
 * <p>
 * <b>额度约束</b>：2.0 版人员拉取请求数与部门数成正比（逐部门调用），
 * 故打卡拉取复用带 TTL 的人员名单缓存，避免每小时把人员全量拉取量翻倍。
 *
 * @author farm2-openplatform
 */
@Component
public class DingtalkChannel implements TpChannel {

    private static final Logger log = LoggerFactory.getLogger(DingtalkChannel.class);

    /**
     * 钉钉根部门ID
     */
    private static final long ROOT_DEPT_ID = 1L;

    /**
     * 人员分页大小
     */
    private static final int USER_PAGE_SIZE = 100;

    /**
     * 打卡单次最多携带的用户数
     */
    private static final int CHECKIN_USER_BATCH = 50;

    /**
     * 单次打卡查询的时间跨度上限（天）
     */
    private static final int CHECKIN_MAX_SPAN_DAYS = 7;

    /**
     * 请假状态单次最多携带的用户数
     */
    private static final int LEAVE_USER_BATCH = 100;

    /**
     * 请假/排班分页大小
     */
    private static final int LEAVE_PAGE_SIZE = 20;

    /**
     * 排班查询单次跨度上限（天）
     */
    private static final int SCHEDULE_MAX_SPAN_DAYS = 7;

    /**
     * 排班查询单次最多携带的用户数（schedule/listbyusers 上限 50 人）
     */
    private static final int SCHEDULE_USER_BATCH = 50;

    /**
     * 钉钉新版（2.0）审批实例接口
     */
    private static final String PROC_INST_PATH = "/v1.0/workflow/processInstances";

    /**
     * 审批类型：请假
     */
    private static final String APPROVAL_LEAVE = "请假";
    /**
     * 审批类型：出差
     */
    private static final String APPROVAL_TRIP = "出差";
    /**
     * 审批类型：加班
     */
    private static final String APPROVAL_OVERTIME = "加班";

    /**
     * 钉钉时间参数格式（考勤接口要求精确到秒）
     */
    private static final DateTimeFormatter DINGTALK_DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private DingtalkApiClient apiClient;
    @Autowired
    private TpConfig tpConfig;

    /**
     * 人员名单缓存（userid → 人员），供打卡拉取复用，避免每次打卡拉取都逐部门重拉人员
     */
    private volatile Map<String, TpUser> userCache;

    /**
     * 人员名单缓存写入时间戳（毫秒）
     */
    private volatile long userCacheAt;

    @Override
    public TpSource source() {
        return TpSource.DINGTALK;
    }

    @Override
    public boolean enabled() {
        return tpConfig.isEnabled(TpSource.DINGTALK);
    }

    @Override
    public List<TpOrg> listOrgs() {
        return new ArrayList<>(collectAllOrgs().values());
    }

    /**
     * 拉取全量机构（含根部门）
     * <p>
     * 根部门（dept_id=1）必须补齐：listsub 只返回下一级部门，
     * 若缺根，全量比对时会把本地根机构误判为"远端已删"而误软删。
     *
     * @return 部门ID → 机构
     */
    private Map<String, TpOrg> collectAllOrgs() {
        Map<String, TpOrg> orgMap = new LinkedHashMap<>();
        TpOrg root = new TpOrg();
        root.setExId(String.valueOf(ROOT_DEPT_ID));
        root.setExParentId("0");
        root.setName(fetchRootDeptName());
        orgMap.put(root.getExId(), root);
        collectDepartments(ROOT_DEPT_ID, orgMap);
        return orgMap;
    }

    /**
     * 取根部门名称（department/get）
     * <p>
     * 钉钉侧明确业务错误（接口失效、权限不足等）必须上抛，不能静默降级为假部门名，
     * 否则同步会带着错误数据继续往下走；网络等瞬时故障才降级为固定名。
     *
     * @return 根部门名称
     */
    private String fetchRootDeptName() {
        try {
            Map<String, String> params = new HashMap<>();
            params.put("dept_id", String.valueOf(ROOT_DEPT_ID));
            params.put("language", "zh_CN");
            JSONObject response = apiClient.post("/topapi/v2/department/get", params);
            if (response != null) {
                JSONObject result = response.getJSONObject("result");
                if (result != null) {
                    String name = result.getString("name");
                    if (name != null && !name.isBlank()) {
                        return name;
                    }
                }
            }
        } catch (TpApiException e) {
            //钉钉侧明确错误（errcode=22 接口失效、88/60011 权限不足等）：必须暴露
            throw e;
        } catch (Exception e) {
            //网络等瞬时故障不阻断机构同步，降级为固定名
            log.warn("[开放平台] 钉钉根部门名称获取失败，降级为固定名: {}", e.getMessage());
        }
        return "钉钉根部门";
    }

    @Override
    public List<TpUser> listUsers() {
        //对外的人员全量同步始终取实时数据（落库语义要求最新快照）
        Map<String, TpUser> userMap = new LinkedHashMap<>();
        for (String deptId : collectAllOrgs().keySet()) {
            collectDeptUsers(deptId, userMap);
        }
        return new ArrayList<>(userMap.values());
    }

    /**
     * 取人员名单（优先命中缓存）
     * <p>
     * 仅供打卡拉取内部使用：2.0 版人员拉取请求数与部门数成正比，
     * 每小时打卡拉取都重拉一遍人员会迅速吃掉月度额度，故复用带 TTL 的缓存名单。
     *
     * @return 人员名单
     */
    private List<TpUser> listUsersCached() {
        long ttl = tpConfig.getDingtalkCacheTtlMs();
        Map<String, TpUser> cached = userCache;
        if (cached != null && System.currentTimeMillis() - userCacheAt < ttl) {
            return new ArrayList<>(cached.values());
        }
        Map<String, TpUser> userMap = new LinkedHashMap<>();
        for (TpUser user : listUsers()) {
            if (user.getExId() != null) {
                userMap.putIfAbsent(user.getExId(), user);
            }
        }
        userCache = userMap;
        userCacheAt = System.currentTimeMillis();
        return new ArrayList<>(userMap.values());
    }

    /**
     * 拉取某部门直属成员（游标分页）
     * <p>
     * 2.0 版 user/list 只返回本部门直属员工、不含子部门员工，故须逐部门调用后按 userid 去重。
     *
     * @param deptId  部门ID
     * @param userMap 成员收集器（按 userid 去重）
     */
    private void collectDeptUsers(String deptId, Map<String, TpUser> userMap) {
        long cursor = 0L;
        while (true) {
            Map<String, String> params = new HashMap<>();
            params.put("dept_id", deptId);
            params.put("cursor", String.valueOf(cursor));
            params.put("size", String.valueOf(USER_PAGE_SIZE));
            JSONObject response = apiClient.post("/topapi/v2/user/list", params);
            JSONObject result = response.getJSONObject("result");
            if (result == null) {
                return;
            }
            JSONArray list = result.getJSONArray("list");
            if (list != null) {
                for (int i = 0; i < list.size(); i++) {
                    TpUser user = toUser(list.getJSONObject(i));
                    if (user.getExId() != null) {
                        userMap.putIfAbsent(user.getExId(), user);
                    }
                }
            }
            if (!result.getBooleanValue("has_more")) {
                return;
            }
            long nextCursor = result.getLongValue("next_cursor");
            //游标未推进时兜底递增，避免 has_more 与 next_cursor 不一致导致死循环
            cursor = nextCursor > cursor ? nextCursor : cursor + USER_PAGE_SIZE;
        }
    }

    @Override
    public List<TpCheckin> listCheckins(TpTimeWindow window) {
        List<TpCheckin> result = new ArrayList<>();
        if (window == null || !window.isValid()) {
            return result;
        }
        List<String> userIds = listUsersCached().stream()
                .map(TpUser::getExId)
                .filter(id -> id != null && !id.isBlank())
                .toList();
        if (userIds.isEmpty()) {
            return result;
        }
        //时间窗边界即为查询边界：接口支持精确到秒，无需再按日期前后退让
        long fromEpoch = TpTimes.toEpochSecond(window.getFrom());
        long toEpoch = TpTimes.toEpochSecond(window.getTo());
        LocalDateTime segFrom = window.getFrom();
        while (segFrom.isBefore(window.getTo())) {
            LocalDateTime segTo = segFrom.plusDays(CHECKIN_MAX_SPAN_DAYS);
            if (segTo.isAfter(window.getTo())) {
                segTo = window.getTo();
            }
            String from = segFrom.format(DINGTALK_DATETIME);
            String to = segTo.format(DINGTALK_DATETIME);
            for (int beginIdx = 0; beginIdx < userIds.size(); beginIdx += CHECKIN_USER_BATCH) {
                List<String> batch = userIds.subList(beginIdx,
                        Math.min(beginIdx + CHECKIN_USER_BATCH, userIds.size()));
                collectCheckins(batch, from, to, fromEpoch, toEpoch, result);
            }
            segFrom = segTo;
        }
        //打卡流水补齐三类业务信息（供调用方按天合并状态）：审批类型、请假状态、排班
        fillApprovalTypes(result);
        //请假/排班属「辅助标注」：接口未授权或临时不可用时只降级告警，不能连累打卡流水落库
        try {
            fillLeaveStatus(result, window);
        } catch (Exception e) {
            log.warn("[开放平台] 钉钉请假状态回填失败，本轮仅缺请假标注: {}", e.getMessage());
        }
        try {
            fillSchedules(result, window);
        } catch (Exception e) {
            log.warn("[开放平台] 钉钉排班回填失败，本轮仅缺排班标注: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 回填审批实例的审批类型（请假/出差/加班）
     * <p>
     * 同一次拉取内按 procInstId 去重，避免同一审批被多条打卡流水重复查询。
     * 单条查询失败只记日志，不影响本轮取数（审批信息是辅助标注）。
     *
     * @param checkins 打卡流水
     */
    private void fillApprovalTypes(List<TpCheckin> checkins) {
        Map<String, String> cache = new HashMap<>();
        for (TpCheckin checkin : checkins) {
            String procInstId = checkin.getProcInstId();
            if (procInstId == null || procInstId.isBlank()) {
                continue;
            }
            String tag = cache.computeIfAbsent(procInstId, this::fetchApprovalType);
            if (tag == null) {
                continue;
            }
            checkin.setApprovalType(tag);
            //请假优先于打卡异常：审批已通过，不应因未打卡/迟到计异常
            if (APPROVAL_LEAVE.equals(tag)) {
                checkin.setExceptionType("6");
            }
        }
    }

    /**
     * 查询单个审批实例的审批类型
     *
     * @param procInstId 审批实例ID
     * @return 请假 / 出差 / 加班 / 其他；查询失败返回 null
     */
    private String fetchApprovalType(String procInstId) {
        try {
            JSONObject response = apiClient.apiGet(PROC_INST_PATH,
                    Map.of("processInstanceId", procInstId));
            JSONObject result = response == null ? null : response.getJSONObject("result");
            if (result == null) {
                return null;
            }
            //审批标题与表单内容都可能出现类型关键词，整体匹配即可（单实例报文很小）
            String text = result.toJSONString();
            if (text.contains(APPROVAL_LEAVE)) {
                return APPROVAL_LEAVE;
            }
            if (text.contains(APPROVAL_TRIP)) {
                return APPROVAL_TRIP;
            }
            if (text.contains(APPROVAL_OVERTIME)) {
                return APPROVAL_OVERTIME;
            }
            return "其他";
        } catch (Exception e) {
            log.warn("[开放平台] 钉钉审批实例查询失败，跳过该实例: procInstId={}, {}", procInstId, e.getMessage());
            return null;
        }
    }

    /**
     * 回填请假状态（getleavestatus）
     * <p>
     * 接口按 userid 批量（≤100 人）+ 时间区间（毫秒）返回请假区间，
     * 此处按 (人, 归属日期在请假区间内) 回填请假状态码。
     *
     * @param checkins 打卡流水
     * @param window   时间窗
     */
    private void fillLeaveStatus(List<TpCheckin> checkins, TpTimeWindow window) {
        List<String> userIds = distinctUserIds(checkins);
        if (userIds.isEmpty()) {
            return;
        }
        long startMillis = TpTimes.toEpochSecond(window.getFrom()) * 1000L;
        long endMillis = TpTimes.toEpochSecond(window.getTo()) * 1000L;
        for (int begin = 0; begin < userIds.size(); begin += LEAVE_USER_BATCH) {
            List<String> batch = userIds.subList(begin, Math.min(begin + LEAVE_USER_BATCH, userIds.size()));
            long offset = 0L;
            while (true) {
                Map<String, String> params = new HashMap<>();
                params.put("userid_list", String.join(",", batch));
                params.put("start_time", String.valueOf(startMillis));
                params.put("end_time", String.valueOf(endMillis));
                params.put("offset", String.valueOf(offset));
                params.put("size", String.valueOf(LEAVE_PAGE_SIZE));
                JSONObject response = apiClient.post("/topapi/attendance/getleavestatus", params);
                JSONObject result = response == null ? null : response.getJSONObject("result");
                if (result == null) {
                    break;
                }
                JSONArray leaveList = result.getJSONArray("leave_status");
                if (leaveList != null) {
                    for (int i = 0; i < leaveList.size(); i++) {
                        applyLeave(checkins, leaveList.getJSONObject(i));
                    }
                }
                if (!result.getBooleanValue("has_more")) {
                    break;
                }
                offset += LEAVE_PAGE_SIZE;
            }
        }
    }

    /**
     * 把一条请假区间挂到命中人员当天的打卡流水上
     *
     * @param checkins 打卡流水
     * @param item     请假记录
     */
    private void applyLeave(List<TpCheckin> checkins, JSONObject item) {
        String userId = item.getString("userid");
        String leaveCode = item.getString("leave_code");
        Long start = item.getLong("start_time");
        Long end = item.getLong("end_time");
        if (userId == null || leaveCode == null || start == null || end == null) {
            return;
        }
        String fromDate = TpTimes.formatDate(TpTimes.fromEpochSecond(start / 1000L));
        String toDate = TpTimes.formatDate(TpTimes.fromEpochSecond(end / 1000L));
        for (TpCheckin checkin : checkins) {
            if (!userId.equals(checkin.getExUserId())) {
                continue;
            }
            String workDate = checkin.getWorkDate();
            if (workDate != null && workDate.compareTo(fromDate) >= 0 && workDate.compareTo(toDate) <= 0) {
                checkin.setLeaveCode(leaveCode);
            }
        }
    }

    /**
     * 回填排班信息（schedule/listbyusers）
     * <p>
     * 按「人 + 时间区间」批量查询排班：{@code userids} 一次最多 50 人，区间跨度 ≤7 天、距今 180 天内。
     * 此处按 (人, 归属日期) 回填排班ID与当班起止时间，供调用方识别多班次。
     * <p>
     * 注意不能换成 {@code /topapi/attendance/listschedule}：该接口必传 {@code workDate}、按天返回
     * 全企业排班，且固定班制只能查未来 15 天，回溯一个月必然查不到历史。
     *
     * @param checkins 打卡流水
     * @param window   时间窗
     */
    private void fillSchedules(List<TpCheckin> checkins, TpTimeWindow window) {
        List<String> userIds = distinctUserIds(checkins);
        if (userIds.isEmpty()) {
            return;
        }
        //操作人userId：接口必传，未配置时退取本批第一个人员（应用自身的考勤组查询权限才是关键）
        String opUserId = tpConfig.getDingtalkOpUserId();
        LocalDateTime segFrom = window.getFrom();
        while (segFrom.isBefore(window.getTo())) {
            LocalDateTime segTo = segFrom.plusDays(SCHEDULE_MAX_SPAN_DAYS);
            if (segTo.isAfter(window.getTo())) {
                segTo = window.getTo();
            }
            long startMillis = TpTimes.toEpochSecond(segFrom) * 1000L;
            long endMillis = TpTimes.toEpochSecond(segTo) * 1000L;
            for (int begin = 0; begin < userIds.size(); begin += SCHEDULE_USER_BATCH) {
                List<String> batch = userIds.subList(begin, Math.min(begin + SCHEDULE_USER_BATCH, userIds.size()));
                Map<String, String> params = new HashMap<>();
                params.put("op_user_id", opUserId == null || opUserId.isBlank() ? batch.get(0) : opUserId);
                params.put("userids", String.join(",", batch));
                params.put("from_date_time", String.valueOf(startMillis));
                params.put("to_date_time", String.valueOf(endMillis));
                JSONObject response = apiClient.post("/topapi/attendance/schedule/listbyusers", params);
                applySchedules(checkins, extractSchedules(response));
            }
            segFrom = segTo;
        }
    }

    /**
     * 取排班明细数组
     * <p>
     * listbyusers 的 {@code result} 直接就是排班数组；兼容个别版本包一层 {@code schedules} 的形态。
     *
     * @param response 响应
     * @return 排班数组，无数据返回 null
     */
    private JSONArray extractSchedules(JSONObject response) {
        if (response == null) {
            return null;
        }
        Object result = response.get("result");
        if (result instanceof JSONArray array) {
            return array;
        }
        if (result instanceof JSONObject object) {
            return object.getJSONArray("schedules");
        }
        return null;
    }

    /**
     * 把排班明细挂到命中人员当天的打卡流水上
     *
     * @param checkins  打卡流水
     * @param schedules 排班明细
     */
    private void applySchedules(List<TpCheckin> checkins, JSONArray schedules) {
        if (schedules == null || schedules.isEmpty()) {
            return;
        }
        //先按 (人,日期) 聚合：OnDuty 取最早计划时间作上班、OffDuty 取最晚计划时间作下班
        Map<String, String[]> merged = new HashMap<>();
        for (int i = 0; i < schedules.size(); i++) {
            JSONObject item = schedules.getJSONObject(i);
            String userId = firstNonBlank(item.getString("userid"), item.getString("user_id"));
            String workDate = normalizeWorkDate(firstNonBlank(item.getString("work_date"),
                    item.getString("check_date")));
            if (userId == null || workDate == null) {
                continue;
            }
            String[] slot = merged.computeIfAbsent(userId + "|" + workDate, key -> new String[3]);
            if (slot[2] == null) {
                //排班ID：listbyusers 返回 id；兼容 plan_id / shift_id 命名
                slot[2] = firstNonBlank(item.getString("plan_id"), item.getString("planId"),
                        item.getString("id"), item.getString("shift_id"));
            }
            String planCheckTime = formatScheduleTime(
                    firstNonBlank(item.getString("plan_check_time"), item.getString("start_time")));
            if (planCheckTime == null) {
                continue;
            }
            String checkType = item.getString("check_type");
            if (isDutyType(checkType, "OffDuty", "下班")) {
                if (slot[1] == null || planCheckTime.compareTo(slot[1]) > 0) {
                    slot[1] = planCheckTime;
                }
            } else if (isDutyType(checkType, "OnDuty", "上班")) {
                if (slot[0] == null || planCheckTime.compareTo(slot[0]) < 0) {
                    slot[0] = planCheckTime;
                }
            }
        }
        if (merged.isEmpty()) {
            return;
        }
        for (TpCheckin checkin : checkins) {
            String[] slot = merged.get(checkin.getExUserId() + "|" + checkin.getWorkDate());
            if (slot == null) {
                continue;
            }
            if (slot[2] != null) {
                checkin.setPlanId(slot[2]);
            }
            if (slot[0] != null) {
                checkin.setScheduleStartTime(slot[0]);
            }
            if (slot[1] != null) {
                checkin.setScheduleEndTime(slot[1]);
            }
        }
    }

    /**
     * 判断考勤类型（接口返回英文枚举 OnDuty/OffDuty，兼容中文）
     *
     * @param checkType 考勤类型
     * @param code      英文枚举
     * @param cn        中文关键字
     * @return 是否匹配
     */
    private boolean isDutyType(String checkType, String code, String cn) {
        if (checkType == null) {
            return false;
        }
        String text = checkType.trim();
        return code.equalsIgnoreCase(text) || text.contains(cn);
    }

    /**
     * 打卡流水中的去重人员ID
     *
     * @param checkins 打卡流水
     * @return 人员ID列表
     */
    private List<String> distinctUserIds(List<TpCheckin> checkins) {
        List<String> userIds = new ArrayList<>();
        for (TpCheckin checkin : checkins) {
            String userId = checkin.getExUserId();
            if (userId != null && !userId.isBlank() && !userIds.contains(userId)) {
                userIds.add(userId);
            }
        }
        return userIds;
    }

    /**
     * 排班时间归一：毫秒时间戳或时间文本
     *
     * @param raw 原始值
     * @return yyyyMMddHHmmss，无法解析返回 null
     */
    private String formatScheduleTime(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            long millis = Long.parseLong(text);
            return TpTimes.format(TpTimes.fromEpochSecond(millis > 100000000000L ? millis / 1000L : millis));
        } catch (NumberFormatException e) {
            LocalDateTime time = TpTimes.parseDateTime(text);
            if (time == null) {
                //兼容 "2021-01-14 09:00:00" / "2021-01-14T09:00:00" 这类带分隔符的文本
                String digits = text.replaceAll("[^0-9]", "");
                if (digits.length() >= 14) {
                    time = TpTimes.parseDateTime(digits.substring(0, 14));
                } else if (digits.length() >= 8) {
                    time = TpTimes.parseDateTime(digits.substring(0, 8));
                }
            }
            return time == null ? null : TpTimes.format(time);
        }
    }

    /**
     * 日期归一为 yyyyMMdd
     *
     * @param text 日期文本（yyyy-MM-dd / yyyyMMdd）
     * @return yyyyMMdd，无法解析返回 null
     */
    private String normalizeWorkDate(String text) {
        if (text == null) {
            return null;
        }
        String digits = text.replace("-", "").replace("/", "").trim();
        return digits.length() >= 8 ? digits.substring(0, 8) : null;
    }

    /**
     * 取第一个非空文本
     *
     * @param values 候选值
     * @return 非空值，全空返回 null
     */
    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    /**
     * 递归收集部门
     *
     * @param parentId 父部门ID
     * @param orgMap   收集结果
     */
    private void collectDepartments(long parentId, Map<String, TpOrg> orgMap) {
        Map<String, String> params = new HashMap<>();
        params.put("dept_id", String.valueOf(parentId));
        params.put("language", "zh_CN");
        JSONObject response = apiClient.post("/topapi/v2/department/listsub", params);
        //2.0 版 result 直接为部门数组（1.0 版是 result.dept + result.has_more），且无分页
        JSONArray departments = response.getJSONArray("result");
        if (departments == null) {
            log.warn("[开放平台] 钉钉部门列表响应结构异常，dept_id={} 未取到子部门", parentId);
            return;
        }
        for (int i = 0; i < departments.size(); i++) {
            JSONObject item = departments.getJSONObject(i);
            TpOrg org = toOrg(item);
            if (org.getExId() == null || orgMap.containsKey(org.getExId())) {
                continue;
            }
            orgMap.put(org.getExId(), org);
            collectDepartments(Long.parseLong(org.getExId()), orgMap);
        }
    }

    /**
     * 拉取一批用户的打卡流水
     *
     * @param userIds   用户ID批
     * @param from      起始时间 yyyy-MM-dd HH:mm:ss
     * @param to        结束时间 yyyy-MM-dd HH:mm:ss
     * @param fromEpoch 窗口起始时间戳
     * @param toEpoch   窗口结束时间戳
     * @param result    结果收集器
     */
    private void collectCheckins(List<String> userIds, String from, String to,
                                long fromEpoch, long toEpoch, List<TpCheckin> result) {
        JSONObject body = new JSONObject();
        body.put("userIds", userIds);
        body.put("checkDateFrom", from);
        body.put("checkDateTo", to);
        body.put("isI18n", false);
        //该接口要求请求体为 JSON（发表单会返回 errcode=43009），且不支持 offset/limit 分页，
        //一次返回该批用户该时段的全部流水
        JSONObject response = apiClient.postJson("/attendance/listRecord", body);
        //recordresult 位于响应顶层，无 topapi 接口常见的 result 包装
        JSONArray records = response == null ? null : response.getJSONArray("recordresult");
        if (records == null) {
            log.warn("[开放平台] 钉钉打卡响应缺少 recordresult，本批 {} 人、时段 {}~{} 未取到数据",
                    userIds.size(), from, to);
            return;
        }
        for (int i = 0; i < records.size(); i++) {
            TpCheckin checkin = toCheckin(records.getJSONObject(i));
            if (checkin == null) {
                continue;
            }
            LocalDateTime checkinTime = TpTimes.parseDateTime(checkin.getCheckinTime());
            if (checkinTime == null) {
                continue;
            }
            long epoch = TpTimes.toEpochSecond(checkinTime);
            if (epoch >= fromEpoch && epoch <= toEpoch) {
                result.add(checkin);
            }
        }
    }

    /**
     * 部门对象转换
     *
     * @param item 渠道数据
     * @return 机构
     */
    private TpOrg toOrg(JSONObject item) {
        TpOrg org = new TpOrg();
        Object deptId = item.get("dept_id");
        org.setExId(deptId == null ? null : String.valueOf(deptId));
        Object parentId = item.get("parent_id");
        org.setExParentId(parentId == null ? null : String.valueOf(parentId));
        org.setName(item.getString("name"));
        org.setOrderNum(item.getIntValue("order"));
        if (tpConfig.isRawDataEnabled()) {
            org.setRawJson(item.toJSONString());
        }
        return org;
    }

    /**
     * 人员对象转换
     *
     * @param item 渠道数据
     * @return 人员
     */
    private TpUser toUser(JSONObject item) {
        TpUser user = new TpUser();
        user.setExId(item.getString("userid"));
        user.setName(item.getString("name"));
        user.setMobile(item.getString("mobile"));
        user.setEmail(item.getString("email"));
        //职位字段：1.0 版为 position，2.0 版为 title
        String position = item.getString("position");
        if (position == null || position.isBlank()) {
            position = item.getString("title");
        }
        user.setPosition(position);
        List<String> deptIds = parseDeptIdList(item);
        if (!deptIds.isEmpty()) {
            user.setExDeptId(deptIds.get(0));
            user.setExDeptIds(deptIds);
        } else {
            Object deptId = item.get("dept_id");
            if (deptId != null) {
                user.setExDeptId(String.valueOf(deptId));
            }
        }
        //active=true 表示在职；钉钉未返回 active 视为在职
        Boolean active = item.getBoolean("active");
        user.setStatus(active == null || active ? "1" : "5");
        if (tpConfig.isRawDataEnabled()) {
            user.setRawJson(item.toJSONString());
        }
        return user;
    }

    /**
     * 解析所属部门ID列表
     * <p>
     * 1.0 版返回 JSON 数组，2.0 版返回形如 {@code "[2,3,4]"} 的字符串，两种形态都要兼容。
     *
     * @param item 渠道数据
     * @return 部门ID列表
     */
    private List<String> parseDeptIdList(JSONObject item) {
        List<String> ids = new ArrayList<>();
        Object raw = item.get("dept_id_list");
        if (raw == null) {
            return ids;
        }
        if (raw instanceof JSONArray) {
            JSONArray array = (JSONArray) raw;
            for (int i = 0; i < array.size(); i++) {
                ids.add(String.valueOf(array.get(i)));
            }
            return ids;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return ids;
        }
        if (text.startsWith("[") && text.endsWith("]")) {
            text = text.substring(1, text.length() - 1);
        }
        for (String part : text.split(",")) {
            String value = part.trim().replace("\"", "");
            if (!value.isEmpty()) {
                ids.add(value);
            }
        }
        return ids;
    }

    /**
     * 打卡流水转换
     *
     * @param item 渠道数据
     * @return 打卡流水（无有效时间返回 null）
     */
    private TpCheckin toCheckin(JSONObject item) {
        //钉钉标记的无效打卡不入库
        if (isInvalidRecord(item)) {
            return null;
        }
        LocalDateTime time = parseCheckinTime(item.getString("userCheckTime"));
        if (time == null) {
            return null;
        }
        TpCheckin checkin = new TpCheckin();
        checkin.setExUserId(item.getString("userId"));
        checkin.setExRecordId(item.getString("id"));
        checkin.setCheckinTime(TpTimes.format(time));
        checkin.setWorkDate(TpTimes.formatDate(time));
        checkin.setCheckinType(TpTimes.toCheckinTypeFromDing(item.getString("checkType")));
        checkin.setExceptionType(TpTimes.toExceptionTypeFromDing(
                item.getString("timeResult"), item.getString("locationResult")));
        //不写 LOCATION：listRecord 只给位置校验结果（Normal/Outside/NotSigned）而无地点文本，
        //当地点存会把枚举值展示成"Normal"；原始枚举保留在 RAWDATA 里可回溯。
        checkin.setDeviceName(item.getString("sourceType"));
        //审批实例与排班：listRecord 直接返回时先用上，缺失的再由审批/排班接口回填
        checkin.setProcInstId(item.getString("procInstId"));
        checkin.setPlanId(item.getString("planId"));
        if (tpConfig.isRawDataEnabled()) {
            checkin.setRawJson(item.toJSONString());
        }
        return checkin;
    }

    /**
     * 判定是否钉钉无效打卡
     * <p>
     * 钉钉将迟到二次确认、作弊打卡等待复核记录归为无效打卡，文档要求接入方自行过滤。
     * 判据取 {@code invalidRecordType}（异常信息类型，正常记录不返回该字段）；
     * 不用 {@code isLegal} 作判据——钉钉文档对其 Y/N 语义描述前后矛盾，用它有误删真实打卡的风险。
     *
     * @param item 渠道数据
     * @return 无效返回 true
     */
    private boolean isInvalidRecord(JSONObject item) {
        String invalidType = item.getString("invalidRecordType");
        return invalidType != null && !invalidType.isBlank();
    }

    /**
     * 解析钉钉打卡时间
     *
     * @param text 时间文本
     * @return 时间，解析失败返回 null
     */
    private LocalDateTime parseCheckinTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        LocalDateTime time = TpTimes.parseDingtalkTime(text);
        if (time != null) {
            return time;
        }
        //兼容毫秒时间戳
        try {
            long millis = Long.parseLong(text.trim());
            return TpTimes.fromEpochSecond(millis / 1000);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}