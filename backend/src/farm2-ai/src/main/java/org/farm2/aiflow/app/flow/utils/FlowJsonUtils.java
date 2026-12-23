package org.farm2.aiflow.app.flow.utils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.flow.model.GraphData;

@Slf4j
public class FlowJsonUtils {

    /** 共享 ObjectMapper（线程安全，构建成本高，禁止每次解析新建） */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * 将给定的 JSON 字符串解析为 {@link GraphData} 对象。
     *
     * <p>该方法会进行以下安全处理：
     * <ul>
     *   <li>检查输入是否为 null 或仅包含空白字符</li>
     *   <li>记录原始输入（脱敏前）用于调试（注意：生产环境应避免记录敏感数据）</li>
     *   <li>在解析失败时提供清晰的错误上下文</li>
     * </ul>
     *
     * @param flowJson 流程定义的 JSON 字符串，不能为空或空白
     * @return 解析后的 {@link GraphData} 实例
     * @throws IllegalArgumentException 如果输入为 null 或空白
     * @throws RuntimeException         如果 JSON 格式无效或无法映射到 {@link GraphData}
     */
    public static GraphData getGraphData(String flowJson) {
        // 1. 参数校验：防止空输入
        if (flowJson == null || flowJson.trim().isEmpty()) {
            String errorMsg = "输入的 JSON 字符串为空或仅包含空白字符。（确认流程是否已经保存或添加）";
            log.warn(errorMsg);
            throw new IllegalArgumentException(errorMsg);
        }

        // 可选：在 DEBUG 模式下记录完整输入（注意：生产环境避免记录敏感数据）
        if (log.isDebugEnabled()) {
            log.debug("正在解析流程 JSON：{}", flowJson);
        }

        try {
            return OBJECT_MAPPER.readValue(flowJson, GraphData.class);
        } catch (JsonProcessingException e) {
            // 构造友好的错误提示，包含输入长度和内容预览（最多前100字符）
            String preview = flowJson.length() > 100
                    ? flowJson.substring(0, 100) + "..."
                    : flowJson;
            String errorMsg = String.format(
                    "解析流程 JSON 失败。输入长度：%d，内容预览：%s",
                    flowJson.length(),
                    preview
            );
            log.error(errorMsg, e);

            // 抛出运行时异常，携带原始异常作为 cause，便于排查
            throw new RuntimeException("流程 JSON 格式无效：" + e.getMessage(), e);
        }
    }
}
