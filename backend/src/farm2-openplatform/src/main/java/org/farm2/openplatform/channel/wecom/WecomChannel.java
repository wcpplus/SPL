package org.farm2.openplatform.channel.wecom;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.openplatform.channel.TpChannel;
import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpTimeWindow;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.openplatform.support.TpConfig;
import org.farm2.openplatform.support.TpTimes;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 企业微信渠道实现（官方 REST API）
 * <p>
 * 取数口径：
 * <ul>
 *     <li>机构：{@code /cgi-bin/department/list} 自根部门(id=1) 递归，子部门一次取全；</li>
 *     <li>人员：{@code GET /cgi-bin/user/list?department_id=1&fetch_child=1} 一次取全公司（必须 GET，参数走 query）；</li>
 *     <li>打卡：{@code /cgi-bin/checkin/getcheckindata}（opencheckindatatype=3 明细），
 *     useridlist 每批 ≤100 人，cursor 翻页到 next_cursor=0。</li>
 * </ul>
 * 说明：企业微信<b>没有</b>自建应用可用的通讯录变更回调（change_contact 只回调给通讯录同步助手），
 * 故本渠道恒为拉取模式。
 *
 * @author farm2-openplatform
 */
@Component
public class WecomChannel implements TpChannel {

    /**
     * 企微根部门ID
     */
    private static final long ROOT_DEPT_ID = 1L;

    /**
     * 打卡接口单次最多携带的用户数
     */
    private static final int CHECKIN_USER_BATCH = 100;

    @Autowired
    private WecomApiClient apiClient;
    @Autowired
    private TpConfig tpConfig;

    @Override
    public TpSource source() {
        return TpSource.WECOM;
    }

    @Override
    public boolean enabled() {
        return tpConfig.isEnabled(TpSource.WECOM);
    }

    @Override
    public List<TpOrg> listOrgs() {
        Map<String, TpOrg> orgMap = new LinkedHashMap<>();
        // 根部门（id=1）必须补齐：department/list 只返回子部门，
        // 若缺根，全量比对时会把本地根机构误判为"远端已删"而误软删。
        TpOrg root = new TpOrg();
        root.setExId(String.valueOf(ROOT_DEPT_ID));
        root.setExParentId("0");
        root.setName(fetchRootDeptName());
        orgMap.put(root.getExId(), root);
        collectDepartments(ROOT_DEPT_ID, orgMap);
        return new ArrayList<>(orgMap.values());
    }

    /**
     * 取根部门名称（department/get；失败降级为固定名，不影响主流程）
     *
     * @return 根部门名称
     */
    private String fetchRootDeptName() {
        try {
            JSONObject response = apiClient.get("/cgi-bin/department/get",
                    Map.of("id", String.valueOf(ROOT_DEPT_ID)));
            if (response != null) {
                String name = response.getString("name");
                if (name != null && !name.isBlank()) {
                    return name;
                }
            }
        } catch (Exception e) {
            //根部门名取不到不影响机构同步，降级为固定名
        }
        return "企业微信";
    }

    @Override
    public List<TpUser> listUsers() {
        //该接口官方定为 GET、参数走 query：误用 POST+JSON 体时服务端读不到 department_id，
        //会返回 errcode=60003「department not found」（并非真的部门不存在）
        JSONObject response = apiClient.get("/cgi-bin/user/list",
                Map.of("department_id", String.valueOf(ROOT_DEPT_ID), "fetch_child", "1"));
        JSONArray userList = response.getJSONArray("userlist");
        List<TpUser> users = new ArrayList<>();
        if (userList == null) {
            return users;
        }
        for (int i = 0; i < userList.size(); i++) {
            JSONObject item = userList.getJSONObject(i);
            TpUser user = toUser(item);
            if (user.getExId() != null) {
                users.add(user);
            }
        }
        return users;
    }

