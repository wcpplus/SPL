package org.farm2.perf.dto;

import lombok.Data;

/**
 * 表达式试编译请求（设计期公式编辑器"校验"按钮，2026-11-27）。
 *
 * <p>纯静态校验：后端只编译不执行，不碰业务数据。
 * <ul>
 *   <li>scope=ENTER：分档树条件/名额资格，无项目结构上下文，groupId 不传；</li>
 *   <li>scope=CHILD/ITEM：组公式（下级汇总/票内汇总），必须传 groupId——
 *       后端按组查库装配 PerfFormulaUtils.Ctx（直接下级/挂接指标/参数声明/纯收集组），
 *       与保存闸同一把尺子。</li>
 *   <li>scope=SCORE：挂接覆盖公式（五段式坐标），必须传 groupId+indkey——
 *       后端按组查同组挂接装配值定义上下文，复用 checkGitemFormula（不含组内查环，
 *       环检测是全组维度，仍只在保存闸）。</li>
 *   <li>scope=ROW：动态行自定义聚合的行模板（{row}/{rows}/{echo} 方言），必须传
 *       groupId+indkey——后端按指标鲜活值定义复用保存闸同源 checkRowExpr
 *       （结构静态闸+Aviator 真编译），expr 放 tpl 原文（不含 aggrfunc JSON 壳）。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Data
public class PerfExprCheckDto {

    /**待校验表达式原文*/
    private String expr;

    /**作用域：ENTER=分档树条件/名额资格；CHILD=组下级汇总；ITEM=票内指标汇总；SCORE=挂接覆盖公式；ROW=动态行行模板*/
    private String scope;

    /**组 ID（CHILD/ITEM/SCORE/ROW 必填：上下文锚点；ENTER 忽略）*/
    private String groupId;

    /**指标标识（SCORE/ROW 必填：当前编辑挂接的 INDKEY，本指标值存在性判定锚）*/
    private String indkey;
}
