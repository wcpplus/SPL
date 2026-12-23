package org.farm2.perf.dto.tdata;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * F7-S4 试算模拟取数结果（不落库）：按 EVALREF 挂接顺序回传每个挂接的折叠结局，
 * 供测试抽屉渲染已采/默认值/缺采三态与槽值。
 *
 * @author farm2-perf
 */
@Data
public class PerfTdataExtractResult {

    /** 提取单元 ID */
    private String unitId;

    /** 整单元是否 skip（零行+跳过策略；共评 7 型定义层已禁，环评试算可能出现） */
    private boolean skipped;

    /** 本次取数主体（试算花名册 objkey；回显确认用） */
    private String objkey;
    /** 本次实际查询区间（yyyyMMdd，回显确认用） */
    private String beginDate;
    private String endDate;

    /** 逐挂接结局（保序） */
    private List<Item> items = new ArrayList<>();

    /** 单个挂接的取数结局 */
    @Data
    public static class Item {
        private String gitemId;
        private String indkey;
        /** collected=有折叠值；blocked=零行 block 整挂接缺采 */
        private String state;
        /** valuekey → 槽结果（blocked 时为空，缺采槽由前端按 EVALREF 接管集补显） */
        private Map<String, Slot> slots = new LinkedHashMap<>();
        /** valuekey → 取数诊断（collected/blocked 都回填，定位取不到数的原因） */
        private Map<String, SlotDiag> diagnostics = new LinkedHashMap<>();
    }

    /** 单槽折叠值 */
    @Data
    public static class Slot {
        /** 数字=BigDecimal 序列化值；选项=选项值字符串 */
        private Object value;
        /** 参与折叠的池行数（默认值槽为 0） */
        private int srcCount;
        /** 是否默认值（零行 defval 策略） */
        private boolean defaultValue;
    }

    /** 取数诊断：取不到数时据此定位（注册行/主体/聚合/池行数/零行策略） */
    @Data
    public static class SlotDiag {
        /** 命中的启用注册行名称（同坐标多注册行合并时多个） */
        private List<String> regNames = new ArrayList<>();
        /** 注册行 regKey（数据注册页可检索） */
        private List<String> regKeys = new ArrayList<>();
        /** 主体类型人话（人/机构/公司） */
        private List<String> subjectTypes = new ArrayList<>();
        /** 实际查询主体键（与 subjectTypes 一一对应：人=登录名、公司=NONE、机构=试算无机构上下文提示） */
        private List<String> subjectKeys = new ArrayList<>();
        /** 聚合方式码（sum/last/…，与 EVALREF 一致） */
        private String aggr;
        /** 零行策略码（block/defval/skip） */
        private String missing;
        /** 区间内匹配到的有效池行数（0 即取不到数的直接原因） */
        private int poolRowCount;
    }
}
