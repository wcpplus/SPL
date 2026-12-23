package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 变量树聚合请求（POST /api/flownode/loadAllVars）
 * 画布实时模式：以前端内存中的当前图为输入聚合变量，保证变量树与画布一致
 * （节点参数弹窗确定即可见，不依赖保存草稿落库）
 *
 * @author SPL
 */
@Data
public class FlowVarTreeDto {
    /** 流程定义 ID（权限与审计口径，与 GET 一致） */
    private String defineid;
    /** 画布当前节点清单（含标题与 PARAS，均为内存最新值） */
    private List<Node> nodes;

    @Data
    public static class Node {
        /** 图内节点 ID（vue-flow node id） */
        private String nodeid;
        /** 节点类型（START/USER_FORM/AI_NODE/BIZ_ACTION/TIMER/END） */
        private String nodetype;
        /** 节点标题（变量树分组名；空则回退 nodeid） */
        private String title;
        /** 节点业务参数 JSON 字符串（绑表单/办理按钮/字段绑定等） */
        private String paras;
    }
}
