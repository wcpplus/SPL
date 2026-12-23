package org.farm2.aiflow.app.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 同步执行结果（工作流 AI 节点等程序式调用消费）。
 *
 * <p>app（智能应用）与 chat（直接调模型）两种形态返回同一结构，
 * 供调用方做结果提取与执行快照。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiAppRunResult {
    /** 最终文本（智能应用取 MSG_BACK_MSG 槽位；chat 为模型完整返回）；可空 */
    private String text;
    /** 最后一次模型调用实际发出的输入（系统提示+用户提示）；可空 */
    private String modelInput;
    /** 最后一次模型调用的原始输出；可空 */
    private String modelOutput;
    /** 本次执行总耗时（毫秒） */
    private long costMs;
}
