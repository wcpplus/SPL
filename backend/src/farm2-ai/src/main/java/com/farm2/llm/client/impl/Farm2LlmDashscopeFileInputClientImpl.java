package com.farm2.llm.client.impl;

import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversation;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationParam;
import com.alibaba.dashscope.aigc.multimodalconversation.MultiModalConversationResult;
import com.alibaba.dashscope.common.MultiModalMessage;
import com.alibaba.dashscope.common.Role;
import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.exceptions.CancelledException;
import com.farm2.llm.client.handle.inter.Farm2LlmMessageHandleInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import io.reactivex.Flowable;
import io.reactivex.disposables.Disposable;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmSendInfo;
import org.farm2.llm.dto.AiMsgDto;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.tools.json.FarmJsons;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 阿里云 DashScope 多模态视觉模型客户端
 * 支持 Qwen-VL 系列模型的图片理解能力
 */
public class Farm2LlmDashscopeFileInputClientImpl implements Farm2LlmClientInter {

    private static final Logger log = LoggerFactory.getLogger(Farm2LlmDashscopeFileInputClientImpl.class);

    private LlmClient paras = null;

    static {
        // 注册到图像理解模型类型
        LlmClientImplUtils.registImpl(
                LlmFuncKeyEnum.IMG_U,
                "阿里云图片理解",
                "阿里云 DashScope SDK 多模态对话接口，支持 Qwen-VL 系列模型",
                Farm2LlmDashscopeFileInputClientImpl.class
        );
    }

    @Override
    public String getName() {
        return "ALIYUN_DASHSCOPE_VISION_SDK";
    }

    @Override
    public Map<String, ParamConf> getNeedParams() {
        //SDK内部固定接入地址，无需配置baseUrl
        return Map.of(
                "apikey", ParamConf.optional(),
                "modelkey", ParamConf.required(),
                "tokensize", ParamConf.required()
        );
    }

    @Override
    public void init(LlmClient client) {
        this.paras = client;
    }

    @Override
    public int getTokenSize() {
        return paras != null ? paras.getTokensize() : 0;
    }

    @Override
    public LlmSendInfo sendMsg(AiTextPrompt msg, Farm2LlmMessageHandleInter handle, CancellationToken token) {
        if (paras == null) {
            throw new IllegalStateException("模型客户端未初始化，请先调用 init()");
        }
        final CancellationToken ct = token != null ? token : CancellationToken.NONE;

        // 用 subscribe + latch 替代 blockingForEach：拿到 Disposable 后可在取消时 dispose 上游，
        // 真正中断到模型的流（blockingForEach 无法从外部取消）。语义仍是同步阻塞，与既有调用方兼容。
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        // 保证 onClosed 只回调一次：取消路径与正常完成路径都可能触发
        AtomicBoolean closed = new AtomicBoolean(false);
        AtomicBoolean inThinking = new AtomicBoolean(false);
        StringBuilder allReasoningText = new StringBuilder();
        StringBuilder allContentText = new StringBuilder();

        try {
            // 构建多模态消息列表
            List<MultiModalMessage> messages = buildMultiModalMessages(msg);

            // 创建多模态对话实例
            MultiModalConversation conv = new MultiModalConversation();

            // 构建请求参数
            MultiModalConversationParam.MultiModalConversationParamBuilder<?, ?> builder = MultiModalConversationParam.builder()
                    .apiKey(paras.getApikey())
                    .model(paras.getModelkey())
                    .messages(messages);
            // 适配"深度思考"参数：禁用时关闭思考（与其他实现类一致）
            if (paras.getThinkable() != null && paras.getThinkable().equals("0")) {
                builder.enableThinking(false);
            }
            MultiModalConversationParam param = builder.build();

            // 流式调用
            Flowable<MultiModalConversationResult> result = conv.streamCall(param);

            Disposable disposable = result.subscribe(
                    message -> {
                        // 每个 chunk 到达时检查取消：已取消则放弃后续处理
                        if (ct.isCancelled()) {
                            return;
                        }
                        handleMultiModalResult(message, handle, inThinking, allReasoningText, allContentText);
                    },
                    throwable -> {
                        errorRef.set(throwable);
                        done.countDown();
                    },
                    done::countDown
            );

            // 用户点停止：dispose 上游流并释放等待线程（dispose 不保证回调 onComplete/onError，
            // 因此这里显式 countDown，避免 latch 永久挂起）
            ct.onCancel(() -> {
                disposable.dispose();
                done.countDown();
            });

            done.await();

            // 取消优先于错误：即使 dispose 引发了底层 IO 异常，也按"正常停止"处理
            if (ct.isCancelled()) {
                closeQuietly(handle, closed);
                throw new CancelledException("模型生成已被取消");
            }
            if (errorRef.get() != null) {
                Throwable e = errorRef.get();
                log.error("调用 DashScope 多模态模型失败", e);
                handle.onError(e, e.getMessage());
                throw new RuntimeException("DashScope 多模态调用异常: " + e.getMessage(), e);
            }

            closeQuietly(handle, closed);
            return new LlmSendInfo(FarmJsons.toFormatJson(messages).length());

        } catch (CancelledException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用 DashScope 多模态模型失败", e);
            handle.onError(e, e.getMessage());
            throw new RuntimeException("DashScope 多模态调用异常: " + e.getMessage(), e);
        }
    }

