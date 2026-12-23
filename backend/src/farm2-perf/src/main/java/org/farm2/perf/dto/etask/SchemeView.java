package org.farm2.perf.dto.etask;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 评分窗方案定义视图（GET /api/perfetask/{id}/scheme 响应，F3-2a M2，D-39）。
 *
 * <p>语义权威=周期冻结快照（CycleSchemeAssembler 产物，与提交校验/重算同源）；
 * tipHtml/inputtip/validlen 三类展示件由服务端 join 活表 perf_indicator/perf_ivalue 补出，
 * 活表中期变更只影响展示不影响校验。<b>isrequired 不下发</b>：红星统一按服务端口径
 * （可评宇宙内全部非佐证值 assist=false 即必填，TicketValueValidator 同源）渲染。
 *
 * <p>作用域限任务所在评价组：gitems 只含本组挂接，SHOWUNITS 只认同组前排单元，
 * 组外数据员工不可见。Scheme 便捷索引 Map 禁止整体序列化，本类为唯一出库形状。
 *
 * @author farm2-perf
 */
@Data
public class SchemeView {

    /*---------------- 任务上下文 ----------------*/

    private String etaskId;
    private String cycleId;
    /** 绩效方案名（PERF_PROJECT.NAME 富化；项目软删/快照缺项目时出库 null，前端兜底"—"） */
    private String projectName;
    private String sheetId;
    private String groupId;
    private String unitId;
    private String unitName;
    /** 1匿名/0实名（与 TicketView.anonymous 同源 etask.ANONYMOUS） */
    private String anonymous;

    /*---------------- 当前单元配置（快照权威） ----------------*/

    private UnitConf unit;

    /*---------------- 本组挂接指标定义（快照+活表展示件） ----------------*/

    private List<GitemView> gitems;

    /*---------------- 前排回显（只读，无任何评价人身份字段） ----------------*/

    private List<EchoUnit> echoUnits;

    /** 当前评分单元配置 */
    @Data
    public static class UnitConf {
        /** 评价人解析型 1本人~7数据提取 */
        private String evaltype;
        /** 有效票下限（仅 6 型有值，null=不限） */
        private Integer minrater;
        /** 锁行：动态指标禁增删行，仅在回显源行上操作 */
        private boolean showRowLock;
        /** 只读回显源单元 UNITKEY 列表（同组前排，快照顺序） */
        private List<String> showUnits;
        /** 回显字段：gitemId → 允许回显的 valuekey 集 */
        private Map<String, List<String>> showValues;
        /**
         * 可评宇宙三态（RATABLEJSON 解析态，前端免解析）：
         * 整体 null=该单元无 RATABLEJSON，全部 gitem 全值可评；
         * 内层缺 gitemId 键=该挂接全值可评；键对应空数组=只看不填；非空数组=白名单。
         */
        private Map<String, List<String>> universe;
    }

    /** 挂接指标定义视图 */
    @Data
    public static class GitemView {
        private String gitemId;
        private String indid;
        private String indkey;
        private String indname;
        /** 指标说明富文本（活表 perf_indicator.CONTENT 补展示，D-39） */
        private String tipHtml;
        /** 1=动态加行 */
        private String dynamicadd;
        private Integer sortcode;
        private BigDecimal weight;
        /** 值定义（快照 9 字段面 + 活表 inputtip/validlen/exnames 三展示件；无 isrequired） */
        private List<ValueView> values;
    }

    /** 指标值定义视图 */
    @Data
    public static class ValueView {
        private String valuekey;
        private String name;
        /** 3 数字 / 11 选项单选 / 1 文本 / 2 长文本 / 4 日期 / 7 附件 */
        private String valuetype;
        /** R27 佐证值：录入留痕不参与得分；服务端必填口径=宇宙内 assist=false 即必填 */
        private boolean assist;
        private BigDecimal minval;
        private BigDecimal maxval;
        private Integer scale;
        private String unit;
        private List<OptionView> options;
        /** 填写提示（活表 perf_ivalue.INPUTTIP 补展示，D-39） */
        private String inputtip;
        /** 文本族最大长度（活表 perf_ivalue.VALIDLEN 补展示，D-39；null=不限） */
        private Integer validlen;
        /** 附件型（7）扩展名白名单（活表 perf_ivalue.EXNAMES 逗号分隔，空=跟随系统全局白名单，F3-3） */
        private String exnames;
    }

    @Data
    public static class OptionView {
        private String label;
        private String value;
        private BigDecimal score;
    }

    /** 前排回显源单元（窗口态支撑护栏"源窗已关"第二态文案） */
    @Data
    public static class EchoUnit {
        private String unitId;
        private String unitName;
        /** F6-5：源单元评价人型（7=数据提取，前端回显来源标"系统采集"；人工型为 1~6/null） */
        private String evaltype;
        /** 源单元窗口态 1待开/2已开/3已关（无窗口行为 null；7 型无窗口恒 null） */
        private String wstate;
        /** 该源单元已交票（同单元多评价人多张，守 CTIME,ID 序；前端取首张与引擎 putIfAbsent 同口径） */
        private List<EchoTicket> tickets;
    }

    /** 一张已交源票的回显内容（不含任何评价人身份字段，匿名/实名同形） */
    @Data
    public static class EchoTicket {
        private List<EchoItem> items;
    }

    @Data
    public static class EchoItem {
        private String gitemId;
        private String indkey;
        /** 票行：静态 DYNID=NONE，动态=perf_dynitem.ID；跨单元回显前端按行序号对齐（各单元 dynitem 独立、ID 不同），dynId 仅作本票行身份 */
        private List<EchoRow> rows;
    }

    @Data
    public static class EchoRow {
        private String dynId;
        /** 仅含当前单元 SHOWVALUES 允许的 valuekey（全类型；数字 BigDecimal） */
        private Map<String, Object> values;
        /**
         * 附件型值槽（valuetype=7）回显元数据：valuekey→文件清单（仅已注册的 STATE=1 持久文件，
         * 顺序跟随 values 内附件 ID 数组；无附件的票行/值槽、不在 SHOWVALUES 白名单的值槽不出键，
         * 复用 AttachmentView 同字段面，与 TicketView.Row.fileMetas 同构）。
         */
        private Map<String, List<AttachmentView>> fileMetas;
    }
}
