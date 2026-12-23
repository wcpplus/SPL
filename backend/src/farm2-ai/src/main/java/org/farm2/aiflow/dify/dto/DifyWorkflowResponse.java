package org.farm2.aiflow.dify.dto;

import lombok.Data;

import java.util.Map;

/**
 * Dify Workflow blocking 响应 DTO。
 * <p>
 * 对应 {@code POST /workflows/run} 的成功响应结构，示例见设计文档 §12.2。
 * <p>用 Fastjson2 反序列化时忽略未知字段，Dify 后续新增字段不影响本类。
 */
@Data
public class DifyWorkflowResponse {

    /** Workflow 运行实例 ID */
    private String workflow_run_id;

    /** 任务 ID */
    private String task_id;

    /** 主数据体（状态、outputs、错误信息、token/耗时统计等） */
    private Data data;

    @lombok.Data
    public static class Data {
        /** Workflow 运行实例 ID（与外层 workflow_run_id 一致） */
        private String id;
        /** Workflow 模板 ID */
        private String workflow_id;
        /**
         * 执行状态：{@code succeeded} / {@code failed} / {@code stopped} 等。
         * 节点只把 {@code succeeded} 视为成功，其余抛异常并携带 {@link #error}。
         */
        private String status;
        /** 输出内容对象（结构由 Dify Workflow 端配置决定） */
        private Map<String, Object> outputs;
        /** 失败原因，{@code status != succeeded} 时非空 */
        private String error;
        /** 执行耗时（秒） */
        private Double elapsed_time;
        /** 累计 token 数 */
        private Long total_tokens;
        /** 累计步骤数 */
        private Integer total_steps;
        private Long created_at;
        private Long finished_at;
    }
}
