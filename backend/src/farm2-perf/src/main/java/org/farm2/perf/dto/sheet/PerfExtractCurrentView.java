package org.farm2.perf.dto.sheet;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * F7-S4-6 「立即取数」弹窗当前值预览视图：列定义（单元接管槽）+ 按考核表稀疏回传的槽痕迹。
 *
 * <p>数据源=perf_shared_score 的 VALUESJSON + MODJSON 槽级 mark，四态口径与进度看板
 * {@code buildSharedExtractRow} 同尺：system+srcIds 非空=collected、system+空=defval、
 * manual（含历史无 source 痕迹）=manual；无 mark 的槽不出项，前端按缺采兜底渲染。
 *
 * @author farm2-perf
 */
@Data
public class PerfExtractCurrentView {

    /** 提取单元 ID */
    private String unitId;

    /** 提取单元名称（表头回显） */
    private String unitName;

    /** 动态列定义（按挂接→值槽顺序，保序） */
    private List<SlotMeta> slots = new ArrayList<>();

    /** 逐考核表当前值（稀疏：仅有痕迹的考核表才出项） */
    private List<SheetCurrent> sheets = new ArrayList<>();

    /** 单个接管槽的列元数据（指标名/值名/类型/选项，前端据此格式化原值） */
    @Data
    public static class SlotMeta {
        private String gitemId;
        private String indkey;
        private String indname;
        private String valuekey;
        private String valuename;
        /** 3 数字 / 11 选项单选 / 1 文本 / 2 长文本 / 4 日期 */
        private String valuetype;
        /** 数字型计量单位（可空） */
        private String unit;
        /** 选项型清单（其他型空表） */
        private List<OptionMeta> options = new ArrayList<>();
    }

    /** 选项型值槽的选项标签 */
    @Data
    public static class OptionMeta {
        private String label;
        private String value;
    }

    /** 单张考核表（一个被评人）的当前槽痕迹集合 */
    @Data
    public static class SheetCurrent {
        private String sheetId;
        private List<SlotMark> marks = new ArrayList<>();
    }

    /** 单槽当前状态（无 mark=缺采，不出本对象） */
    @Data
    public static class SlotMark {
        private String gitemId;
        private String valuekey;
        /** collected=系统已采（srcIds 非空）/ defval=系统默认值 / manual=人工修正或救场 */
        private String state;
        /** VALUESJSON 内原始值（数字为数值形、选项为选项值字符串） */
        private Object value;
        /** 来源池行数（manual 槽为 0） */
        private int srcCount;
        /** 痕迹时间 yyyyMMddHHmmss */
        private String time;
        /** 最后修改人登录名（系统槽为 NONE） */
        private String loginname;
        /** 最后修改人姓名（系统槽为"系统采集"） */
        private String name;
    }
}
