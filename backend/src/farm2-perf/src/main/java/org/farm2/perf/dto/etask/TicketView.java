package org.farm2.perf.dto.etask;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 取票视图（GET /api/perfetask/{id}/ticket 响应，F3-1 M3c，§20.8-7/N4 一次定全）。
 * 字段对齐前端 perf_row_form 第四宿主全量接线；F3-2a 起契约随评分面演进而扩展
 * （dynRows.raterkey 匿名出库置 null，M6；方案定义面见 SchemeView GET /{id}/scheme）。
 *
 * @author farm2-perf
 */
@Data
public class TicketView {

    /*---------------- 任务/窗口上下文 ----------------*/

    private String etaskId;
    private String cycleId;
    private String cycleName;
    private String sheetId;
    private String groupId;
    private String unitId;
    private String unitName;
    /** 任务态 1待评/2已交/3跳过/4关闭 */
    private String tstate;
    /** 1匿名/0实名（前端据此隐藏评价人身份信息） */
    private String anonymous;
    private String submittime;
    /** 管理员退回原因（etask.NOTE，纯人类文本） */
    private String returnNote;
    /** 补评/返工特许标记（关窗后凭此+TSTATE=1 获得交票资格） */
    private String reopenflag;
    /** 护栏强制放行标记（按任务一次性，提交成功清 0） */
    private String forceflag;
    /** 单元窗口态 1待开/2已开/3已关（交票门禁用） */
    private String wstate;
    /** 多设备并发版本 token=perf_score.ETIME 最大值（无票行给 null），N7 */
    private String etag;

    /*---------------- 被评人信息 ----------------*/

    private String objkey;
    private String objname;
    private String orgname;
    private String postname;

    /*---------------- 有效票与综合分（F3-2a M3，D-40） ----------------*/

    /** 有效票数=同 sheet+单元 TSTATE=2 且 RATERKEY≠NONE 的轻量 COUNT（撤回确认框 X） */
    private int validVotes;
    /** 有效票下限（快照当前单元 minrater，仅 6 型有值，null=不限；撤回确认框 Y） */
    private Integer minRater;
    /** 综合得分（直读 sheet.TOTALSCORE，重算回写 4 位小数；为空前端显"综合得分暂不可用"） */
    private BigDecimal totalScore;

    /*---------------- 填写顺序护栏（D-26） ----------------*/

    /** 前排单元是否就绪（无真人 TSTATE=1 即就绪） */
    private boolean prereqReady;
    /** 未就绪前排单元名（置灰提示/强制放行二次确认用） */
    private List<String> prereqNames;

    /*---------------- 票数据 ----------------*/

    /** 按指标分组的已存票行（含草稿，ORDER BY INDKEY,DYNID） */
    private List<TicketItem> items;
    /** 动态指标行（草稿仅属主可见、正式行他单元只读） */
    private List<DynRow> dynRows;

    /** 一个指标项的票行集合 */
    @Data
    public static class TicketItem {
        private String gitemId;
        private String indkey;
        private List<Row> rows;
    }

    /** 单条值行：静态 DYNID=NONE，动态=perf_dynitem.ID */
    @Data
    public static class Row {
        private String dynId;
        /** valuekey→值（数字 BigDecimal/选项 opt/文本/日期/附件 ID 清单） */
        private java.util.Map<String, Object> values;
        private String submitted;
        private String etime;
        /**
         * F3-3 附件型值槽回显元数据：valuekey→文件清单（仅已注册的 STATE=1 持久文件，
         * 顺序跟随 values 内附件 ID 数组；无附件的票行/值槽不出键，复用 AttachmentView 同字段面）。
         */
        private java.util.Map<String, java.util.List<AttachmentView>> fileMetas;
    }

    /** 动态指标行视图 */
    @Data
    public static class DynRow {
        private String id;
        private String indkey;
        private String valuesjson;
        private Integer sortcode;
        /** 1草稿/2正式 */
        private String rowstate;
        /** 行属主（前端据此判定可增删） */
        private String raterkey;
        /** 是否当前登录人属主 */
        private boolean mine;
        /**
         * B 切片：附件型值槽（valuetype=7）回显元数据：valuekey→文件清单（仅已注册的 STATE=1
         * 持久文件，顺序跟随票行 VALUESJSON 数组；无附件不出键）。经"动态行 ID=票行 DYNID"
         * 反查票行后复用 PerfAttachmentService.resolveRowMetas，与 Row.fileMetas 同构。
         */
        private java.util.Map<String, java.util.List<AttachmentView>> fileMetas;
    }
}
