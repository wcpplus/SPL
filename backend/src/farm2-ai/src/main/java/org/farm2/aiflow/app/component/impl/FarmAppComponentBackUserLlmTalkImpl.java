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
 * 智能对话
 */
@Slf4j
public class FarmAppComponentBackUserLlmTalkImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "模型生成-用户消息";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-LLMTALK-USERMSG";
    }

    @Override
    public String getDescription() {
        return "生成用户消息";
    }

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        context.log(getTitle(), "-----组件开始----", AiAppLogEnums.Debug);
        try {
            String llmClientId = (String) params.get("llm_client_id");
            String prompt = (String) params.get("prompt");
            String sysPrompt = (String) params.get("sys_prompt");
            if (llmClientId == null || llmClientId.trim().isEmpty()) {
                throw new IllegalArgumentException("llm_client_id 不能为空");
            }
            if (prompt == null || prompt.trim().isEmpty()) {
                throw new IllegalArgumentException("prompt 不能为空");
            }
            if (sysPrompt == null) {
                sysPrompt = "";
            }
            //获取模型
            Farm2LlmClientInter client = AppComponentAiClients.getTalkClient(llmClientId, context);
            if (client == null) {
                throw new IllegalArgumentException("未找到 ID 为 [" + llmClientId + "] 的 LLM 客户端");
            }
            prompt = AppComponentUtils.insertParas(prompt, context);
            //加载图片信息
            prompt = AppComponentUtils.loadImgInfo(prompt);
            sysPrompt = AppComponentUtils.insertParas(sysPrompt, context);
            context.log("prompt", prompt, AiAppLogEnums.Debug);
            context.log("sysPrompt", sysPrompt, AiAppLogEnums.Debug);
            context.log("历史消息：", context.getHisMsgs().size() + "条", AiAppLogEnums.Info);
            String backMsg = AiSyncUtils.sendMsgSync(client,
                    AiAppRunnerUtils.trimPromptToFitContext(new AiTextPrompt(prompt, context.getHisMsgs(), sysPrompt, LlmCommandModelEnum.NONE), client.getTokenSize())
                    , 120, new AiSyncMsgHandle() {
                        @Override
                        public void handle(String msg) {
                            context.sendToClientMsg(msg, AiAppMsgTypeEnum.USER_MSG);
                        }
                    }, context.getCancellationToken());
            context.log("模型返回消息", backMsg, AiAppLogEnums.Debug);
            context.setParas(AiAppValsEnum.MSG_BACK_MSG.getKey(), backMsg);
            //流程测试-执行轨迹：上报节点摘要和模型实际输入/输出
            context.setNodeSummary("生成回复 " + (backMsg == null ? 0 : backMsg.length()) + " 字");
            context.setNodeModelIO(AppComponentUtils.buildModelInput(sysPrompt, prompt), backMsg);
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 前端中途断开 SSE 导致的正常停止：不打 ERROR、不向已断开的连接发失败提示。
                // 上游到模型的流式连接已随异常冒泡关闭，token 停止消耗。
                log.debug("客户端中止模型对话流（正常）：{}", e.getMessage());
                return;
            }
            log.error(e.getMessage(), e);
            context.log(getModelKey(), e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败:" + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            //上抛由引擎统一标记节点失败并结束流程（组件不再直接关闭连接）
            throw new RuntimeException("智能组件执行失败:" + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("llm_client_id", "推理模型客户端 ID", JsonParamFieldType.CHAT_MODEL_LLM, ""),
                JsonParamFieldModel.getInstance("sys_prompt", "系统提示词", JsonParamFieldType.TEXTAREA, """
                        你是知识库助手，负责解答用户问题
                        """),
                JsonParamFieldModel.getInstance("prompt", "用户提示词", JsonParamFieldType.TEXTAREA, """
                        {{{MSG_FROM_USER}}}
                        """, AiAppValsEnum.getHelpText())
        );
    }
}
