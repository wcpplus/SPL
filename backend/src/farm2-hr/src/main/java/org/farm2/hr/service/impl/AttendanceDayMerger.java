package org.farm2.hr.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.openplatform.dto.TpCheckin;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 打卡流水 → 天级考勤记录 聚合器
 * <p>
 * 口径：<b>一人一天一条</b>。同一天的多次打卡（多班次）合并进一行：
 * <ul>
 *     <li>{@code PUNCHTIMES}：各次打卡 HH:mm 去重后按时间升序拼接；{@code PUNCHCOUNT} 为次数；</li>
 *     <li>{@code CHECKINTIME}：当日首次打卡时间（天级代表值）；</li>
 *     <li>{@code DAYSTATUS}：当日状态标签去重后按固定顺序拼接（仅标注、不求和），
 *     来源为各打卡的异常类型 + 审批类型（请假/出差/加班）+ 请假状态码；</li>
 *     <li>{@code EXCEPTIONTYPE}：取当日最严重异常码作代表值（天级已无单一异常语义）；</li>
 *     <li>{@code LOCATION}/{@code DEVICENAME}：当日去重合并；{@code RAWDATA}：当日流水 JSON 数组。</li>
 * </ul>
 * 聚合结果不含入库审计字段（CTIME/EUSERKEY/STATE 等），由调用方按插入/更新分别初始化。
 *
 * @author farm2-hr
 */
@Component
public class AttendanceDayMerger {

    /**
     * 未匹配到本地员工时的占位值（数据库规范：无关联填 'NONE'）
     */
    private static final String NONE = "NONE";

    /**
     * 正常异常码（不生成状态标签）
     */
    private static final String EXCEPTION_NORMAL = "1";

    /**
     * 审批类型 → 状态标签（仅这三类进状态；其他审批不参与考勤状态）
     */
    private static final Map<String, String> APPROVAL_LABELS = Map.of(
            "请假", "请假", "出差", "出差", "加班", "加班");

    /**
     * 异常码 → 状态标签
     */
    private static final Map<String, String> EXCEPTION_LABELS = Map.of(
            "2", "迟到", "3", "早退", "4", "缺卡", "5", "外出", "6", "请假", "7", "旷工");

    /**
     * 状态标签展示顺序（后果重的在前，审批类在后）
     */
    private static final List<String> LABEL_ORDER = List.of(
            "旷工", "缺卡", "迟到", "早退", "外出", "请假", "出差", "加班");

    /**
     * 异常码严重度（用于挑当日代表异常码，越靠前越严重）
     */
    private static final List<String> EXCEPTION_SEVERITY = List.of("7", "4", "2", "3", "6", "5", "1");

    /**
     * 按 (第三方用户ID, 归属日期) 把打卡流水聚合为天级记录
     *
     * @param source     来源渠道（WECOM / DINGTALK）
     * @param records    打卡级流水
     * @param userKeyMap 第三方用户ID → 本地登录名（未匹配的按 NONE 处理）
     * @return 天级记录列表（同一 (人,日) 仅一条）
     */
    public List<HrCheckinRecord> merge(String source, List<TpCheckin> records,
                                       Map<String, String> userKeyMap) {
        if (records == null || records.isEmpty()) {
            return new ArrayList<>();
        }
        //分组键 = 第三方用户ID + 归属日期：一人一天一组
        Map<String, List<TpCheckin>> groups = new LinkedHashMap<>();
        for (TpCheckin record : records) {
            if (record == null || isBlank(record.getExUserId()) || isBlank(record.getWorkDate())) {
                //缺人/缺日期无法归属，丢弃（渠道侧异常数据）
                continue;
            }
            String key = record.getExUserId() + "|" + record.getWorkDate();
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(record);
        }

        List<HrCheckinRecord> days = new ArrayList<>(groups.size());
        for (List<TpCheckin> group : groups.values()) {
            days.add(toDayRecord(source, group, userKeyMap));
        }
        //排序仅为了入库顺序稳定（同一批数据反复拉取写入顺序一致）
        days.sort(Comparator.comparing(HrCheckinRecord::getWorkdate)
                .thenComparing(HrCheckinRecord::getExuserid));
        return days;
    }