    /**
     * 取消/正常结束时的统一收尾：幂等地回调一次 {@link Farm2LlmMessageHandleInter#onClosed()}。
     * 取消是"正常终止"而非错误，必须像正常完成一样回调 onClosed——否则直接持有 SseEmitter 的调用方
     * 没有人 complete emitter，连接会挂到超时。
     */
    private static void closeQuietly(Farm2LlmMessageHandleInter handle, AtomicBoolean closed) {
        if (closed.compareAndSet(false, true)) {
            try {
                handle.onClosed();
            } catch (Exception ignored) {
                // 收尾回调失败不影响取消/结束流程
            }
        }
    }

    /**
     * 构建多模态消息列表
     */
    private List<MultiModalMessage> buildMultiModalMessages(AiTextPrompt msg) {
        List<MultiModalMessage> messages = new ArrayList<>();

        // 添加系统提示（如果支持）
        if (msg.getSysTip() != null && !msg.getSysTip().trim().isEmpty()) {
            MultiModalMessage systemMsg = MultiModalMessage.builder()
                    .role(Role.SYSTEM.getValue())
                    .content(Collections.singletonList(
                            Collections.singletonMap("text", msg.getSysTip())
                    ))
                    .build();
            messages.add(systemMsg);
        }

        // 添加历史消息
        for (AiMsgDto smsg : msg.getHisMsgs()) {
            // 用户消息
            if (smsg.getUserMsg() != null && !smsg.getUserMsg().isEmpty()) {
                MultiModalMessage userMsg = MultiModalMessage.builder()
                        .role(Role.USER.getValue())
                        .content(Collections.singletonList(
                                Collections.singletonMap("text", smsg.getUserMsg())
                        ))
                        .build();
                messages.add(userMsg);
            }

            // AI 回复
            if (smsg.getBackMsg() != null && !smsg.getBackMsg().isEmpty()) {
                MultiModalMessage assistantMsg = MultiModalMessage.builder()
                        .role(Role.ASSISTANT.getValue())
                        .content(Collections.singletonList(
                                Collections.singletonMap("text", smsg.getBackMsg())
                        ))
                        .build();
                messages.add(assistantMsg);
            }
        }

        // 构建当前消息（支持图片）
        List<Map<String, Object>> contentList = new ArrayList<>();

        // 如果有图片输入流，将图片转换为 Base64 并添加到内容列表
        if (msg.getFileInputStream() != null) {
            try {
                String base64Image = convertInputStreamToBase64DataUrl(msg.getFileInputStream());
                Map<String, Object> imageMap = new HashMap<>();
                imageMap.put("image", base64Image);
                contentList.add(imageMap);
            } catch (IOException e) {
                throw new RuntimeException("图片转换失败", e);
            }
        }

        // 添加文本内容
        if (msg.getMsg() != null && !msg.getMsg().isEmpty()) {
            Map<String, Object> textMap = new HashMap<>();
            textMap.put("text", msg.getMsg());
            contentList.add(textMap);
        }

        MultiModalMessage currentMsg = MultiModalMessage.builder()
                .role(Role.USER.getValue())
                .content(contentList)
                .build();
        messages.add(currentMsg);

        return messages;
    }

