package org.farm2.perf.engine.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 一张已提交评价票（P3 §2.1）：某评价人对某人在某单元上的全部指标录入。
 * 静态指标行恒为 rows 单元素 dynId="NONE"；动态指标行 dynId 非 NONE。
 *
 * @author farm2-perf
 */
@Data
public class Vote {
    private String groupId;
    private String unitId;
    /**评价人标识（匿名单元为空）；R26 起随票带入树形明细展示用，不参与算分 */
    private String raterKey;
    /** 票内各指标录入；只含该单元可评宇宙（ratablejson 合并后）内的指标 */
    private List<ItemVote> items;

    @Data
    public static class ItemVote {
        private String indkey;
        private String gitemId;
        /** 指标原始录入行（静态=单元素 NONE） */
        private List<RowValue> rows;
        /**
         * 多源回显行（P4-echo）：源单元 UNITKEY→源票同指标行（按行序号对齐，非 DYNID——
         * 跨单元 dynitem 独立、行 ID 互不相同）。
         * 行模板 {echo.单元key.x}/{echo.单元key.rows.x.fn}；单源时简写 {echo.x}。
         * 由 TicketNormalizer 按 SHOWUNITS/SHOWVALUEJSON 装配；引擎测试可手工注入。
         */
        private java.util.Map<String, List<RowValue>> echoRowsByUnit;
    }

    /** 一行原始值：valuekey→录入值（数字 BigDecimal；选项 opt_value 字符串；其他类型不进算分） */
    @Data
    public static class RowValue {
        /** NONE=静态指标行；其他=动态行 ID */
        private String dynId;
        private java.util.Map<String, Object> values;

        public BigDecimal num(String valuekey) {
            Object v = values == null ? null : values.get(valuekey);
            if (v == null) {
                return null;
            }
            if (v instanceof BigDecimal bd) {
                return bd;
            }
            if (v instanceof Number n) {
                return new BigDecimal(n.toString());
            }
            try {
                return new BigDecimal(v.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }

        public String opt(String valuekey) {
            Object v = values == null ? null : values.get(valuekey);
            return v == null ? null : v.toString();
        }
    }
}
