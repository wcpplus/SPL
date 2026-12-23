package org.farm2.flow.engine;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Map;

/**
 * AI 输出提取结果（B.3）。
 *
 * <p>{@code values} 的 key 为输出名（TEXT outputs 的 name / JSON 模板的 key，均为一层），
 * 调用方（FlowEngine）负责加前缀 {@code ai.<节点id>.} 后回写上下文。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class AiExtractResult {
    /** 输出名 → 已按声明 vtype 转换的值 */
    private Map<String, Object> values;
    /** JSON 实际解析成功的修复阶梯级别（1~6）；TEXT 模式=0 */
    private int recoveredLevel;
}