    /**
     * 将 InputStream 转换为 Base64 Data URL
     *
     * @param inputStream 输入流
     * @return Base64 Data URL 格式的字符串
     * @throws IOException IO 异常
     */
    private String convertInputStreamToBase64DataUrl(InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        String base64 = Base64.getEncoder().encodeToString(bytes);
        // 返回 data URL 格式，阿里云 DashScope 支持这种格式
        return "data:image/jpeg;base64," + base64;
    }

    /**
     * 处理多模态响应结果
     */
    private void handleMultiModalResult(
            MultiModalConversationResult result,
            Farm2LlmMessageHandleInter handle,
            AtomicBoolean inThinking,
            StringBuilder allReasoningText,
            StringBuilder allContentText) {

        try {
            var output = result.getOutput();
            if (output.getChoices() != null && !output.getChoices().isEmpty()) {
                var choice = output.getChoices().get(0);
                var message = choice.getMessage();

                // 提取 reasoning 内容（思考过程）
                String reasoning = message.getReasoningContent();
                
                // 提取常规内容 - getContent() 返回的是 List<Map<String, Object>>
                List<Map<String, Object>> contentList = message.getContent();
                String content = extractTextFromContent(contentList);

                // 处理 reasoning 增量
                if (reasoning != null && !reasoning.isEmpty()) {
                    String newReasoning = getNewPart(reasoning, allReasoningText);
                    if (!newReasoning.isEmpty()) {
                        if (!inThinking.get()) {
                            handle.onMsg("\n<think>");
                            inThinking.set(true);
                        }
                        allReasoningText.append(newReasoning);
                        handle.onMsg(newReasoning);
                    }
                }

                // 处理 content 增量
                if (content != null && !content.isEmpty()) {
                    String newContent = getNewPart(content, allContentText);
                    if (!newContent.isEmpty()) {
                        if (inThinking.get()) {
                            handle.onMsg("\n\n</think>");
                            inThinking.set(false);
                        }
                        allContentText.append(newContent);
                        handle.onMsg(newContent);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("处理多模态输出片段时发生异常", e);
            // 不中断流，继续处理后续 chunk
        }
    }

    /**
     * 从多模态内容列表中提取文本内容
     *
     * @param contentList 内容列表
     * @return 提取的文本内容
     */
    private String extractTextFromContent(List<Map<String, Object>> contentList) {
        if (contentList == null || contentList.isEmpty()) {
            return null;
        }
        
        StringBuilder textBuilder = new StringBuilder();
        for (Map<String, Object> item : contentList) {
            if (item.containsKey("text")) {
                Object textObj = item.get("text");
                if (textObj != null) {
                    textBuilder.append(textObj.toString());
                }
            }
        }
        
        return textBuilder.length() > 0 ? textBuilder.toString() : null;
    }

    /**
     * 获取新增的内容部分
     *
     * @param current     当前完整内容
     * @param accumulated 已累积的内容
     * @return 新增的部分
     */
    private String getNewPart(String current, StringBuilder accumulated) {
        if (current == null || current.isEmpty()) {
            return "";
        }
        int len = accumulated.length();
        if (len > current.length()) {
            // 服务端重置内容（如中断后重试）
            accumulated.setLength(0);
            return current;
        }
        String accStr = accumulated.toString();
        if (current.startsWith(accStr)) {
            return current.substring(len);
        } else {
            // 内容不一致，可能新会话或错误，重置缓存
            accumulated.setLength(0);
            return current;
        }
    }

}
