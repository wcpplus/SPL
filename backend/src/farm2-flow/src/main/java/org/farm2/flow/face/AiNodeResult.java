package org.farm2.flow.face;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 节点同步执行结果（flow 侧 DTO）。
 *
 * <p>与 AI 模块的执行结果同构但定义在 flow，使 farm2-flow 对 farm2-ai
 * 保持编译期零依赖（经 {@link AiAppRunFace} 倒置）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiNodeResult {
    /** 最终文本（预期 JSON 或纯文本）；可空 */
    private String text;
    /** 实际发出的模型输入（系统提示+用户提示）；可空 */
    private String modelInput;
    /** 模型原始输出；可空 */
    private String modelOutput;
    /** 执行总耗时（毫秒） */
    private long costMs;
}
