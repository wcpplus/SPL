package org.farm2.perf.dto.sheet;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 花名册系数批量调整（P4-F1-5）：行内单条=items 一元素；批量=多行同批。
 * 系数仅本期有效并逐行记审计；重算接线归 F3（当前零 score）。
 *
 * @author farm2-perf
 */
@Data
public class PerfSheetCoefDto {

    private String cycleid;
    private List<CoefItem> items;

    @Data
    public static class CoefItem {
        private String sheetid;
        /** 非负，≤99999.9999，4 位小数 */
        private BigDecimal coef;
    }
}
