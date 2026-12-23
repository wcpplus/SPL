package org.farm2.perf.engine.model.grade;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 排序归类的名额（rank 分支携带）。
 * <ul>
 *   <li>ratio：比例上限，maxRatio=字面量；</li>
 *   <li>last：末位 n 名（倒序取，同分全降，至多 1 个，排在 ratio 名额之后）；</li>
 *   <li>rest：兜底（0/1 个，有则必须末位）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Data
public class GradeSlot {
    /** ratio/last/rest */
    private String type;
    /** ratio 字面量比例 (0,1] */
    private BigDecimal maxRatio;
    /** last：末位名额 */
    private Integer n;
}
