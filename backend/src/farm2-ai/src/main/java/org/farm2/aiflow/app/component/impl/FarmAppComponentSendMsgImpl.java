package org.farm2.aiflow.app.component.impl;

import com.farm2.llm.client.exceptions.CancelledException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.enums.AiAppMsgTypeEnum;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.component.inter.FarmAppComponentInter;
import org.farm2.aiflow.app.component.utils.AppComponentUtils;
import org.farm2.aiflow.app.enums.AiAppLogEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.app.paras.model.JsonParamOption;

import java.util.List;
import java.util.Map;

/**
 * 文本输出组件：向客户端发送指定文本消息，并可选地将消息内容写入上下文变量。
 */
@Slf4j
public class FarmAppComponentSendMsgImpl implements FarmAppComponentInter {
    @Override
    public String getTitle() {
        return "输出-文本";
    }

    @Override
    public String getModelKey() {
        return "APPCOM-SYS-SEND-MSG";
    }

    @Override
    public String getDescription() {
        return "根据需要直接输出文本";
    }

    /**
     * 打字机效果的总阻塞时间上限（毫秒）：无论消息多长，sleep 累计不超过该值。
     * 长消息自动摊薄单字符间隔，避免长文本长时间占用运行线程池线程（500字×100ms=50秒的极端情况）。
     */
    private static final int MAX_TOTAL_TYPEWRITER_MS = 2000;

    @Override
    public void run(Map<String, Object> params, AiAppRunnerContext context) {
        try {
            context.log(getTitle(), "---组件开始---", AiAppLogEnums.Debug);
            String send_msg = (String) params.get("send_msg");
            String var_cover = (String) params.get("var_cover");
            String var_source = (String) params.get("var_source");
            String msg_type = (String) params.get("msg_type");
            Integer interval = (Integer) params.get("output_interval");
            if (interval == null || interval < 0) {
                interval = 10;
            }
            if (send_msg == null) {
                send_msg = "";
            }
            if (StringUtils.isBlank(msg_type)) {
                msg_type = AiAppMsgTypeEnum.SYS_MSG.name();
            }
            // 从上下文变量加载消息（如果指定了有效来源）
            if (StringUtils.isNotBlank(var_source) && !"NONE".equals(var_source)) {
                String msg = context.getParaString(var_source);
                if (StringUtils.isNotBlank(msg)) {
                    send_msg = msg;
                }
            }
            // 将最终消息写入目标上下文变量（如果指定了有效变量名）
            if (StringUtils.isNotBlank(send_msg)
                    && StringUtils.isNotBlank(var_cover)
                    && !"NONE".equals(var_cover)) {
                context.setParas(var_cover, send_msg);
            }
            send_msg = AppComponentUtils.insertParas(send_msg, context);
            if (StringUtils.isBlank(send_msg)) {
                context.sendToClientMsg("\n", AiAppMsgTypeEnum.SYS_MSG);
            } else {
                if (AiAppMsgTypeEnum.valueOf(msg_type).equals(AiAppMsgTypeEnum.SYS_MSG)) {
                    // 系统消息（灰色小字 .skc_line_think）必须逐行包裹 span：
                    // 前端用 marked(GFM) 解析，空行是块级边界，单个跨多行的内联 span 会在第一个空行后被截断，
                    // 导致后续内容掉出 span 丢失系统消息样式（并被解析成 blockquote 等块元素）。
                    // 行首 "> "（参考资料渲染 renderDocByFields 的引用前缀）在灰字样式下会显示为字面 ">" 噪音，
                    // 系统消息语义本身即"参考/提示"，故降级去掉。
                    send_msg = send_msg.replaceAll("(?m)^> ", "");
                    String[] lines = send_msg.split("\n", -1);
                    // 按全文长度摊薄间隔，控制总阻塞时间
                    int perCharInterval = typewriterInterval(interval, send_msg.length());
                    for (int li = 0; li < lines.length; li++) {
                        String line = lines[li];
                        if (line.isEmpty()) {
                            context.sendToClientMsg("\n", AiAppMsgTypeEnum.USER_MSG);
                            continue;
                        }
                        context.sendToClientSysMsg_Start();
                        for (int i = 0; i < line.length(); i++) {
                            checkCancelled(context);
                            context.sendToClientMsg(String.valueOf(line.charAt(i)), AiAppMsgTypeEnum.USER_MSG);
                            if (i < line.length() - 1 && perCharInterval > 0) {
                                Thread.sleep(perCharInterval);
                            }
                        }
                        context.sendToClientSysMsg_End();
                        if (li < lines.length - 1) {
                            context.sendToClientMsg("\n", AiAppMsgTypeEnum.USER_MSG);
                        }
                    }
                } else {
                    int perCharInterval = typewriterInterval(interval, send_msg.length());
                    for (int i = 0; i < send_msg.length(); i++) {
                        checkCancelled(context);
                        char c = send_msg.charAt(i);
                        context.sendToClientMsg(String.valueOf(c), AiAppMsgTypeEnum.USER_MSG);
                        if (i < send_msg.length() - 1 && perCharInterval > 0) {
                            Thread.sleep(perCharInterval);
                        }
                    }
                }
                context.sendToClientMsg("\n", AiAppMsgTypeEnum.USER_MSG);
            }
            context.log(getTitle(), "---组件结束---", AiAppLogEnums.Debug);
        } catch (Exception e) {
            if (AppComponentUtils.isClientAbort(e)) {
                // 前端中途断开/用户点停止：正常路径，不打 ERROR，也不再向已断开的连接发"组件执行失败"
                // （后者会二次写入，触发 Tomcat 刷 "Servlet.service() ... threw exception" 堆栈）。
                // 直接返回，由主循环的取消检查/控制器 finally 收尾。
                log.debug("客户端中止文本输出流（正常）：{}", e.getMessage());
                return;
            }
            // === 统一异常处理：记录并告知前端后上抛，由引擎统一标记节点失败并结束流程 ===
            context.log(getModelKey(), e.getMessage(), AiAppLogEnums.Error);
            context.sendToClientMsg("智能组件执行失败:" + getModelKey(), AiAppMsgTypeEnum.SYS_MSG);
            throw new RuntimeException("智能组件执行失败:" + getModelKey() + "：" + e.getMessage(), e);
        }
    }

