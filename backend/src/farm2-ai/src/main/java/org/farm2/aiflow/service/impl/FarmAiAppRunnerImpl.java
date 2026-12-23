package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.flow.utils.FlowGraphUtils;
import org.farm2.aiflow.app.flow.utils.FlowJsonUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppNodeRun;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.AiAppRunResult;
import org.farm2.aiflow.app.model.SkcChunkIndexDoc;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppComponentServiceInter;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.aiflow.service.AiflowChunkInfoServiceInter;
import org.farm2.aiflow.service.FarmAiAppRunnerInter;
import com.farm2.llm.client.exceptions.CancelledException;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.AiMaterialModel;
import org.farm2.llm.material.AiMaterial;
import org.farm2.aiflow.app.face.KnowAiContentFace;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.Farm2HtmlUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

@Service
@Slf4j
public class FarmAiAppRunnerImpl implements FarmAiAppRunnerInter {
    @Autowired
    private AiflowAppComponentServiceInter aiflowAppComponentServiceImpl;
    @Autowired
    private AiflowAppServiceInter aiflowAppServiceImpl;
    @Autowired
    private AiflowChunkInfoServiceInter aiflowChunkInfoServiceImpl;
    @Autowired
    private KnowAiContentFace knowAiContentFace;
    /**
     * AI 节点同步执行专用线程池（独立于 SSE 对话池；超时后在该池对侧取消模型生成）
     */
    @Autowired
    @Qualifier("aiNodeSyncExecutor")
    private ThreadPoolExecutor aiNodeSyncExecutor;

    /**
     * 单次运行允许的最大节点执行步数：超出按环路异常终止（防止有环流程图长时间占用运行线程）。
     * 线性流程的节点数远小于该值，正常流程不受影响。
     */
    private static final int MAX_FLOW_STEPS = 20;
    /**
     * 同一节点允许重复执行的最大次数：本引擎为线性推进模型，正常流程不会重复进入同一节点；
     * 允许少量重复（如人工设计的重试小环），超过即判定为环路并终止。
     */
    private static final int MAX_NODE_REVISITS = 4;

