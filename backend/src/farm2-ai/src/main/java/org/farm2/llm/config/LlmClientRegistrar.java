package org.farm2.llm.config;

import com.farm2.llm.client.impl.Farm2EmbedAliyunClientImpl;
import com.farm2.llm.client.impl.Farm2EmbedAliyunMultimodalClientImpl;
import com.farm2.llm.client.impl.Farm2EmbedOllamaClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDashscopeClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDashscopeFileInputClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDashscopeMmClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDeepseekClientImpl;
import com.farm2.llm.client.impl.Farm2LlmDemoClientImpl;
import com.farm2.llm.client.impl.Farm2LlmOllamaClientImpl;
import com.farm2.llm.client.impl.Farm2LlmOllamaFileInputClientImpl;
import com.farm2.llm.client.impl.Farm2LlmPlexPtClientImpl;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * LLM 客户端实现类注册器。
 *
 * <p>各客户端实现类通过 static 块向 {@code LlmClientImplUtils} 注册自己，static 块只在类初始化时执行。
 * 历史上靠实现类头上的 {@code @Component} 让 Spring 实例化来触发类初始化——这同时制造了
 * "Spring 单例（未 init、paras=null）"与"反射创建 + 缓存管理（有状态）"两套生命周期，
 * 被误注入时会 NPE。现改为：<b>实现类不再作为 Spring Bean</b>，由本注册器在启动时显式触发
 * 类初始化完成注册，客户端实例统一由 {@code LlmClientServiceImpl} 反射创建并缓存管理。
 *
 * <p>新增客户端实现类时，必须在此处登记（同时类内保留 static 注册块）。
 */
@Configuration
@Slf4j
public class LlmClientRegistrar {

    /** 全部 LLM/Embed 客户端实现类（注册即 Class.forName 触发其 static 块） */
    private static final List<Class<?>> IMPL_CLASSES = List.of(
            Farm2LlmDashscopeClientImpl.class,
            Farm2LlmDashscopeMmClientImpl.class,
            Farm2LlmDashscopeFileInputClientImpl.class,
            Farm2LlmDeepseekClientImpl.class,
            Farm2LlmOllamaClientImpl.class,
            Farm2LlmOllamaFileInputClientImpl.class,
            Farm2LlmPlexPtClientImpl.class,
            Farm2LlmDemoClientImpl.class,
            Farm2EmbedAliyunClientImpl.class,
            Farm2EmbedAliyunMultimodalClientImpl.class,
            Farm2EmbedOllamaClientImpl.class
    );

    @PostConstruct
    void registerImpls() {
        for (Class<?> implClass : IMPL_CLASSES) {
            try {
                // initialize=true：强制执行 static 块，完成 LlmClientImplUtils.registImpl 注册
                Class.forName(implClass.getName(), true, implClass.getClassLoader());
            } catch (Exception e) {
                // 单个实现类注册失败不应阻断启动（如某 SDK 缺失），记录后继续
                log.error("LLM 客户端实现类注册失败：{}", implClass.getName(), e);
            }
        }
        log.info("LLM 客户端实现类注册完成，共 {} 个", IMPL_CLASSES.size());
    }
}
