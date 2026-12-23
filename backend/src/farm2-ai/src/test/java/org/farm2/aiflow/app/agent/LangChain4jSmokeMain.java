package org.farm2.aiflow.app.agent;

import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.ollama.OllamaStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * LangChain4j 接入冒烟（M1 任务 1 验收用，原生 builder，不等适配器）。
 * 验证：①依赖收敛后（Jackson 2.18.1）LangChain4j 真实调用可用；②流式回调链路通畅。
 *
 * <p>用法（凭证从命令行传入，不硬编码）：
 * <pre>
 *   java LangChain4jSmokeMain qwen &lt;apiKey&gt; &lt;modelName&gt;
 *   java LangChain4jSmokeMain deepseek &lt;apiKey&gt; &lt;modelName&gt;
 *   java LangChain4jSmokeMain ollama &lt;baseUrl&gt; &lt;modelName&gt;
 * </pre>
 */
public class LangChain4jSmokeMain {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("usage: LangChain4jSmokeMain <qwen|deepseek|ollama> <apiKey|baseUrl> <modelName>");
            System.exit(1);
        }
        String vendor = args[0];
        StreamingChatModel model = switch (vendor) {
            case "qwen" -> QwenStreamingChatModel.builder()
                    .apiKey(args[1])
                    .modelName(args[2])
                    .build();
            case "deepseek" -> OpenAiStreamingChatModel.builder()
                    .apiKey(args[1])
                    .baseUrl("https://api.deepseek.com/v1")
                    .modelName(args[2])
                    .build();
            case "ollama" -> OllamaStreamingChatModel.builder()
                    .baseUrl(args[1])
                    .modelName(args[2])
                    .build();
            default -> throw new IllegalArgumentException("unknown vendor: " + vendor);
        };

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> err = new AtomicReference<>();
        StringBuilder buf = new StringBuilder();
        long t0 = System.currentTimeMillis();

        model.chat("用一句话介绍你自己", new StreamingChatResponseHandler() {
            @Override
            public void onPartialResponse(String partialResponse) {
                buf.append(partialResponse);
                System.out.print(partialResponse);
            }

            @Override
            public void onCompleteResponse(ChatResponse completeResponse) {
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
            System.out.println("[SMOKE-FAIL] " + vendor + " 120s 超时未完成");
            System.exit(2);
        }
        if (err.get() != null) {
            System.out.println("[SMOKE-FAIL] " + vendor + " 调用异常: " + err.get());
            System.exit(3);
        }
        System.out.println("[SMOKE-OK] " + vendor + " model=" + args[2]
                + " 耗时=" + (System.currentTimeMillis() - t0) + "ms"
                + " 正文长度=" + buf.length());
    }
}
