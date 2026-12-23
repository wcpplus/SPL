package org.farm2.perf.engine.model.grade;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 分档树分支（规则节点 children 的一项）。按所属规则三带一：
 * score 带 range〔lo/hi，null 端=无界，[lo,hi) 左闭右开〕；rank 带 slot（可再带 qualExpr）；
 * condition 带 expr。node=分支内容：定档叶或嵌套规则（必有）。
 *
 * @author farm2-perf
 */
@Data
public class GradeBranch {
    /** score：区间下限（含），null=-∞ */
    private BigDecimal lo;
    /** score：区间上限（不含），null=+∞ */
    private BigDecimal hi;
    /** rank：名额 */
    private GradeSlot slot;
    /** condition：首匹配条件（Aviator 译文由引擎执行期编译） */
    private String expr;
    /** rank 名额资格（可选）：不满足者跳过本名额向下流 */
    private String qualExpr;
    /** 分支内容：定档叶或嵌套规则 */
    private GradeNode node;
}
