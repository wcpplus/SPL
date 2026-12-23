package org.farm2.flow.node;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 业务动作输出（返回值）声明：动作自描述成功执行后会回写哪些流程上下文变量。
 *
 * <p>用途：
 * <ul>
 *   <li>配置 UI 提示下游可引用的变量；</li>
 *   <li>试运行"模拟业务动作"时据此预填输出 key/值，无需手敲 key。</li>
 * </ul>
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class FlowBizActionOutput {
    /** 输出变量 key（回写 flow_variable 的 vkey；全局同一扁平池，建议以 actionKey 为命名空间，如 HR_TRANSFER.newPositionId） */
    private String name;
    /** 值类型 S文本/N数字/B布尔/U用户(登录名)/P岗位(编码)，口径见 FlowVariableType */
    private String vtype;
    /** 说明（配置/试运行 UI 提示） */
    private String note;
}
