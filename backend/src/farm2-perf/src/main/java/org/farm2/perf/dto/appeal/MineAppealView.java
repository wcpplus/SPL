package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.etask.AttachmentView;

import java.util.ArrayList;
import java.util.List;

/**
 * 本人申诉视图（P5-R3a，详设 §20.5 第 6 条三端 VO 白名单之一）。
 *
 * <p>GET /api/perfappeal/mine 列表/详情共用：列表不装配 timeline/evidence 明细
 * （只给 evidenceCount），带 appealId 查详情时装配全量。
 * 禁出字段（服务层不得塞入）：OBJKEY、RESOLVERKEY、WORKGUARD、DRAFT* 全列、
 * 内部日志与草稿快照、匿名评价人身份。
 *
 * @author farm2-perf
 */
@Data
public class MineAppealView {

    /** 申诉单 ID */
    private String appealId;
    /** 周期 ID */
    private String cycleId;
    /** 周期名称 */
    private String cycleName;
    /** 考核表 ID */
    private String sheetId;
    /** 被考核人姓名（本人即自己；OBJKEY 不下发） */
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
    /** 建单人姓名（代登记时=真实代录人，D5 代登记信息可见） */
    private String createByName;
    /** 申诉理由 */
    private String reason;
    /** 受理截止时刻（周期 APPEALEND 快照，varchar14） */
    private String deadline;
    /** 提交时间 */
    private String ctime;
    /** 办结时间 */
    private String finishtime;
    /** 终止时间（撤回/作废/强停） */
    private String canceltime;
    /** 终止原因 */
    private String cancelreason;
    /** 终止来源 SELF/DESK/STOP */
    private String cancelsource;
    /** 终止来源中文名 */
    private String cancelsourceName;
    /** 办结处理意见（4 态可见，R3c 起有值） */
    private String result;
    /** 排队第 N 位（仅 1 态装配，其余为 null） */
    private Integer queuePosition;
    /** 证据附件数量（列表轻量展示） */
    private int evidenceCount;
    /** 证据附件明细（仅详情装配） */
    private List<AttachmentView> evidence = new ArrayList<>();
    /** 进度时间线（仅详情装配；内部草稿/讨论动作不下发） */
    private List<TimelineNode> timeline = new ArrayList<>();

    /**
     * 本人可见时间线节点。内部动作（SAVE_DRAFT 等）由服务层白名单过滤，
     * 匿名评价身份不进入任何节点内容。
     */
    @Data
    public static class TimelineNode {
        /** 动作码（白名单子集：CREATE/ASSIGN/REASSIGN/RETURN/FINISH/WITHDRAW/VOID/CANCEL） */
        private String action;
        /** 动作中文名 */
        private String actionName;
        /** 发生时间 */
        private String ctime;
        /** 操作人姓名（系统动作为系统） */
        private String operatorName;
        /** 原因/白话摘要（退回原因对本人可见） */
        private String reason;
    }
}