    /**
     * 计算摊薄后的单字符输出间隔：interval 为用户配置值，但全程 sleep 累计不超过
     * {@link #MAX_TOTAL_TYPEWRITER_MS}；返回 0 表示不再 sleep（直接整块输出）。
     */
    private static int typewriterInterval(int configuredInterval, int totalChars) {
        if (configuredInterval <= 0 || totalChars <= 0) {
            return 0;
        }
        long totalSleep = (long) configuredInterval * totalChars;
        if (totalSleep <= MAX_TOTAL_TYPEWRITER_MS) {
            return configuredInterval;
        }
        return (int) Math.max(0, MAX_TOTAL_TYPEWRITER_MS / totalChars);
    }

    /**
     * 打字机循环内的取消检查：用户点停止/断开时立即退出（CancelledException 继承
     * CloseTalkException，会被外层 catch 的 isClientAbort 分支按正常路径处理）。
     */
    private static void checkCancelled(AiAppRunnerContext context) {
        if (context.getCancellationToken().isCancelled()) {
            throw new CancelledException("AI 生成已被用户停止");
        }
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.
                        getInstance("output_interval", "流式输出间隔（毫秒）", JsonParamFieldType.NUMBER, 10),
                JsonParamFieldModel.
                        getInstance("msg_type", "消息类型", JsonParamFieldType.SELECT, AiAppMsgTypeEnum.SYS_MSG.name(),
                                List.of(new JsonParamOption(AiAppMsgTypeEnum.SYS_MSG.getName(), AiAppMsgTypeEnum.SYS_MSG.name()),
                                        new JsonParamOption(AiAppMsgTypeEnum.USER_MSG.getName(), AiAppMsgTypeEnum.USER_MSG.name()))),
                JsonParamFieldModel.
                        getInstance("send_msg", "输出内容", JsonParamFieldType.TEXTAREA, "你好", AiAppValsEnum.getHelpText()),
                JsonParamFieldModel.
                        getInstance("var_cover", "覆盖变量", JsonParamFieldType.SELECT, "NONE",
                                AppComponentUtils.getAppContextVals()),
                JsonParamFieldModel.
                        getInstance("var_source", "来源变量", JsonParamFieldType.SELECT, "NONE",
                                AppComponentUtils.getAppContextVals())
        );
    }
}