    /**
     * 单个 (人,日) 分组 → 一条天级记录
     *
     * @param source     来源渠道
     * @param group      同一天同一人的打卡流水（非空）
     * @param userKeyMap 第三方用户ID → 本地登录名
     * @return 天级记录
     */
    private HrCheckinRecord toDayRecord(String source, List<TpCheckin> group,
                                        Map<String, String> userKeyMap) {
        List<TpCheckin> sorted = new ArrayList<>(group);
        sorted.sort(Comparator.comparing(TpCheckin::getCheckinTime,
                Comparator.nullsLast(Comparator.naturalOrder())));

        HrCheckinRecord day = new HrCheckinRecord();
        day.setSource(source);
        day.setExuserid(sorted.get(0).getExUserId());
        day.setWorkdate(sorted.get(0).getWorkDate());
        day.setUserkey(userKeyMap.getOrDefault(day.getExuserid(), NONE));

        Set<String> punchTimes = new LinkedHashSet<>();
        Set<String> labels = new LinkedHashSet<>();
        Set<String> locations = new LinkedHashSet<>();
        Set<String> devices = new LinkedHashSet<>();
        Set<String> rawItems = new LinkedHashSet<>();
        String firstCheckinTime = null;
        String firstCheckinType = null;
        String firstRecordId = null;
        String worstException = null;

        for (TpCheckin record : sorted) {
            //"未打卡"占位（企微缺卡）的 checkinTime 就是应打卡时间：
            //只贡献缺卡标签与原始报文，不参与打卡时间/次数/地点/设备统计
            if (!record.isPlaceholder()) {
                if (firstCheckinTime == null && !isBlank(record.getCheckinTime())) {
                    firstCheckinTime = record.getCheckinTime();
                }
                if (firstCheckinType == null && !isBlank(record.getCheckinType())) {
                    firstCheckinType = record.getCheckinType();
                }
                if (firstRecordId == null && !isBlank(record.getExRecordId())) {
                    firstRecordId = record.getExRecordId();
                }
                String punch = toHourMinute(record.getCheckinTime());
                if (punch != null) {
                    punchTimes.add(punch);
                }
                addIfNotBlank(locations, record.getLocation());
                addIfNotBlank(devices, record.getDeviceName());
            }
            addLabel(labels, labelOf(EXCEPTION_LABELS, record.getExceptionType()));
            addLabel(labels, labelOf(APPROVAL_LABELS, record.getApprovalType()));
            if (!isBlank(record.getLeaveCode())) {
                //有请假状态码（无论审批报文是否解析出类型）即记请假
                labels.add("请假");
            }
            addIfNotBlank(rawItems, record.getRawJson());
            worstException = worse(worstException, record.getExceptionType());
        }

        day.setCheckintime(firstCheckinTime);
        day.setCheckintype(firstCheckinType);
        day.setExrecordid(firstRecordId);
        //当天全是缺卡占位时没有打卡时间，与 LOCATION 口径一致留 null（不写空串）
        day.setPunchtimes(joinOrNull(punchTimes));
        day.setPunchcount(punchTimes.size());
        day.setDaystatus(joinLabels(labels));
        day.setExceptiontype(worstException == null ? EXCEPTION_NORMAL : worstException);
        day.setLocation(joinOrNull(locations));
        day.setDevicename(joinOrNull(devices));
        day.setRawdata(toRawArray(rawItems));
        return day;
    }

    /**
     * 取当日严重度最高的异常码（正常码仅在无其他异常时作代表值）
     *
     * @param current 当前代表值
     * @param candidate 新候选值
     * @return 更严重的那个
     */
    private String worse(String current, String candidate) {
        if (isBlank(candidate)) {
            return current;
        }
        if (isBlank(current)) {
            return candidate;
        }
        return severityOf(candidate) < severityOf(current) ? candidate : current;
    }

    /**
     * 异常码严重度（越小越严重，未知码排最后）
     *
     * @param code 异常码
     * @return 排序值
     */
    private int severityOf(String code) {
        int index = EXCEPTION_SEVERITY.indexOf(code);
        return index < 0 ? EXCEPTION_SEVERITY.size() : index;
    }

    /**
     * 按固定顺序拼接状态标签
     *
     * @param labels 标签集合
     * @return 逗号分隔标签串，空返回 null
     */
    private String joinLabels(Set<String> labels) {
        List<String> ordered = new ArrayList<>();
        for (String label : LABEL_ORDER) {
            if (labels.contains(label)) {
                ordered.add(label);
            }
        }
        return ordered.isEmpty() ? null : String.join(",", ordered);
    }

    /**
     * 当日流水原始报文 → JSON 数组（非 JSON 的按字符串入组）
     *
     * @param rawItems 各次打卡原始报文
     * @return JSON 数组文本，空返回 null
     */
    private String toRawArray(Set<String> rawItems) {
        if (rawItems.isEmpty()) {
            return null;
        }
        JSONArray array = new JSONArray();
        for (String raw : rawItems) {
            try {
                array.add(JSON.parse(raw));
            } catch (Exception e) {
                //报文非合法 JSON 时保留原文，便于回溯
                array.add(raw);
            }
        }
        return array.toJSONString();
    }

    /**
     * 打卡时间 → HH:mm
     *
     * @param checkinTime yyyyMMddHHmmss
     * @return HH:mm，无法解析返回 null
     */
    private String toHourMinute(String checkinTime) {
        if (checkinTime == null || checkinTime.length() < 12) {
            return null;
        }
        return checkinTime.substring(8, 10) + ":" + checkinTime.substring(10, 12);
    }

    /**
     * 集合拼接（去重后按原序）
     *
     * @param values 值集合
     * @return 逗号分隔串，空返回 null
     */
    private String joinOrNull(Set<String> values) {
        return values.isEmpty() ? null : String.join(",", values);
    }

    /**
     * 非空才入集合
     *
     * @param target 目标集合
     * @param value  值
     */
    private void addIfNotBlank(Set<String> target, String value) {
        if (!isBlank(value)) {
            target.add(value.trim());
        }
    }

    /**
     * 查标签表（键可为 null）
     * <p>
     * 标签表由 {@link Map#of} 生成，属不可变集合：{@code get(null)} 会直接抛 NPE
     * （ImmutableCollections$MapN.probe 要对键取 hashCode）。而审批类型只有命中审批实例的
     * 打卡才有值、企微侧压根不产出该字段，键为 null 是常态，查询前必须先挡掉。
     *
     * @param labels 标签表
     * @param code   码值（可为 null）
     * @return 标签，未命中返回 null
     */
    private String labelOf(Map<String, String> labels, String code) {
        return code == null ? null : labels.get(code);
    }

    /**
     * 非空标签才入集合
     *
     * @param target 目标集合
     * @param label  标签（可为 null）
     */
    private void addLabel(Set<String> target, String label) {
        if (label != null) {
            target.add(label);
        }
    }

    /**
     * 空串判定
     *
     * @param value 值
     * @return 是否为空
     */
    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
