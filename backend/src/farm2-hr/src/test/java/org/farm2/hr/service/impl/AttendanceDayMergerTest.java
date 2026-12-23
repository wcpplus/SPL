package org.farm2.hr.service.impl;

import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.openplatform.dto.TpCheckin;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 打卡流水 → 天级聚合：
 * 审批类型/异常类型为 null 是常态（企微不产出审批字段、钉钉只有命中审批实例的打卡才有），
 * 标签表为 Map.of 生成的不可变集合，get(null) 会抛 NPE，必须挡掉。
 */
class AttendanceDayMergerTest {

    private final AttendanceDayMerger merger = new AttendanceDayMerger();

    @Test
    void mergeWhenApprovalTypeIsNull() {
        //企微形态：只有异常码，没有审批类型/请假码
        List<TpCheckin> records = new ArrayList<>();
        records.add(checkin("u1", "20261109", "20261109090200", "1"));
        records.add(checkin("u1", "20261109", "20261109183000", "2"));

        Map<String, String> userKeyMap = new HashMap<>();
        userKeyMap.put("u1", "zhangsan");

        List<HrCheckinRecord> days = merger.merge("WECOM", records, userKeyMap);

        assertEquals(1, days.size());
        HrCheckinRecord day = days.get(0);
        assertEquals("zhangsan", day.getUserkey());
        assertEquals("09:02,18:30", day.getPunchtimes());
        assertEquals(Integer.valueOf(2), day.getPunchcount());
        //首次打卡时间作天级代表值，异常码取当日最严重的
        assertEquals("20261109090200", day.getCheckintime());
        assertEquals("2", day.getExceptiontype());
        assertEquals("迟到", day.getDaystatus());
    }

    @Test
    void mergeWhenApprovalTypePresent() {
        //钉钉形态：命中请假审批，异常码同时被置为 6（请假），标签需去重
        TpCheckin record = checkin("u2", "20261109", "20261109090500", "6");
        record.setApprovalType("请假");
        List<TpCheckin> records = new ArrayList<>();
        records.add(record);

        List<HrCheckinRecord> days = merger.merge("DINGTALK", records, new HashMap<>());

        assertEquals(1, days.size());
        assertEquals("请假", days.get(0).getDaystatus());
        //未绑定本地账号按 NONE 占位
        assertEquals("NONE", days.get(0).getUserkey());
    }

    @Test
    void mergeWhenExceptionAndApprovalTypeAllNull() {
        //两侧字段全空也不能抛异常：仅无状态标签
        TpCheckin record = checkin("u3", "20261109", "20261109090500", null);
        record.setApprovalType(null);
        List<TpCheckin> records = new ArrayList<>();
        records.add(record);

        List<HrCheckinRecord> days = merger.merge("WECOM", records, new HashMap<>());

        assertEquals(1, days.size());
        assertNull(days.get(0).getDaystatus());
        //无异常码时按正常码兜底
        assertEquals("1", days.get(0).getExceptiontype());
    }

    @Test
    void mergeIgnoresUnsignedPlaceholderPunch() {
        //企微缺卡占位：checkinTime 是应打卡时间，不得计入打卡时间/次数，只贡献缺卡标签
        List<TpCheckin> records = new ArrayList<>();
        records.add(checkin("u4", "20261109", "20261109101700", "2"));
        records.add(placeholder("u4", "20261109", "20261109170000"));

        List<HrCheckinRecord> days = merger.merge("WECOM", records, new HashMap<>());

        assertEquals(1, days.size());
        HrCheckinRecord day = days.get(0);
        assertEquals("10:17", day.getPunchtimes());
        assertEquals(Integer.valueOf(1), day.getPunchcount());
        //当天真实打卡迟到 + 下班缺卡，两个标签共存
        assertEquals("缺卡,迟到", day.getDaystatus());
        //异常码取当日最严重的：缺卡(4) 重于迟到(2)
        assertEquals("4", day.getExceptiontype());
    }

    @Test
    void mergeDayWithOnlyPlaceholders() {
        //整天只有缺卡占位：不应凭空造出 09:00,17:00 的打卡
        List<TpCheckin> records = new ArrayList<>();
        records.add(placeholder("u5", "20261109", "20261109090000"));
        records.add(placeholder("u5", "20261109", "20261109170000"));

        List<HrCheckinRecord> days = merger.merge("WECOM", records, new HashMap<>());

        assertEquals(1, days.size());
        HrCheckinRecord day = days.get(0);
        assertNull(day.getPunchtimes());
        assertEquals(Integer.valueOf(0), day.getPunchcount());
        assertNull(day.getCheckintime());
        assertEquals("缺卡", day.getDaystatus());
        assertEquals("4", day.getExceptiontype());
    }

    /**
     * 构造一条打卡流水
     *
     * @param userId      第三方用户ID
     * @param workDate    归属日期
     * @param checkinTime 打卡时间 yyyyMMddHHmmss
     * @param exception   异常码（可为 null）
     * @return 打卡流水
     */
    private TpCheckin checkin(String userId, String workDate, String checkinTime, String exception) {
        TpCheckin checkin = new TpCheckin();
        checkin.setExUserId(userId);
        checkin.setWorkDate(workDate);
        checkin.setCheckinTime(checkinTime);
        checkin.setCheckinType("1");
        checkin.setExceptionType(exception);
        return checkin;
    }

    /**
     * 构造一条企微"未打卡"占位记录（checkinTime 实为应打卡时间）
     *
     * @param userId      第三方用户ID
     * @param workDate    归属日期
     * @param checkinTime 应打卡时间 yyyyMMddHHmmss
     * @return 占位记录
     */
    private TpCheckin placeholder(String userId, String workDate, String checkinTime) {
        TpCheckin checkin = checkin(userId, workDate, checkinTime, "4");
        checkin.setCheckinType("2");
        checkin.setPlaceholder(true);
        return checkin;
    }
}
