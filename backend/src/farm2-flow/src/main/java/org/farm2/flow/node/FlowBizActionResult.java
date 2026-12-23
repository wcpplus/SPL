package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.Map;

/**
 * 业务动作执行结果。
 *
 * <p>失败语义由 {@link FlowBizActionHandler#execute} 抛异常表达；正常返回即成功。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowBizActionResult {
    /** 是否成功（正常返回恒为 true） */
    private boolean success;
    /** 结果备注（写动作留痕 comment） */
    private String message;
    /** 回写流程上下文的变量（upsert flow_variable，供后续节点/条件引用；无则空 Map） */
    private Map<String, Object> contextUpdates;

    /** 成功、无上下文回写 */
    public static FlowBizActionResult ok(String message) {
        return new FlowBizActionResult(true, message, Map.of());
    }

    /** 成功、带回写变量 */
    public static FlowBizActionResult ok(String message, Map<String, Object> contextUpdates) {
        return new FlowBizActionResult(true, message,
                contextUpdates == null ? Map.of() : contextUpdates);
    }
}
