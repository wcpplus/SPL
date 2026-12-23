package org.farm2.openplatform.dto;

import lombok.Data;
import org.farm2.openplatform.enums.TpOpType;

/**
 * 打卡流水（打卡级）
 * <p>
 * 本 DTO 是"一次打卡一条"的流水，天级聚合（一人一天一条）由调用方完成；
 * 落库幂等键由调用方按 {@code (SOURCE, EXUSERID, WORKDATE)} 组合。
 * 企微打卡接口不返回记录ID，且补卡/改卡会改写原记录，故不能以第三方记录ID作唯一键。
 *
 * @author farm2-openplatform
 */
@Data
public class TpCheckin {

    /**
     * 第三方用户ID
     */
    private String exUserId;

    /**
     * 打卡时间 yyyyMMddHHmmss
     */
    private String checkinTime;

    /**
     * 打卡归属日期 yyyyMMdd
     */
    private String workDate;

    /**
     * 打卡类型：1 上班、2 下班、3 外出、9 其他
     */
    private String checkinType;

    /**
     * 异常类型：1 正常、2 迟到、3 早退、4 缺卡、5 外出、6 请假、7 旷工
     */
    private String exceptionType;

    /**
     * 打卡地点
     */
    private String location;

    /**
     * 打卡设备或 WiFi 名称
     */
    private String deviceName;

    /**
     * 第三方记录ID（钉钉 record_id；企微为空，仅作追溯不作唯一键）
     */
    private String exRecordId;

    /**
     * 第三方原始报文（参数可关）
     */
    private String rawJson;

    /**
     * 关联的审批实例ID（钉钉）
     */
    private String procInstId;

    /**
     * 审批类型（钉钉审批实例回填）：请假 / 出差 / 加班 / 其他
     */
    private String approvalType;

    /**
     * 排班ID（钉钉）
     */
    private String planId;

    /**
     * 请假状态码（钉钉 getleavestatus 回填）
     */
    private String leaveCode;

    /**
     * 当班开始时间 yyyyMMddHHmmss（钉钉排班回填）
     */
    private String scheduleStartTime;

    /**
     * 当班结束时间 yyyyMMddHHmmss（钉钉排班回填）
     */
    private String scheduleEndTime;

    /**
     * 变更语义（UPSERT/DELETE）
     */
    private TpOpType opType = TpOpType.UPSERT;

    /**
     * 是否为"未打卡"占位记录（目前仅企微会产出）
     * <p>
     * 企微对缺卡的班次也返回一条记录：checkin_time 等于应打卡时间，地点/设备均空。
     * 它不是真实打卡，聚合时不得计入打卡时间与次数，仅作缺卡信号；
     * 钉钉 listRecord 只返回真实打卡，恒为 false。
     */
    private boolean placeholder;
}
