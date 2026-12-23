package org.farm2.flow.dto;

import lombok.Data;

import java.util.Map;

/**
 * 试运行·业务动作决策请求（POST api/flowstart/test/action-decision）。
 *
 * <p>前端对暂停节点的指示：
 * <ul>
 *   <li>SUCCESS：outputs 为 输出key→输入值（按声明 vtype 转换）；</li>
 *   <li>FAIL：errorReason 为失败原因；</li>
 *   <li>PASS：无附加字段。</li>
 * </ul>
 *
 * @author SPL
 */
@Data
public class TestActionDecisionDto {
    /** 试运行实例 ID */
    private String instanceId;
    /** 决策所在支路节点 ID（v0.10.0；并行时实例游标停在 fork，必须显式传入以反查支路） */
    private String nodeid;
    /** 处理结果 SUCCESS / FAIL / PASS */
    private String outcome;
    /** SUCCESS：输出变量值（key→原始字符串值，后端按声明 vtype 转换） */
    private Map<String, String> outputs;
    /** SUCCESS：留痕备注（可空） */
    private String message;
    /** FAIL：失败原因 */
    private String errorReason;
}
