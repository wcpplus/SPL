package org.farm2.perf.engine.model;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 原始评价票（装配器输入边界）：接近未来 perf_score 行的形状。
 * TicketNormalizer 按单元可评宇宙（ratablejson）规范化为 {@link Vote}。
 * perf_tdata_group.DATAJSON（F6a 测试数据）与 P4 perf_score/etask 解析共用本模型，
 * 禁止做成两套解析（P3 纪律）。
 *
 * @author farm2-perf
 */
@Data
public class RawTicket {
    private String groupId;
    private String unitId;
    /** 评价人登录名（诊断/匿名化用；引擎不按此聚合） */
    private String raterKey;
    private List<RawItem> items;

    @Data
    public static class RawItem {
        private String gitemId;
        private String indkey;
        /** 静态指标=单元素 dynId NONE；动态指标多行 */
        private List<RawRow> rows;
        /**
         * 多源回显行（P4-echo）：源单元 UNITKEY → 该源票同指标行（按行序号对齐，非 DYNID——
         * 跨单元 dynitem 独立、行 ID 互不相同）。
         * 行模板 {echo.单元key.x}/{echo.单元key.rows.x.fn}；单源时可用简写 {echo.x}。
         * 由 TicketNormalizer 按 Scheme 单元 SHOWUNITS/SHOWVALUEJSON 自动装配，不参与本票宇宙过滤。
         */
        private Map<String, List<RawRow>> echoRowsByUnit;
    }

    @Data
    public static class RawRow {
        /** NONE=静态行；其他=动态行 ID */
        private String dynId;
        /** valuekey→原始录入（数字 BigDecimal；选项 opt_value 字符串） */
        private Map<String, Object> values;
    }
}
