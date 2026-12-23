package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉处理人任务列表行视图（端点 11 tasks，详设 §20.5 第 6 条三端 VO 白名单之一）。
 *
 * <p>服务端硬过滤 RESOLVERKEY=当前登录人＋账号启用＋持 perfAppeal.handle，
 * 前端不再做属主过滤。禁出字段（服务层不得塞入）：OBJKEY、RESOLVERKEY（列表只承载本人任务，
 * 登录名级内部列不下发）、WORKGUARD、DRAFTMETAJSON/DRAFTREV 等草稿内部列、NOTE 骨架备注。
 * 字段键集合被单测钉死，扩列须同步测试与契约。
 *
 * @author farm2-perf
 */
@Data
public class HandlerTaskView {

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
    /** 工单状态码 1~5（本列表实际只出 2/3/4/5） */
    private String astate;
    /** 工单状态中文名 */
    private String astateName;
    /** 来源码：1本人提交/2代登记 */
    private String source;
    /** 来源中文名 */
    private String sourceName;
    /** 代登记联系渠道 */
    private String contactway;
    /** 代登记原因（仅 SOURCE=2 有值） */
    private String proxyreason;
    /** 申诉理由（截断展示交前端 tooltip） */
    private String reason;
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
    /** 办结处理意见（4 态有值） */
    private String result;
    /** 停留时长白话文本（未办结=提交到当前，已结束=提交到办结/终止） */
    private String stayText;
    /** 证据附件数量 */
    private int evidenceCount;
    /** 是否存在当前草稿（3 态有草稿=true，前端显草稿标记） */
    private boolean draftPresent;
    /** 当前是否可写（持权启用＋工单 2/3 态＋周期公示中，四者全满足） */
    private boolean writable;
    /** 不可写白话原因（writable=true 时为 null，前端置灰提示用） */
    private String writableBlockReason;
}