    @Override
    public void run(AiAppRunnerContext context) {
        AiflowApp app = aiflowAppServiceImpl.getAppByKey(context.getAiFlowAppKey());
        GraphData graph = FlowJsonUtils.getGraphData(app.getFlowjson());
        Node node = FlowGraphUtils.getStartNode(graph);
        // 环路检测：按 nodeId 计数（总步数兜底见 MAX_FLOW_STEPS）
        Map<String, Integer> nodeVisits = new HashMap<>();
        int n = 0;
        while (node != null) {
            n++;
            if (n > MAX_FLOW_STEPS) {
                // 超出步数上限：大概率是环路图。明确告知并终止，而不是静默停止（旧行为会让用户困惑）
                String msg = "流程执行步数超过上限 " + MAX_FLOW_STEPS + "（疑似流程图存在环路），已终止";
                context.log("【流程终止】", msg, AiAppLogEnums.Error);
                context.sendToClientMsg(msg, AiAppMsgTypeEnum.SYS_MSG);
                break;
            }
            // 用户已停止/连接已断开：组件内部会把 CancelledException(extends CloseTalkException)
            // 吞掉并正常返回（避免在已断开的连接上继续发消息），因此必须在进入下一个节点前
            // 主动检查取消信号并退出，否则后续节点会继续执行（继续调模型/查库，浪费 token 与资源）。
            // 抛 CancelledException 由 controller 的 catch(CloseTalkException) 静默处理，
            // finally 中 context.close() 负责 complete emitter 与清理活动登记。
            if (context.getCancellationToken().isCancelled()) {
                throw new CancelledException("AI 生成已被用户停止");
            }
            /**
             * 获取下一个节点
             */
            node = FlowGraphUtils.getNextNode(node, graph, context);
            if (node == null) {
                break; // 到达终点（end 节点或无出边），流程正常结束
            }
            int visits = nodeVisits.merge(node.getId(), 1, Integer::sum);
            if (visits > MAX_NODE_REVISITS) {
                throw new IllegalStateException(
                        "检测到流程环路：节点[" + node.getData().getTitle() + "]被重复执行 " + visits + " 次，已终止");
            }
            Node finalNode = node;
            ComponentImpleDto matchedImpl = AppComponentUtils.getComponentImplDtos().stream()
                    .filter(config -> config.getModelKey().equals(finalNode.getData().getType()))
                    .findFirst()
                    .orElse(null);
            List<JsonParamFieldModel> fields = aiflowAppComponentServiceImpl.getParams(node.getData().getAppId());
            Map<String, Object> params = fields.stream()
                    .collect(Collectors.toMap(
                            JsonParamFieldModel::getKey,
                            JsonParamFieldModel::getDefaultValue
                    ));
            //执行轨迹：节点开始（须在"进入节点"日志前调用，该日志才会归入节点）。
            //轨迹始终采集（含正式问答，供事件日志回看历史调用）；SSE节点事件仅调试模式推送（sendTraceEvent内部自门控）
            context.nodeStart(node.getId(), node.getData().getTitle(), node.getData().getType(), n, params);
            context.sendTraceEvent("node", traceNodeEvent("node_start", context.getCurrentNodeRun()));
            context.log("【进入节点】", node.getData().getTitle(), AiAppLogEnums.Info);
            if (matchedImpl != null) {
                Date startTime = new Date();
                try {
                    matchedImpl.getImpl().run(params, context);
                } catch (CancelledException e) {
                    //用户取消：节点保持RUNNING，由前端以run级"已停止"状态覆盖展示
                    throw e;
                } catch (Exception e) {
                    long errorCost = new Date().getTime() - startTime.getTime();
                    AiAppNodeRun nodeRun = context.getCurrentNodeRun();
                    context.nodeEndError(errorCost, e.getMessage());
                    context.sendTraceEvent("node", traceNodeEvent("node_end", nodeRun));
                    throw e;
                }
                long costMs = new Date().getTime() - startTime.getTime();
                context.log("执行时间：", String.valueOf(costMs) + "毫秒", AiAppLogEnums.Info);
                AiAppNodeRun nodeRun = context.getCurrentNodeRun();
                context.nodeEndSuccess(costMs);
                context.sendTraceEvent("node", traceNodeEvent("node_end", nodeRun));
            } else {
                String errorMessage = "组件" + node.getData().getTitle() + "运行失败:无对应实现类";
                context.sendToClientMsg(errorMessage, AiAppMsgTypeEnum.SYS_MSG);
                context.log("AI处理异常", errorMessage + FarmJsons.toFormatJson(context), AiAppLogEnums.Error);
                AiAppNodeRun nodeRun = context.getCurrentNodeRun();
                context.nodeEndError(0, errorMessage);
                context.sendTraceEvent("node", traceNodeEvent("node_end", nodeRun));
                throw new RuntimeException(errorMessage);
            }
        }
        //流程测试-执行轨迹：流程结束（取消路径不发，由前端以run级"已停止"状态覆盖）
        if (context.isTraceEnabled()) {
            long totalCost = context.getNodeRuns().stream().mapToLong(AiAppNodeRun::getCostMs).sum();
            Map<String, Object> event = new HashMap<>();
            event.put("type", "flow_end");
            event.put("status", "SUCCESS");
            event.put("nodeCount", context.getNodeRuns().size());
            event.put("totalCostMs", totalCost);
            context.sendTraceEvent("node", event);
        }
    }