    @Override
    public List<TpCheckin> listCheckins(TpTimeWindow window) {
        List<TpCheckin> result = new ArrayList<>();
        if (window == null || !window.isValid()) {
            return result;
        }
        List<String> userIds = listUsers().stream()
                .map(TpUser::getExId)
                .filter(id -> id != null && !id.isBlank())
                .toList();
        if (userIds.isEmpty()) {
            return result;
        }
        long startTime = TpTimes.toEpochSecond(window.getFrom());
        long endTime = TpTimes.toEpochSecond(window.getTo());
        //按 100 人一批查询，批内用 cursor 翻页
        for (int begin = 0; begin < userIds.size(); begin += CHECKIN_USER_BATCH) {
            List<String> batch = userIds.subList(begin, Math.min(begin + CHECKIN_USER_BATCH, userIds.size()));
            int cursor = 0;
            while (true) {
                JSONObject request = new JSONObject();
                request.put("opencheckindatatype", 3);
                request.put("starttime", startTime);
                request.put("endtime", endTime);
                request.put("useridlist", batch);
                request.put("cursor", cursor);
                //limit 不传时企微默认为 0（每页 0 条），必须显式指定
                request.put("limit", CHECKIN_USER_BATCH);
                JSONObject response = apiClient.postJson("/cgi-bin/checkin/getcheckindata", request);
                JSONArray records = response.getJSONArray("checkindata");
                if (records != null) {
                    for (int i = 0; i < records.size(); i++) {
                        TpCheckin checkin = toCheckin(records.getJSONObject(i));
                        if (checkin != null) {
                            result.add(checkin);
                        }
                    }
                }
                Integer next = response.getInteger("next_cursor");
                if (next == null || next == 0) {
                    break;
                }
                cursor = next;
            }
        }
        return result;
    }

    /**
     * 递归收集部门
     *
     * @param parentId 父部门ID
     * @param orgMap   收集结果
     */
    private void collectDepartments(long parentId, Map<String, TpOrg> orgMap) {
        JSONObject response = apiClient.get("/cgi-bin/department/list", Map.of("id", String.valueOf(parentId)));
        JSONArray departments = response.getJSONArray("department");
        if (departments == null) {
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
     * 部门对象转换
     *
     * @param item 渠道数据
     * @return 机构
     */
    private TpOrg toOrg(JSONObject item) {
        TpOrg org = new TpOrg();
        Object id = item.get("id");
        org.setExId(id == null ? null : String.valueOf(id));
        Object parentId = item.get("parentid");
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
        user.setPosition(item.getString("position"));
        JSONArray departments = item.getJSONArray("department");
        if (departments != null && !departments.isEmpty()) {
            user.setExDeptId(String.valueOf(departments.get(0)));
            List<String> deptIds = new ArrayList<>();
            for (int i = 0; i < departments.size(); i++) {
                deptIds.add(String.valueOf(departments.get(i)));
            }
            user.setExDeptIds(deptIds);
        }
        Integer status = item.getInteger("status");
        user.setStatus(status == null ? "1" : String.valueOf(status));
        if (tpConfig.isRawDataEnabled()) {
            user.setRawJson(item.toJSONString());
        }
        return user;
    }

    /**
     * 打卡流水转换
     *
     * @param item 渠道数据
     * @return 打卡流水（无有效时间返回 null）
     */
    private TpCheckin toCheckin(JSONObject item) {
        //企微 getcheckindata 实际返回字段为 checkin_time（非 time），取错会导致整条记录被丢弃
        Long time = item.getLong("checkin_time");
        if (time == null) {
            return null;
        }
        LocalDateTime checkinTime = TpTimes.fromEpochSecond(time);
        TpCheckin checkin = new TpCheckin();
        checkin.setExUserId(item.getString("userid"));
        checkin.setCheckinTime(TpTimes.format(checkinTime));
        checkin.setWorkDate(TpTimes.formatDate(checkinTime));
        //checkin_type 实测返回中文（上班打卡/下班打卡/外出打卡），toCheckinType 已兼容
        String checkinType = TpTimes.toCheckinType(item.getString("checkin_type"));
        checkin.setCheckinType(checkinType);
        //exception_type 实测返回中文文案（如"时间异常;地点异常"），结合排班时间推导本地异常码
        String exceptionText = item.getString("exception_type");
        checkin.setExceptionType(TpTimes.toExceptionTypeFromWecom(exceptionText,
                checkinType, time, item.getLongValue("sch_checkin_time")));
        //"未打卡"是企微对缺卡生成的占位记录：checkin_time 实为应打卡时间，不得当真实打卡
        checkin.setPlaceholder(TpTimes.isWecomUnsigned(exceptionText));
        String location = item.getString("location_title");
        if (location == null || location.isBlank()) {
            location = item.getString("location_detail");
        }
        checkin.setLocation(location);
        String device = item.getString("wifiname");
        if (device == null || device.isBlank()) {
            device = item.getString("deviceid");
        }
        checkin.setDeviceName(device);
        if (tpConfig.isRawDataEnabled()) {
            checkin.setRawJson(item.toJSONString());
        }
        return checkin;
    }
}