package org.farm2.aiflow.app.agent;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Qwen 流式+工具调用 spike（M1 任务 2 先行验证项）。
 *
 * <p>验证 Dashscope 增量输出模式下 tool_calls 的流式拼装质量：
 * ① 模型是否稳定产出 ToolExecutionRequest（而非把工具调用写成文本）；
 * ② arguments 是否为完整 JSON（增量分片拼装正确）；
 * ③ 工具调用轮的正文增量（过渡语）行为。
 *
 * <p>用法：java LangChain4jToolSpikeMain &lt;apiKey&gt; &lt;modelName&gt;
 */
public class LangChain4jToolSpikeMain {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: LangChain4jToolSpikeMain <apiKey> <modelName>");
            System.exit(1);
        }
        QwenStreamingChatModel model = QwenStreamingChatModel.builder()
                .apiKey(args[0])
                .modelName(args[1])
                .build();

        ToolSpecification headcountTool = ToolSpecification.builder()
                .name("hr_active_headcount")
                .description("查询公司当前在职员工总人数。当用户询问公司人数、在职人数、员工规模时使用。")
                .parameters(JsonObjectSchema.builder().build())
                .build();
        ToolSpecification ragTool = ToolSpecification.builder()
                .name("know_rag_search")
                .description("检索公司知识库中的制度、政策等文档片段。当用户询问公司制度规定类问题时使用。")
                .parameters(JsonObjectSchema.builder()
                        .addStringProperty("query", "检索关键词")
                        .required("query")
                        .build())
                .build();

        ChatRequest request = ChatRequest.builder()
                .messages(UserMessage.from("公司现在有多少在职员工？另外请假制度是怎么规定的？两个都要查。"))
                .toolSpecifications(headcountTool, ragTool)
                .build();

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        AtomicReference<ChatResponse> completed = new AtomicReference<>();
        StringBuilder partialText = new StringBuilder();

        long t0 = System.currentTimeMillis();
        model.chat(request, new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                partialText.append(partialResponse);
                System.out.print(partialResponse);
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
                completed.set(completeResponse);
                latch.countDown();
            }

            @Override
            public void onError(Throwable error) {
                err.set(error);
                latch.countDown();
            }
        });

        boolean done = latch.await(120, TimeUnit.SECONDS);
        System.out.println();
        if (!done) {
            System.out.println("[SPIKE-FAIL] 120s 超时未完成");
            System.exit(2);
        }
        if (err.get() != null) {
            System.out.println("[SPIKE-FAIL] 调用异常: " + err.get());
            System.exit(3);
        }

        ChatResponse resp = completed.get();
        List<ToolExecutionRequest> toolReqs = resp.aiMessage().toolExecutionRequests();
        System.out.println("---- spike 结果 ----");
        System.out.println("耗时=" + (System.currentTimeMillis() - t0) + "ms");
        System.out.println("流式正文增量=[" + partialText + "]");
        System.out.println("aiMessage.text=[" + resp.aiMessage().text() + "]");
        System.out.println("finishReason=" + resp.finishReason());
        if (toolReqs == null || toolReqs.isEmpty()) {
            System.out.println("[SPIKE-WARN] 模型未产出工具调用（直接作答）——需检查提示词或模型能力");
            System.exit(4);
        }
        int ok = 0;
        for (ToolExecutionRequest tr : toolReqs) {
            System.out.println("工具调用: id=" + tr.id() + " name=" + tr.name() + " arguments=" + tr.arguments());
            if (tr.name() != null && tr.arguments() != null) {
                ok++;
            }
        }
        System.out.println("[SPIKE-OK] 工具调用数=" + toolReqs.size() + " 有效=" + ok);
    }
}