    @Override
    public AiAppRunResult runSync(String appKey, Map<String, String> slotInputs, long timeoutSeconds) {
        if (StringUtils.isBlank(appKey)) {
            throw new IllegalArgumentException("appKey 不能为空");
        }
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("timeoutSeconds 必须为正数");
        }
        //无头上下文：不建立 SSE；构造器会把上下文暂入待接入缓存，finally 中清除（避免残留）
        AiAppRunnerContext context = new AiAppRunnerContext(appKey);
        context.setHistoryMsgs(List.of());//空历史（hisMsgs 不能为 null，组件会读取其 size）
        context.setCurrentUser(FarmUserContextLoader.getCurrentUser());
        if (slotInputs != null) {
            slotInputs.forEach((slot, value) -> {
                if (StringUtils.isNotBlank(slot) && value != null) {
                    //key 必须是 AI 应用侧槽位枚举名（MSG_FROM_USER/BG_INFO_FROM_USER），非法名由 setParas 抛错
                    context.setParas(slot.trim(), value);
                }
            });
        }
        long startTime = System.currentTimeMillis();
        try {
            Future<?> future = aiNodeSyncExecutor.submit(() -> {
                //传递当前用户到执行线程（与 SSE 流的 controller 处理一致）
                FarmUserContextLoader.put(context.getCurrentUser());
                run(context);
            });
            try {
                future.get(timeoutSeconds, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                //整体超时：取消模型生成（关 HTTP、停 token），中断执行线程
                context.cancel();
                future.cancel(true);
                throw new RuntimeException("AI 应用调用超时：" + timeoutSeconds + " 秒");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                if (cause instanceof RuntimeException re) {
                    throw re;
                }
                throw new RuntimeException(cause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("AI 应用同步调用被中断", e);
            }
            return buildRunResult(context, System.currentTimeMillis() - startTime);
        } finally {
            FarmCaches.getInstance().removeCacheData(context.getId(), FarmCacheKeys.AI_APP_CONTEXT);
        }
    }

    /**
     * 装配同步结果：文本取 MSG_BACK_MSG 槽位；模型 IO 取最后一个有输出的 LLM 节点轨迹。
     */
    private AiAppRunResult buildRunResult(AiAppRunnerContext context, long costMs) {
        String text = context.getParaString(AiAppValsEnum.MSG_BACK_MSG.getKey());
        String modelInput = null;
        String modelOutput = null;
        List<AiAppNodeRun> nodeRuns = context.getNodeRuns();
        for (int i = nodeRuns.size() - 1; i >= 0; i--) {
            if (nodeRuns.get(i).getModelOutput() != null) {
                modelInput = nodeRuns.get(i).getModelInput();
                modelOutput = nodeRuns.get(i).getModelOutput();
                break;
            }
        }
        return new AiAppRunResult(text, modelInput, modelOutput, costMs);
    }

    /**
     * 构建节点轨迹事件载荷（流程测试-执行轨迹）
     */
    private Map<String, Object> traceNodeEvent(String type, AiAppNodeRun nodeRun) {
        Map<String, Object> event = new HashMap<>();
        event.put("type", type);
        event.put("seq", nodeRun.getSeq());
        event.put("nodeId", nodeRun.getNodeId());
        event.put("title", nodeRun.getTitle());
        event.put("nodeType", nodeRun.getNodeType());
        event.put("status", nodeRun.getStatus().name());
        event.put("costMs", nodeRun.getCostMs());
        event.put("summary", nodeRun.getSummary());
        event.put("inputParams", nodeRun.getInputParams());
        return event;
    }

    /**
     * AiAppValsEnum 定义上下文参数
     *
     * @param context
     * @param msg
     */
    @Override
    public void loadContext(AiAppRunnerContext context, AiMsgDto msg) {
        //加载用户引用内容，包括记事本和知识，加入到用户引用资料中
        List<SkcChunkIndexDoc> docs = new ArrayList<>();
        Set<String> knowIds = new HashSet<>();
        Set<String> tagKeys = new HashSet<>();
        Set<String> typeIds = new HashSet<>();
        Set<String> bgInfoText = new HashSet<>();
        if (msg.getConfig() != null && msg.getConfig().getKmUsed() != null) {
            if (msg.getConfig().isKmUsed()) {
                context.setParas(AiAppValsEnum.SEARCH_USE_IS.name(), true);
            } else {
                context.setParas(AiAppValsEnum.SEARCH_USE_IS.name(), false);
            }
        } else {
            context.setParas(AiAppValsEnum.SEARCH_USE_IS.name(), true);
        }
        if (msg.getMaterials() != null) {
            for (AiMaterial material : msg.getMaterials()) {
                if (material.getModel().equals(AiMaterialModel.KNOWID)) {
                    //限定知识检索范围（不加载知识内容）
                    knowIds.add(material.getId());
                }
                if (material.getModel().equals(AiMaterialModel.KNOWCONTENT)) {
                    //知识内容引用：后台校验阅读权限后组装知识正文+附件解析文本，作为提问背景
                    //（替代前端推送知识HTML，避免附件文本依赖检索索引导致缺失）
                    bgInfoText.add(knowAiContentFace.getKnowContentForAi(material.getId()));
                }
                if (material.getModel().equals(AiMaterialModel.TEXT)) {
                    //加载知识
                    bgInfoText.add(material.getText());
                }
            }
        }
        //（原“视图/自定义检索范围”解析：视图模块已移除，不再支持 kmModel 限定）
        if (!bgInfoText.isEmpty()) {
            context.setParas(AiAppValsEnum.BG_INFO_FROM_USER.name(), String.join(",", bgInfoText));
        }
        if (!docs.isEmpty()) {
            context.setParas(AiAppValsEnum.DOCS_CONTEXT_SYS.name(), docs);
        }
        if (!knowIds.isEmpty()) {
            context.setParas(AiAppValsEnum.SEARCH_LIMIT_APP_IDS.name(), String.join(",", knowIds));
        }
        if (!typeIds.isEmpty()) {
            context.setParas(AiAppValsEnum.SEARCH_LIMIT_TYPE_IDS.name(), String.join(",", typeIds));
        }
        if (!tagKeys.isEmpty()) {
            context.setParas(AiAppValsEnum.SEARCH_LIMIT_TAG_KEYS.name(), String.join(",", tagKeys));
        }
    }
}
