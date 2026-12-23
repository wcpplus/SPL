package org.farm2.flow.engine;

import lombok.Data;

import java.util.Map;

/**
 * 试运行业务动作决策（当前测试人对暂停节点的指示）。
 *
 * <p>三种结果：
 * <ul>
 *   <li>{@link #OUTCOME_SUCCESS}：模拟成功，按 {@link #rawOutputs} 回写上下文，再正常选路；</li>
 *   <li>{@link #OUTCOME_FAIL}：模拟失败，写 lastError 并走失败分支（无失败边置异常）；</li>
 *   <li>{@link #OUTCOME_PASS}：直接通过，不回写（原干跑语义）。</li>
 * </ul>
 *
 * @author SPL
 */
@Data
public class TestActionDecision {
    /** 模拟成功 */
    public static final String OUTCOME_SUCCESS = "SUCCESS";
    /** 模拟失败 */
    public static final String OUTCOME_FAIL = "FAIL";
    /** 直接通过 */
    public static final String OUTCOME_PASS = "PASS";

    /** 处理结果 SUCCESS / FAIL / PASS */
    private String outcome;
    /** SUCCESS 时回写的原始输出（key→字符串值；引擎按输出声明 vtype 转换，空串=不赋值） */
    private Map<String, String> rawOutputs;
    /** SUCCESS 留痕备注（可空） */
    private String message;
    /** FAIL 时失败原因（写入 sys.lastError） */
    private String errorReason;
}
