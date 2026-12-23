package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.etask.AttachmentView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 受理总台全过程详情视图（端点 7 receipt-view，1~5 态全覆盖）。
 *
 * <p>与本人详情的差别：日志不过滤（含 SAVE_DRAFT/RESTORE 内部动作）、可经块定位读取草稿快照、
 * 含代登记线下告知与本考核表结果版本数（分派提示「结果已变更 N 次」）。
 * 禁出字段同 {@link ReceiptView}：OBJKEY/RESOLVERKEY/WORKGUARD 登录名级内部列不下发。
 * 字段键集合被单测钉死，扩列须同步测试与契约。
 *
 * @author farm2-perf
 */
@Data
public class ReceiptDetailView {

    /** 申诉单 ID */
    private String appealId;
    /** 周期 ID */
    private String cycleId;
    /** 周期名称 */
    private String cycleName;
    /** 考核表 ID */
    private String sheetId;
    /** 被考核人姓名 */
    private String objname;
    /** 工单状态码 1~5 */
    private String astate;
    /** 工单状态中文名 */
    private String astateName;
    /** 来源码：1本人提交/2代登记 */
    private String source;
    /** 来源中文名 */
    private String sourceName;
    /** 代登记联系渠道 */
    private String contactway;
    /** 代登记原因 */
    private String proxyreason;
    /** 申诉理由全文 */
    private String reason;
    /** 当前处理人姓名 */
    private String resolverName;
    /** 建单人姓名 */
    private String createByName;
    /** 受理截止时刻 */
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
    /** 办结处理意见 */
    private String result;
    /** 排队第 N 位，仅 astate=1 */
    private Integer queuePosition;
    /** 停留时长白话文本 */
    private String stayText;
    /** 本考核表有效结果版本数（分派窗「结果已变更 N 次」提示） */
    private int sheetVersionCount;
    /** 证据附件明细 */
    private List<AttachmentView> evidence = new ArrayList<>();
    /** 全过程日志（内部动作不过滤） */
    private List<ReceiptLogNode> logs = new ArrayList<>();
    /** 代登记线下告知记录（SOURCE=2 才有值） */
    private List<NotifyRecord> notifyRecords = new ArrayList<>();

    /*---------------- 草稿快照授权面（R3b 只读通道；R3c 草稿保存启用后有数据） ----------------*/

    /** 是否存在当前草稿 */
    private boolean draftPresent;
    /** 最后草稿时间 */
    private String draftTime;
    /** 草稿基于的全场结果版本 */
    private Integer draftRev;
    /** 草稿编辑版本（只增不复用） */
    private Integer draftEditRev;
    /** 草稿快照：逻辑键 → 快照原文 JSON（经块定位与摘要校验读取） */
    private Map<String, String> draftSnapshots = new LinkedHashMap<>();
}
