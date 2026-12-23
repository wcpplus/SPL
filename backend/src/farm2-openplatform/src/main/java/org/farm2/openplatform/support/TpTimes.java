package org.farm2.openplatform.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 时间与枚举值转换（渠道差异集中收口）
 * <p>
 * 统一时区 {@code Asia/Shanghai}；对外时间格式 {@code yyyyMMddHHmmss} / {@code yyyyMMdd}
 * （符合 SPL 数据库设计规范的日期列约定）。
 *
 * @author farm2-openplatform
 */
public final class TpTimes {

    /**
     * 统一时区
     */
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /**
     * 日期时间格式（14 位）
     */
    public static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * 日期格式（8 位）
     */
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    private TpTimes() {
    }

    /**
     * 格式化为 yyyyMMddHHmmss
     *
     * @param time 时间
     * @return 字符串，空返回空串
     */
    public static String format(LocalDateTime time) {
        return time == null ? "" : time.format(DATETIME);
    }

    /**
     * 格式化为 yyyyMMdd
     *
     * @param time 时间
     * @return 字符串，空返回空串
     */
    public static String formatDate(LocalDateTime time) {
        return time == null ? "" : time.format(DATE);
    }

    /**
     * Unix 秒 → 本地时间
     *
     * @param epochSecond 秒级时间戳
     * @return 本地时间
     */
    public static LocalDateTime fromEpochSecond(long epochSecond) {
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(epochSecond), ZONE);
    }

    /**
     * 本地时间 → Unix 秒
     *
     * @param time 本地时间
     * @return 秒级时间戳
     */
    public static long toEpochSecond(LocalDateTime time) {
        return time.atZone(ZONE).toEpochSecond();
    }

    /**
     * 解析钉钉时间（yyyy-MM-dd HH:mm:ss）
     *
     * @param text 文本
     * @return 本地时间，解析失败返回 null
     */
    public static LocalDateTime parseDingtalkTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.trim();
        try {
            if (value.length() > 10) {
                value = value.replace(' ', 'T');
                if (value.length() == 10) {
                    value = value + "T00:00:00";
                }
                return LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
            }
            return LocalDate.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd")).atStartOfDay();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析 yyyyMMddHHmmss / yyyyMMdd 文本
     *
     * @param text 文本
     * @return 本地时间，解析失败返回 null
     */
    public static LocalDateTime parseDateTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String value = text.trim();
        try {
            if (value.length() == 8) {
                return LocalDate.parse(value, DATE).atStartOfDay();
            }
            if (value.length() >= 14) {
                return LocalDateTime.parse(value.substring(0, 14), DATETIME);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 企微打卡类型 → 本地类型码
     * <ul>
     *     <li>OnDuty / 上班打卡 → 1</li>
     *     <li>OffDuty / 下班打卡 → 2</li>
     *     <li>Outer / 外出打卡 → 3</li>
     *     <li>其他 → 9</li>
     * </ul>
     * 说明：企微 getcheckindata 实测返回中文文案（上班打卡等），钉钉返回英文枚举，两者均兼容。
     *
     * @param checkinType 渠道 checkin_type
     * @return 类型码
     */
    public static String toCheckinType(String checkinType) {
        if (checkinType == null) {
            return "9";
        }
        switch (checkinType.trim().toLowerCase()) {
            case "onduty":
            case "上班打卡":
                return "1";
            case "offduty":
            case "下班打卡":
                return "2";
            case "outer":
            case "外出打卡":
                return "3";
            default:
                return "9";
        }
    }

    /**
     * 企微异常文案 → 本地异常码
     * <p>
     * 企微 getcheckindata 的 exception_type 实测为中文文案（如"时间异常;地点异常"），
     * 无数字码可用，故按文案类别 + 与排班时间（sch_checkin_time）比较推导：
     * 旷工/未打卡（缺卡）/请假直接映射；时间异常时上班晚于排班记迟到、下班早于排班记早退
     * （与钉钉"时间异常优先"口径一致）；其余地点异常记外出；无文案为正常。
     * <p>
     * 注意"未打卡"必须先于时间比较落码：企微对缺卡生成的占位记录里
     * checkin_time 就等于 sch_checkin_time，若先比时间会被误判成正常。
     *
     * @param exceptionText  企微 exception_type 文案
     * @param localCheckinType 本地类型码（1 上班 / 2 下班）
     * @param checkinEpoch   实际打卡时间（Unix 秒）
     * @param schEpoch       排班打卡时间（Unix 秒，0 表示无）
     * @return 本地异常码
     */
    public static String toExceptionTypeFromWecom(String exceptionText, String localCheckinType,
                                                  long checkinEpoch, long schEpoch) {
        String text = exceptionText == null ? "" : exceptionText.trim();
        if (text.isEmpty()) {
            return "1";
        }
        if (text.contains("旷工")) {
            return "7";
        }
        if (text.contains("未打卡") || text.contains("缺卡")) {
            return "4";
        }
        if (text.contains("请假")) {
            return "6";
        }
        if (schEpoch > 0 && "1".equals(localCheckinType) && checkinEpoch > schEpoch) {
            return "2";
        }
        if (schEpoch > 0 && "2".equals(localCheckinType) && checkinEpoch < schEpoch) {
            return "3";
        }
        if (text.contains("地点异常")) {
            return "5";
        }
        return "1";
    }

    /**
     * 判定企微打卡记录是否为"未打卡"占位
     * <p>
     * 企微对缺卡的班次也会返回一条记录：exception_type 含"未打卡"，
     * checkin_time 等于 sch_checkin_time（应打卡时间），地点/设备/WiFi 均为空。
     * 它不是真实打卡，不能计入打卡时间与次数，只作缺卡信号。
     *
     * @param exceptionText 企微 exception_type 文案
     * @return 占位记录返回 true
     */
    public static boolean isWecomUnsigned(String exceptionText) {
        String text = exceptionText == null ? "" : exceptionText.trim();
        return text.contains("未打卡");
    }

    /**
     * 钉钉 check_type → 本地类型码
     *
     * @param checkType 钉钉 check_type（OnDuty/OffDuty/Outer 等）
     * @return 类型码
     */
    public static String toCheckinTypeFromDing(String checkType) {
        return toCheckinType(checkType);
    }

    /**
     * 钉钉打卡异常判定 → 本地异常码
     * <p>
     * 钉钉不用数字异常码，异常语义拆在两个相互独立的字段上：
     * {@code timeResult}（时间结果）与 {@code locationResult}（位置结果）。
     * 口径：时间异常优先；时间正常时，位置范围外记为外出。
     * 本地字典无"严重迟到"档，{@code SeriousLate} 并入迟到。
     *
     * @param timeResult     钉钉 timeResult（Normal/Early/Late/SeriousLate/Absenteeism/NotSigned）
     * @param locationResult 钉钉 locationResult（Normal/Outside/NotSigned）
     * @return 本地异常码
     */
    public static String toExceptionTypeFromDing(String timeResult, String locationResult) {
        String time = timeResult == null ? "" : timeResult.trim();
        switch (time) {
            case "Late":
            case "SeriousLate":
                return "2";
            case "Early":
                return "3";
            case "Absenteeism":
                return "7";
            case "NotSigned":
                return "4";
            default:
                break;
        }
        //时间正常（或未知取值）才看位置：范围外为外出打卡
        if ("Outside".equalsIgnoreCase(locationResult == null ? "" : locationResult.trim())) {
            return "5";
        }
        return "1";
    }

    /**
     * 异常类型码 → 本地异常码
     * <ul>
     *     <li>0 正常 → 1</li>
     *     <li>1 迟到 → 2</li>
     *     <li>2 早退 → 3</li>
     *     <li>3 旷工 → 7</li>
     *     <li>4 缺卡 → 4</li>
     *     <li>5 外勤/外出 → 5</li>
     *     <li>6 请假 → 6</li>
     * </ul>
     *
     * @param exceptionTypeId 渠道异常码
     * @return 本地异常码
     */
    public static String toExceptionType(Integer exceptionTypeId) {
        if (exceptionTypeId == null) {
            return "1";
        }
        switch (exceptionTypeId) {
            case 0:
                return "1";
            case 1:
                return "2";
            case 2:
                return "3";
            case 3:
                return "7";
            case 4:
                return "4";
            case 5:
                return "5";
            case 6:
                return "6";
            default:
                return "1";
        }
    }
}
