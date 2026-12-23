package org.farm2.aiflow.app.component.impl;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentAiClients;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.utils.AiAppRunnerUtils;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;

import java.util.List;
import java.util.Map;

/**
 * 模型返回布尔值
 */
@Slf4j
public class FarmAppComponentBooleanLlmTalkImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "模型生成-布尔参数";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-LLMTALK-BOOLEAN";
    }

    @Override
    public String getDescription() {
        return "大模型返回一个boolean值，可用来判断";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
            String llmClientId = (String) params.get("llm_client_id");
            String prompt = (String) params.get("prompt");
            String sysPrompt = (String) params.get("sys_prompt");
            String varCoverKey = (String) params.get("var_cover");
            if (llmClientId == null || llmClientId.trim().isEmpty()) {
                throw new IllegalArgumentException("llm_client_id 不能为空");
            }
            if (prompt == null || prompt.trim().isEmpty()) {
                throw new IllegalArgumentException("用户提示词（prompt）不能为空");
            }
            if (varCoverKey == null || varCoverKey.trim().isEmpty()) {
                throw new IllegalArgumentException("覆盖变量（var_cover）不能为空");
            }
            //获取模型
            Farm2LlmClientInter client = AppComponentAiClients.getTalkClient(llmClientId, context);
            if (client == null) {
                throw new IllegalArgumentException("未找到 LLM 客户端: " + llmClientId);
            }
            prompt = AppComponentUtils.insertParas(prompt, context);
            sysPrompt = AppComponentUtils.insertParas(sysPrompt, context);
            context.log("prompt", prompt, AiAppLogEnums.Debug);
            context.log("sysPrompt", sysPrompt, AiAppLogEnums.Debug);
            //捕获模型原始输出（供流程测试节点详情展示）
            StringBuilder rawOutput = new StringBuilder();
            boolean isBoolean =
                    AiSyncUtils.sendMsgSyncAndCheckBoolean(client,
                            AiAppRunnerUtils.trimPromptToFitContext(new AiTextPrompt(prompt, sysPrompt, LlmCommandModelEnum.NONE), client.getTokenSize())
                            , 120, new AiSyncMsgHandle() {
                                @Override
                                public void handle(String msg) {
                                    rawOutput.append(msg);
                                }
                            }, context.getCancellationToken());
            context.log(client.getName() + "-返回结果", "" + isBoolean, AiAppLogEnums.Debug);
            AiAppValsEnum varEnum;
            context.setParas(varCoverKey, isBoolean);
            //流程测试-执行轨迹：上报节点摘要（分支判断结果）和模型实际输入/输出
            context.setNodeSummary("判断结果:" + isBoolean);
            context.setNodeModelIO(AppComponentUtils.buildModelInput(sysPrompt, prompt), rawOutput.toString());
            context.log("返回:", String.valueOf(isBoolean), AiAppLogEnums.Info);
            context.log(getTitle(), "---组件结束---\n\n\n", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 前端中途断开 / 用户主动停止：正常路径，不报“智能组件执行失败”
                log.debug("客户端中止模型对话流（正常）：{}", e.getMessage());
                return;
            }
            // === 统一异常处理：记录并告知前端后上抛，由引擎统一标记节点失败并结束流程（组件不再直接关闭连接）===
            context.log(getModelKey(), e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败:" + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            throw new RuntimeException("智能组件执行失败:" + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "推理模型客户端 ID", JsonParamFieldType.CHAT_MODEL_LLM, ""),
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT, "", AppComponentUtils.getAppContextVals()),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词", JsonParamFieldType.TEXTAREA, """
                        你是我的专属助手，负责接收用户的指令，并严格按照JSON格式返回结果。你的所有回复都必须是有效的JSON对象，不能包含任何其他解释性文字、标记或前缀。
                           ## 重要规则：
                           - **输出格式：** 你返回一个true或false来恢复用户消息，必须是一个完整的JSON字符串，格式为{"status": "false"}或{"status": "true"}。
                           - **禁止解释：** 不允许在JSON之外添加任何解释、评论或说明。
                           - **容错处理：** 如果用户输入无法处理，返回一个包含错误信息的JSON，例如 {"status": "error", "message": "无法理解的请求"}。
                           - **数据封装：** 将所有核心信息放入JSON的键值对中。
                           ## 输出JSON Schema示例：
                           {"status": "true"}或{"status": "false"}
                           请始终遵循以上规则。
                        """),
                JsonParamFieldModel.getInstance("prompt", "用户提示词", JsonParamFieldType.TEXTAREA, """
                         请判断.....{{{MSG_FROM_USER}}}
                        """, AiAppValsEnum.getHelpText())
        );
    }
}
