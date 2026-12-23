package org.farm2.hr.domain;

import lombok.Data;

/**
 * 考勤记录（天级：一人一天一条）
 * <p>
 * 对应表 hr_checkin_record。数据来自开放平台接入层（钉钉/企业微信）的打卡流水，
 * 由 {@code HrOpenApiDataHandle} 按 (人,日) 聚合后、以幂等键
 * {@code (SOURCE, EXUSERID, WORKDATE)} upsert 写入。
 * <p>
 * 关键约定：
 * <ul>
 *     <li><b>天级唯一</b>：多班次、多次打卡合并为一行，只标注状态、不求和，天然规避多班次重复计数；</li>
 *     <li>{@code DAYSTATUS} 为当日状态标签串（如"迟到,加班"），{@code PUNCHTIMES} 为当日各次打卡 HH:mm 串；</li>
 *     <li>{@code CHECKINTIME} 存当日首次打卡时间，{@code CHECKINTYPE}/{@code EXCEPTIONTYPE} 退化为代表值（可空）；</li>
 *     <li>{@code USERKEY} 为本地员工登录名，未匹配到员工时填 {@code NONE}（不建 LOCAL_USER）；</li>
 *     <li>{@code RAWDATA} 为当日各次打卡的原始报文数组，由参数 {@code rawData.enable} 控制是否写入。</li>
 * </ul>
 *
 * @author farm2-hr
 */
@Data
public class HrCheckinRecord {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 来源渠道：WECOM、DINGTALK */
    private String source;
    /** 第三方用户ID */
    private String exuserid;
    /** 第三方记录ID（钉钉 record_id；天级取当日首条，仅作追溯） */
    private String exrecordid;
    /** 本地员工登录名，未匹配员工填 NONE */
    private String userkey;
    /** 归属日期 yyyyMMdd */
    private String workdate;
    /** 当日首次打卡时间 yyyyMMddHHmmss */
    private String checkintime;
    /** 打卡类型（天级无单一类型，保留当日首条，可空）：1上班、2下班、3外出、9其他 */
    private String checkintype;
    /** 异常类型（天级已合并进 DAYSTATUS，保留当日首条异常码，可空） */
    private String exceptiontype;
    /** 当日状态标签串（逗号分隔，仅标注不求和），如：迟到,加班 */
    private String daystatus;
    /** 当日各次打卡 HH:mm（逗号分隔，多班次合并） */
    private String punchtimes;
    /** 当日打卡次数（展示用，不参与求和） */
    private Integer punchcount;
    /** 打卡地点（当日去重合并） */
    private String location;
    /** 打卡设备或WiFi名称（当日去重合并） */
    private String devicename;
    /** 第三方原始报文（当日流水 JSON 数组） */
    private String rawdata;
    /** 数据接收时间 yyyyMMddHHmmss */
    private String receivetime;
}
