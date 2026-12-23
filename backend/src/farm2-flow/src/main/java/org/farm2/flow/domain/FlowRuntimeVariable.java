package org.farm2.flow.domain;

import lombok.Data;

/**
 * 上下文变量（运行时 EAV；唯一键 INSTANCEID+VKEY，同键覆盖）
 * 对应表 flow_variable。
 *
 * @author SPL
 */
@Data
public class FlowRuntimeVariable {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1有效、9删除 */
    private String state;
    private String note;
    /** 所属流程实例 flow_instance.ID */
    private String instanceid;
    /** 变量键：表单key.字段key / node.节点id.result / sys.* */
    private String vkey;
    /** S字符串、N数字、B布尔（明细行数组用 S 存 JSON 文本） */
    private String vtype;
    /** 变量值 */
    private String vvalue;
}
