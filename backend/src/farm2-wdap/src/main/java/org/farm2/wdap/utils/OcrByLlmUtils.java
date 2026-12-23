package org.farm2.wdap.utils;

import com.farm2.llm.client.exceptions.AiProcessingInterruptedException;
import com.farm2.llm.client.exceptions.CloseTalkException;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.service.impl.LlmClientServiceImpl;
import org.farm2.llm.utils.AiSyncMsgHandle;
import org.farm2.llm.utils.AiSyncUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 基于 IMG_U 视觉模型的 OCR 工具。
 *
 * <p>为什么单独抽出来：{@link org.farm2.wdap.convertor.impl.ImageAIConvertor} 里已有
 * "图片文件 → 视觉模型 → 文本"的一次性调用逻辑，但它只处理磁盘文件；
 * PDF OCR 场景是"内存里的 BufferedImage / 单页临时图片 → 文本"。
 * 抽出通用工具避免两处偏移，并统一"缺配置返回 null"这种降级友好的语义。</p>
 *
 * <p><b>边界与假设：</b></p>
 * <ul>
 *   <li>依赖已配置 {@link LlmFuncKeyEnum#IMG_U} 的 LLM 客户端；未配置时
 *   {@link #resolveImgClient(String)} 返回 null，调用方需自行决定降级策略。</li>
 *   <li>本工具不做重试与熔断，那是上层业务的职责（不同场景熔断策略不同）。</li>
 *   <li>{@link #ocrImage} 会显式区分 {@link CloseTalkException} /
 *   {@link AiProcessingInterruptedException} / 超时 三类，让上层可判定是"整篇熔断"还是"单页跳过"。</li>
 * </ul>
 */
@Slf4j
public class OcrByLlmUtils {

    private OcrByLlmUtils() {
    }

    /**
     * 默认 OCR 提示词——要求逐字输出、不总结、不翻译。
     * 由业务方作为 {@code PROMPTS} 参数的 defaultValue 或兜底使用。
     */
    public static final String DEFAULT_PROMPT =
            "请把图片中的所有文本按阅读顺序完整输出，不要总结、不要翻译、不要添加解释，保留原有换行。";

    /** 默认单次 VLM 调用超时（秒）。与 ImageAIConvertor 保持一致的 120s。 */
    public static final int DEFAULT_TIMEOUT_SEC = 120;

    /**
     * 解析视觉模型客户端。<br>
     * "AUTO" 走 {@link LlmFuncKeyEnum#IMG_U} 自动选择；否则按 id 精确取。
     *
     * <p><b>与 {@link org.farm2.wdap.convertor.impl.ImageAIConvertor#getTalkClient} 的关系：</b>
     * 原先的 {@code getTalkClient} 语义是"出错抛 RuntimeException"，
     * 而本方法统一为"出错返回 null + warn 日志"——PDF 逐页 OCR 场景需要静默降级的能力，
     * 让上层根据模式（force 抛 / auto 降级）决定行为。</p>
     *
     * @return 未配置或获取失败时返回 null（不抛异常）
     */
    public static Farm2LlmClientInter resolveImgClient(String llmClientId) {
        try {
            LlmClientServiceInter llmClientService =
                    (LlmClientServiceInter) Farm2BeanFactory.getBean(LlmClientServiceImpl.class);
            String realId = llmClientId;
            if ("AUTO".equals(llmClientId)) {
                LlmClient client = llmClientService.getAutoClient(LlmFuncKeyEnum.IMG_U, true);
                if (client == null) {
                    return null;
                }
                realId = client.getId();
            }
            return llmClientService.getTalkClientById(realId);
        } catch (Exception e) {
            log.warn("获取 IMG_U 视觉模型客户端失败: clientId={}, err={}", llmClientId, e.getMessage());
            return null;
        }
    }

    /**
     * 对一张 {@link BufferedImage} 走视觉模型做 OCR。
     * <p>调用方负责传入图片的生命周期管理，本方法不释放传入图片。</p>
     *
     * @param client     视觉模型客户端，非空
     * @param image      待识别图片
     * @param prompt     提示词；为空时使用 {@link #DEFAULT_PROMPT}
     * @param timeoutSec 单次调用超时（秒）；&le; 0 时使用 {@link #DEFAULT_TIMEOUT_SEC}
     * @return 模型返回的文本；如果模型输出为空返回空串（不抛异常，交给上层拼装）
     * @throws IOException                       PNG 编码失败
     * @throws CloseTalkException                模型侧主动关闭连接（透传）
     * @throws AiProcessingInterruptedException  模型处理中断（透传）
     * @throws RuntimeException                  超时或其它未分类失败
     */
    public static String ocrImage(Farm2LlmClientInter client, BufferedImage image, String prompt, int timeoutSec)
            throws IOException {
        if (client == null) {
            throw new IllegalArgumentException("视觉模型客户端为空，请先通过 resolveImgClient 检查配置");
        }
        // 把 BufferedImage 序列化成 PNG 字节；AiTextPrompt 走 InputStream 通道（与 ImageAIConvertor 一致）。
        // ByteArrayInputStream.close 是 no-op，此处不套 try-with-resources 以让 baos 更早可 GC。
        ByteArrayOutputStream baos = new ByteArrayOutputStream(64 * 1024);
        ImageIO.write(image, "png", baos);
        byte[] png = baos.toByteArray();
        baos = null; // 尽早释放中间缓冲
        ByteArrayInputStream in = new ByteArrayInputStream(png);

        int t = timeoutSec > 0 ? timeoutSec : DEFAULT_TIMEOUT_SEC;
        AiTextPrompt sendMsg = new AiTextPrompt(
                StringUtils.isBlank(prompt) ? DEFAULT_PROMPT : prompt,
                "你是一个OCR文本识别器，负责从图片中忠实提取文本",
                LlmCommandModelEnum.NONE);
        sendMsg.setFileInputStream(in);
        String text = AiSyncUtils.sendMsgSync(client, sendMsg, t, new AiSyncMsgHandle() {
            @Override
            public void handle(String msg) {
                // 空实现：流式回包片段（可能是几字符甚至空片段）不再逐条打日志。
                // 原因：AiSyncUtils.sendMsgSync 的超时机制只抛异常返回，不会关闭底层 SSE 通道，
                // 导致 OCR 单页超时/异常后后台线程仍持续回调本 handle。若在此处打 log，
                // 转换器结束很久后控制台仍在刷 [OCR] 片段，严重干扰使用。
                // 长期方案：给 Farm2LlmClientInter 增加 cancel 能力后再考虑重新启用逐片段日志。
            }
        });
        return text == null ? "" : text;
    }
}
