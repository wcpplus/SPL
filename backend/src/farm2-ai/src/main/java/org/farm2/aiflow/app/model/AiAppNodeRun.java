package org.farm2.aiflow.app.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 单次节点执行记录（流程测试-执行轨迹）
 * 仅调试模式（logLevel非None）采集，存于运行上下文，随上下文在内存中保留约2小时
 */
@Data
public class AiAppNodeRun {
    /**
     * 执行状态
     */
    public enum Status {
        RUNNING, SUCCESS, ERROR
    }

    /**
     * 执行序号（同一节点循环执行时区分，前端时间线以此作key，不能用nodeId）
     */
    private int seq;
    /**
     * 节点ID（与flowjson的node.id一致，画布高亮靠它）
     */
    private String nodeId;
    /**
     * 节点标题
     */
    private String title;
    /**
     * 节点组件类型（ModelKey，如APPCOM-SEARCH-CHUNK）
     */
    private String nodeType;
    /**
     * 开始时间戳（毫秒）
     */
    private long startMs;
    /**
     * 执行耗时（毫秒）
     */
    private long costMs;
    /**
     * 执行状态
     */
    private Status status = Status.RUNNING;
    /**
     * 组件上报的一句话摘要（如"召回5条切片"，可空）
     */
    private String summary;
    /**
     * 实际给到模型的输入（系统提示+用户提示，LLM类节点上报，可空）
     */
    private String modelInput;
    /**
     * 模型的实际输出（LLM类节点上报，可空）
     */
    private String modelOutput;
    /**
     * 召回切片明细（检索类节点上报，可空）。元素为 SkcChunkIndexDoc 的 Map 形态
     * （id/title/text/model/typeTitles/tagTitles/etime 等）。索引引擎不返回相似度得分，故无 score。
     */
    private List<Map<String, Object>> recallDocs;
    /**
     * 节点入参快照
     */
    private Map<String, Object> inputParams;
    /**
     * 本节点执行期间的日志（与FarmRamLogs同字符串引用）
     */
    private List<String> logs = new ArrayList<>();
}
