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
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.service.impl.LlmClientServiceImpl;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;

import java.util.List;
import java.util.Map;

/**
 * 智能对话
 */
@Slf4j
public class FarmAppComponentLlmTalkImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "模型生成-文本参数";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-LLMTALK-STANDARD";
    }

    @Override
    public String getDescription() {
        return "标准对话";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
            String llmClientId = (String) params.get("llm_client_id");
            String prompt = (String) params.get("prompt");
            String sysPrompt = (String) params.get("sys_prompt");
            String coverKey = (String) params.get("var_cover");
            if (llmClientId == null || llmClientId.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'llm_client_id' 不能为空");
            }
            if (prompt == null || prompt.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'prompt' 不能为空");
            }
            if (coverKey == null || coverKey.trim().isEmpty()) {
                throw new IllegalArgumentException("参数 'var_cover'（覆盖变量）不能为空");
            }
            Farm2LlmClientInter client = AppComponentAiClients.getTalkClient(llmClientId, context);
            if (client == null) {
                throw new IllegalStateException("无法创建 LLM 调用客户端（可能配置无效），ID: " + llmClientId);
            }
            //----------------------------------------------------------------------------
            prompt = AppComponentUtils.insertParas(prompt, context);
            sysPrompt = AppComponentUtils.insertParas(sysPrompt, context);
            context.log("prompt", prompt, AiAppLogEnums.Debug);
            context.log("sysPrompt", sysPrompt, AiAppLogEnums.Debug);
            String responseText =
                    AiSyncUtils.sendMsgSync(client,
                            AiAppRunnerUtils.trimPromptToFitContext(new AiTextPrompt(prompt, sysPrompt, LlmCommandModelEnum.NONE), client.getTokenSize())
                            , 120, new AiSyncMsgHandle() {
                                @Override
                                public void handle(String msg) {
                                }
                            }, context.getCancellationToken());
            context.setParas(coverKey, responseText);
            //流程测试-执行轨迹：上报节点摘要和模型实际输入/输出
            context.setNodeSummary("生成回复 " + (responseText == null ? 0 : responseText.length()) + " 字");
            context.setNodeModelIO(AppComponentUtils.buildModelInput(sysPrompt, prompt), responseText);
            context.log("模型返回：", responseText, AiAppLogEnums.Info);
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
                JsonParamFieldModel.getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT, "",
                        AppComponentUtils.getAppContextVals()),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词", JsonParamFieldType.TEXTAREA, """
                        你是知识库助手，负责解答用户问题
                        """),
                JsonParamFieldModel.getInstance("prompt", "用户提示词", JsonParamFieldType.TEXTAREA, """
                        {{{MSG_FROM_USER}}}
                        """, AiAppValsEnum.getHelpText())
        );
    }
}
