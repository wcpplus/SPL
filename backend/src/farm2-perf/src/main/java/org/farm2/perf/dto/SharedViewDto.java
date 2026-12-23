package org.farm2.perf.dto;

import lombok.Data;
import org.farm2.perf.dto.etask.AttachmentView;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F7-S3 共评组共填视图（GET /api/perfshared/{etaskId}/view|admin-view 响应）。
 *
 * <p>与环评票 TicketView 的本质差异：共评组没有单元聚合层、没有按人分的票，
 * 本视图返回的是 perf_shared_score 合并后的<b>当前值唯一事实源</b>（N19：只看当前值+最后修改痕迹，
 * 不按来源通道还原历史，旧值查 perf_audit）。
 *
 * <p>宇宙三态（{@link #universe}）：整个字段 null=本通道未配 RATABLEJSON，全值可评；
 * 内层缺 gitemId 键=该挂接全值可评；值为空集=该挂接本通道只读；非空集=仅集合内 valuekey 可写。
 *
 * @author farm2-perf
 */
@Data
public class SharedViewDto {

    /*---------------- 任务/窗口上下文 ----------------*/

    private String etaskId;
    private String cycleId;
    private String sheetId;
    /** 被评人登录名（PERF_SHEET.OBJKEY 富化）：前端头部人物横幅取头像用，不参与任何写闸 */
    private String objkey;
    private String groupId;
    private String unitId;
    private String unitName;
    /** 任务态 1待评/2已交/4已关（3 跳过不属共评人工任务） */
    private String tstate;
    /** 单元窗口态 1待开/2已开/3已关 */
    private String wstate;
    private String submittime;
    /** 补评/返工特许标记（关窗后凭证交票） */
    private String reopenflag;
    /** 本组共评行任一定格（FROZEN=1）即为 true（末窗/强停/手动关闭） */
    private boolean frozen;
    /** 非待评态只读（N16：2/4 态历史只读回看），写闸由服务端兜底不仅靠本标记 */
    private boolean readonly;
    /**
     * 当前通道是否可增删动态行（N21：仅组内 SORTCODE 第一位单元为 true，第一单元多人都 true）。
     * 服务端按活表 perf_eunit 位次计算，不信任前端比对。
     */
    private boolean canManageDyn;

    /*---------------- 宇宙与只读展示槽 ----------------*/

    /**
     * 本通道填写宇宙：gitemId→可写 valuekey 集；字段整体 null=通道未配=全可评；
     * 空集值=该挂接只读。
     */
    private Map<String, Set<String>> universe;
    /** 只读展示槽（SHOWVALUEJSON 解析）：gitemId→只读 valuekey 集，null/空=无展示槽 */
    private Map<String, Set<String>> showValues;

    /*---------------- 共填当前值 ----------------*/

    /** 按指标项分组的共评行（静态指标一行 NONE，动态指标每行动态行一条） */
    private List<ItemView> items;
    /** 动态行注册表（perf_dynitem 组级共享正式行，全通道可见） */
    private List<DynRowView> dynRows;

    /** 一个指标项的共评行集合 */
    @Data
    public static class ItemView {
        private String gitemId;
        private String indkey;
        private List<RowView> rows;
    }

    /** 单条共评行：业务键 (sheet,group,indkey,dynId) */
    @Data
    public static class RowView {
        /** 共评行 ID（刀4 附件注册锚用） */
        private String id;
        /** 静态=NONE，动态=perf_dynitem.ID */
        private String dynId;
        /** valuekey→当前值（数字 BigDecimal/选项/文本/日期；附件槽=文件 ID 字符串数组） */
        private Map<String, Object> values;
        /** 1=该行定格，0=在填 */
        private String frozen;
        /** 值槽级最后修改痕迹：valuekey→ModMark；无修改记录的槽不出键 */
        private Map<String, ModMark> mod;
        /**
         * 附件回显：valuekey→文件元数据清单（只回已注册的持久文件，顺序=保存顺序）；
         * 无附件的行为 null。下载走通用 GET /api/files/download/{id}（免登录，随机 ID 不可猜）。
         */
        private Map<String, List<AttachmentView>> fileMetas;
    }

    /** MODJSON 单条痕迹：最后修改通道/人/时间 */
    @Data
    public static class ModMark {
        private String unitId;
        private String loginname;
        private String name;
        /** yyyyMMddHHmmss */
        private String time;
        /**
         * F7-S4 槽级来源：manual 人工（含历史无此字段的旧痕迹，读取侧兜底视同人工）/ system 系统提取。
         */
        private String source;
        /** 系统槽的来源数据池行 ID（仅 source=system 有值） */
        private java.util.List<String> srcIds;
    }

    /** 动态行注册表视图 */
    @Data
    public static class DynRowView {
        private String id;
        private String indkey;
        private Integer sortcode;
        /** 共评模式行注册表不存业务值（恒空），保留字段与环评 DynRow 同形 */
        private String valuesjson;
    }
}
