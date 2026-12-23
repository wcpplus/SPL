package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 受理总台列表行视图（端点 6 receipts，详设 §20.5 第 6 条三端 VO 白名单之一）。
 *
 * <p>禁出字段（服务层不得塞入）：OBJKEY、RESOLVERKEY（只给处理人姓名）、WORKGUARD、
 * DRAFT* 全列、内部日志与草稿快照、NOTE 骨架备注。字段键集合被单测钉死，扩列须同步测试与契约。
 *
 * @author farm2-perf
 */
@Data
public class ReceiptView {

    /** 申诉单 ID */
    private String appealId;
    /** 周期 ID */
    private String cycleId;
    /** 周期名称（门户待办副行展示） */
    private String cycleName;
    /** 考核项目（方案）名称，门户待办首标题；项目软删时为 null，前端回退周期名 */
    private String projectName;
    /** 考核表 ID */
    private String sheetId;
    /** 被考核人姓名（OBJKEY 登录名不下发） */
    private String objname;
    /** 工单状态码 1~5 */
    private String astate;
    /** 工单状态中文名 */
    private String astateName;
    /** 来源码：1本人提交/2代登记 */
    private String source;
    /** 来源中文名 */
    private String sourceName;
    /** 代登记联系渠道（本人单恒 SELF） */
    private String contactway;
    /** 代登记原因（仅 SOURCE=2 有值） */
    private String proxyreason;
    /** 申诉理由（列表截断展示交前端 tooltip） */
    private String reason;
    /** 当前处理人姓名（无处理人给「—」，登录名不下发） */
    private String resolverName;
    /** 建单人姓名（代登记时=真实代录人） */
    private String createByName;
    /** 受理截止时刻 yyyyMMddHHmmss */
    private String deadline;
    /** 提交时间 */
    private String ctime;
    /** 办结时间 */
    private String finishtime;
    /** 终止时间 */
    private String canceltime;
    /** 终止原因 */
    private String cancelreason;
    /** 终止来源 SELF/DESK/STOP */
    private String cancelsource;
    /** 终止来源中文名 */
    private String cancelsourceName;
    /** 办结处理意见（4 态有值，R3c 起写入） */
    private String result;
    /** 排队第 N 位，仅 astate=1 装配，其余 null */
    private Integer queuePosition;
    /** 停留时长白话文本（未办结=提交到当前，已结束=提交到办结/终止） */
    private String stayText;
    /** 证据附件数量 */
    private int evidenceCount;
    /** 代登记单是否已记录线下告知（SOURCE=2 且 NOTIFYJSON 非空=true；本人单恒 false） */
    private boolean notifyRecorded;
}
