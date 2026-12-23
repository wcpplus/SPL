package org.farm2.perf.dto.appeal;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfCalibrationSheetView;
import org.farm2.perf.dto.etask.AttachmentView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 申诉处理人办案视图（端点 12 handle-view，详设 §20.5 第 6 条三端 VO 白名单之一）。
 *
 * <p>当前处理人硬条＋账号启用＋持 perfAppeal.handle 才可读，覆盖工单 2~5 态与周期 6/7/8。
 * 与总台详情的差别：①仅当前处理人可读（RESOLVERKEY 硬条）；②内嵌工作台同构数据 workbench
 * （类型同校准 sheet 响应，匿名脱敏由 PerfCalibrationInputService.fillView 单点保证，申诉不另起炉灶）；
 * ③writable 预演写口四步硬校的当前结果，false 时给白话原因，前端整窗只读。
 * 禁出字段：OBJKEY/RESOLVERKEY/WORKGUARD 登录名级内部列、NOTE 骨架备注。
 * 字段键集合被单测钉死，扩列须同步测试与契约。
 *
 * @author farm2-perf
 */
@Data
public class HandlerAppealView {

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
    /** 工单状态码 1~5（本视图实际只出 2/3/4/5） */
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
    /** 停留时长白话文本 */
    private String stayText;
    /** 本考核表有效结果版本数（「结果已变更 N 次」提示） */
    private int sheetVersionCount;
    /** 证据附件明细 */
    private List<AttachmentView> evidence = new ArrayList<>();
    /** 全过程处理日志（内部动作不过滤，处理人只给姓名） */
    private List<ReceiptLogNode> logs = new ArrayList<>();
    /** 代登记线下告知记录（SOURCE=2 才有值） */
    private List<NotifyRecord> notifyRecords = new ArrayList<>();

    /*---------------- 草稿快照授权面（handle 是两个可读草稿面之一，§20.5 第 6 条） ----------------*/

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

    /*---------------- 写口闸预演与工作台 ----------------*/

    /** 当前是否可写（持权启用＋工单 2/3 态＋周期公示中）；整窗只读开关 */
    private boolean writable;
    /** 不可写白话原因（writable=true 时为 null） */
    private String writableBlockReason;
    /**
     * 考核表工作台同构数据（与 GET /api/perfcalibration/sheet/{sheetId} 响应同型，
     * 公共工作台 perf_result_workbench 直接消费；匿名通道脱敏由校准侧单点完成）。
     */
    private PerfCalibrationSheetView workbench;
}
