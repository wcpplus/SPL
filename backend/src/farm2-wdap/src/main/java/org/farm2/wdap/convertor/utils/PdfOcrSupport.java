package org.farm2.wdap.convertor.utils;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.wdap.utils.OcrByLlmUtils;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * PDF → 文本类转换器共用的 OCR 支持逻辑。
 *
 * <p><b>抽取动机：</b>{@code PdfToTextConvertor}（整篇→单文件）与
 * {@code PdfToTextByPageConvertor}（每页→独立文件）都需要"文本层过少走视觉模型 OCR 兜底"，
 * 参数元数据、模式判定、单页 OCR 调用、降级/熔断规则完全一致；集中在此避免重复实现。</p>
 *
 * <p><b>使用规范：</b>
 * <ol>
 *   <li>{@link #buildParams()}：转换器 {@code getParams()} 直接返回本方法结果（追加或前后拼接自己的独有参数即可）。</li>
 *   <li>{@link #validateParams(List)}：转换器 {@code valideParams()} 内调用一次，完成 OCR 相关参数的取值范围校验。</li>
 *   <li>{@link OcrOptions#from(Map)}：{@code runConvert} 内解析一次，得到不可变的运行时选项。</li>
 *   <li>{@link #resolveClientForMode(OcrOptions)}：按模式解析视觉模型客户端；force 时未配置抛异常、auto 时降级返回 null。</li>
 *   <li>{@link #tryOcrPage}：单页 OCR，异常统一收敛为"失败"结果对象，由调用方决定去留。</li>
 * </ol>
 * </p>
 *
 * <p><b>边界不变：</b>与迁移前 {@code PdfToTextConvertor} 内的私有实现保持字节级一致——
 * DPI clamp 区间 / 默认值 / mode 未知回退 never / valideParams 拦截规则均未变化。</p>
 */
@Slf4j
public final class PdfOcrSupport {

    private PdfOcrSupport() {
    }

    // --- 参数键 ---
    public static final String P_OCR_MODE = "OCR_MODE";
    public static final String P_OCR_MIN_CHARS = "OCR_MIN_CHARS";
    public static final String P_OCR_DPI = "OCR_DPI";
    public static final String P_CLIENTID = "CLIENTID";
    public static final String P_PROMPTS = "PROMPTS";
    public static final String P_OCR_TIMEOUT_SEC = "OCR_TIMEOUT_SEC";
    public static final String P_OCR_TOTAL_BUDGET_SEC = "OCR_TOTAL_BUDGET_SEC";
    public static final String P_OCR_MAX_CONSECUTIVE_FAILS = "OCR_MAX_CONSECUTIVE_FAILS";

    // --- 模式常量 ---
    public static final String MODE_NEVER = "never";
    public static final String MODE_AUTO = "auto";
    public static final String MODE_FORCE = "force";

    // --- 参数默认值/范围 ---
    public static final int DPI_MIN = 72;
    public static final int DPI_MAX = 300;
    public static final int DEFAULT_DPI = 200;
    public static final int DEFAULT_MIN_CHARS = 20;
    public static final int DEFAULT_TIMEOUT_SEC = OcrByLlmUtils.DEFAULT_TIMEOUT_SEC;
    /** 默认整篇 30 分钟；参考经验：200 DPI 单页 VLM ~15s，扫描件 100 页约 1500s，预留富余 */
    public static final int DEFAULT_TOTAL_BUDGET_SEC = 1800;
    /** 连续 3 页失败即熔断，避免模型故障时每页 timeout*N 的最坏情况 */
    public static final int DEFAULT_MAX_CONSECUTIVE_FAILS = 3;

    /**
     * 构造 8 个 OCR 相关参数元数据。字段名、type、options、默认值均与迁移前一致。
     * 调用方可以直接返回，也可以与自己独有的参数拼接。
     */
    public static List<ConvertorParam> buildParams() {
        List<ConvertorParam> paras = new ArrayList<>();
        paras.add(new ConvertorParam(P_OCR_MODE, "OCR触发模式",
                "never=仅用PDFBox抽文本层(默认，保持旧行为)；auto=文本层过少的页面走视觉模型OCR兜底；force=每页都走OCR",
                MODE_NEVER, ConvertorParam.TYPE_ENUM, ConvertorParam.enumOptions(
                        ConvertorParam.Option.of("never（仅PDFBox）", MODE_NEVER),
                        ConvertorParam.Option.of("auto（文本过少时OCR）", MODE_AUTO),
                        ConvertorParam.Option.of("force（强制每页OCR）", MODE_FORCE))));
        paras.add(new ConvertorParam(P_OCR_MIN_CHARS, "OCR字符阈值",
                "OCR_MODE=auto 时生效：单页文本层 trim 后长度小于此值即视为扫描页，触发OCR",
                String.valueOf(DEFAULT_MIN_CHARS), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam(P_OCR_DPI, "OCR渲染DPI",
                "OCR 时把 PDF 页渲染为图片的分辨率；允许范围 [" + DPI_MIN + ", " + DPI_MAX + "]，扫描件推荐 200-300",
                String.valueOf(DEFAULT_DPI), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam(P_CLIENTID, "视觉模型客户端ClientId",
                "AI模型客户端 " + LlmFuncKeyEnum.IMG_U.name() + " 的 ClientId；AUTO 表示按功能自动选取",
                "AUTO"));
        paras.add(new ConvertorParam(P_PROMPTS, "OCR提示词",
                "送入视觉模型的指令；建议要求忠实输出、不总结、不翻译",
                OcrByLlmUtils.DEFAULT_PROMPT));
        paras.add(new ConvertorParam(P_OCR_TIMEOUT_SEC, "单页OCR超时(秒)",
                "单页 VLM 调用超时；建议 60-300",
                String.valueOf(DEFAULT_TIMEOUT_SEC), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam(P_OCR_TOTAL_BUDGET_SEC, "整篇OCR总预算(秒)",
                "整篇 PDF 累计 OCR 耗时上限；超过后剩余页留空/降级，防止任务链被单份大文档堵死",
                String.valueOf(DEFAULT_TOTAL_BUDGET_SEC), ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam(P_OCR_MAX_CONSECUTIVE_FAILS, "连续失败熔断页数",
                "连续这么多页 OCR 失败即整篇停止 OCR / 降级为纯 PDFBox，避免模型故障时逐页耗尽超时",
                String.valueOf(DEFAULT_MAX_CONSECUTIVE_FAILS), ConvertorParam.TYPE_NUMBER));
        // 返回不可变列表：防止调用方 add/remove 意外污染工具类元数据；调用方若需拼接自己的独有参数，
        // 应显式 new ArrayList<>(PdfOcrSupport.buildParams()) 再追加。
        return List.copyOf(paras);
    }

    /**
     * 校验 OCR 相关参数。允许 params 里含有转换器独有参数（未匹配的 field 直接跳过）。
     */
    public static void validateParams(List<ConvertorParam> params) {
        if (params == null) {
            return;
        }
        for (ConvertorParam param : params) {
            if (param == null || StringUtils.isBlank(param.getValue())) {
                continue;
            }
            String key = param.getField();
            String val = param.getValue().trim();
            switch (key) {
                case P_OCR_MODE -> {
                    String v = val.toLowerCase();
                    if (!MODE_NEVER.equals(v) && !MODE_AUTO.equals(v) && !MODE_FORCE.equals(v)) {
                        throw new IllegalArgumentException("OCR_MODE 只允许 never / auto / force，实际=" + param.getValue());
                    }
                    // 归一为小写写回：让存储/序列化侧不再出现 "AUTO"/"Never" 这类混用形态；
                    // OcrOptions.from 也做 toLowerCase 兜底，两处一致约定，避免任一侧遗漏时踩坑。
                    param.setValue(v);
                }
                case P_OCR_DPI -> validateIntRange(param, DPI_MIN, DPI_MAX);
                case P_OCR_MIN_CHARS -> validateIntRange(param, 1, Integer.MAX_VALUE);
                case P_OCR_TIMEOUT_SEC -> validateIntRange(param, 1, 3600);
                case P_OCR_TOTAL_BUDGET_SEC -> validateIntRange(param, 0, Integer.MAX_VALUE); // 0 = 不限
                case P_OCR_MAX_CONSECUTIVE_FAILS -> validateIntRange(param, 1, Integer.MAX_VALUE);
                default -> {
                    // 其它键交由具体转换器自校验；CLIENTID / PROMPTS 无格式约束
                }
            }
        }
    }

    private static void validateIntRange(ConvertorParam param, int min, int max) {
        try {
            int v = Integer.parseInt(param.getValue().trim());
            if (v < min || v > max) {
                throw new IllegalArgumentException(
                        param.getTitle() + " 必须在 [" + min + ", " + max + "] 范围内，实际=" + param.getValue());
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(param.getTitle() + " 必须为整数，实际=" + param.getValue());
        }
    }

    /**
     * 按模式解析视觉模型客户端。<br>
     * <ul>
     *   <li>{@link #MODE_NEVER}：直接返回 null（自守：即使外部误传，也不会去查客户端配置或打误导性日志）</li>
     *   <li>{@link #MODE_FORCE}：未配置抛 RuntimeException——force 语义要求 OCR 必须可用</li>
     *   <li>{@link #MODE_AUTO}：未配置返回 null（调用方走纯 PDFBox 降级），并 warn 日志</li>
     * </ul>
     */
    public static Farm2LlmClientInter resolveClientForMode(OcrOptions opts) {
        // 自守：never 模式压根不该走到 OCR 路径；此处 short-circuit，避免误传时打出
        // "OCR_MODE=never 但未配置视觉模型客户端" 这种反直觉的告警。
        if (MODE_NEVER.equals(opts.mode)) {
            return null;
        }
        Farm2LlmClientInter client = OcrByLlmUtils.resolveImgClient(opts.clientId);
        if (client == null) {
            if (MODE_FORCE.equals(opts.mode)) {
                throw new RuntimeException("OCR_MODE=force 但未配置 IMG_U 视觉模型客户端");
            }
            log.warn("[PdfOcr] OCR_MODE={} 但未配置 IMG_U 视觉模型客户端，将降级为纯 PDFBox 抽取", opts.mode);
        }
        return client;
    }

    /**
     * 单页 OCR：渲染 → 视觉模型；任何异常都收敛为"单页失败"由上层熔断计数决定去留。
     * <p><b>关于中断：</b>{@link OcrByLlmUtils#ocrImage} 只声明 {@link java.io.IOException}——
     * 内部把中断信号包装成 unchecked 异常。上层应通过 {@link Thread#isInterrupted()} 感知外部 cancel。</p>
     */
    public static OcrPageResult tryOcrPage(PDFRenderer renderer, int oneBasedPage, int dpi,
                                           Farm2LlmClientInter client, String prompt, int timeoutSec) {
        BufferedImage img = null;
        try {
            img = renderer.renderImageWithDPI(oneBasedPage - 1, dpi, ImageType.RGB);
            String text = OcrByLlmUtils.ocrImage(client, img, prompt, timeoutSec);
            return OcrPageResult.ok(StringUtils.defaultString(text));
        } catch (Exception e) {
            // 包括 CloseTalkException / AiProcessingInterruptedException / RuntimeException("AI 调用超时") 及其它 IO
            log.error("[PdfOcr] OCR 页 {} 失败: {}", oneBasedPage, e.getMessage(), e);
            return OcrPageResult.fail(e);
        } finally {
            if (img != null) {
                img.flush();
            }
        }
    }

    // ---------------- 工具方法 ----------------

    private static String getParam(Map<String, ConvertorParam> params, String key, String defaultValue) {
        if (params == null) {
            return defaultValue;
        }
        ConvertorParam p = params.get(key);
        if (p == null || StringUtils.isBlank(p.getValue())) {
            return defaultValue;
        }
        return p.getValue();
    }

    private static int parseIntSafe(String s, int defaultValue) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ---------------- 运行时选项 ----------------

    /**
     * OCR 相关参数的运行时解析结果。抽出容器避免上层方法参数列表过长。
     *
     * <p>解析层容忍缺失/非法参数，通过 clamp/默认值收敛到合法区间——{@link #validateParams} 会在管理端阻挡非法值，
     * 而这里的宽容是为了兼容"历史流程反序列化 / 编程式 Map 直传"这类不走 validateParams 的路径。</p>
     */
    public static final class OcrOptions {
        public final String mode;
        public final int minChars;
        public final int dpi;
        public final String clientId;
        public final String prompt;
        public final int timeoutSec;
        public final int totalBudgetSec;
        public final int maxConsecutiveFails;

        private OcrOptions(String mode, int minChars, int dpi, String clientId, String prompt,
                           int timeoutSec, int totalBudgetSec, int maxConsecutiveFails) {
            this.mode = mode;
            this.minChars = minChars;
            this.dpi = dpi;
            this.clientId = clientId;
            this.prompt = prompt;
            this.timeoutSec = timeoutSec;
            this.totalBudgetSec = totalBudgetSec;
            this.maxConsecutiveFails = maxConsecutiveFails;
        }

        public static OcrOptions from(Map<String, ConvertorParam> params) {
            String rawMode = getParam(params, P_OCR_MODE, MODE_NEVER).trim().toLowerCase();
            String mode;
            // 未知值一律降回 never——自我防御，避免绕过 validateParams 的调用链
            if (MODE_NEVER.equals(rawMode) || MODE_AUTO.equals(rawMode) || MODE_FORCE.equals(rawMode)) {
                mode = rawMode;
            } else {
                log.warn("[PdfOcr] 未知 OCR_MODE={} 回退为 never", rawMode);
                mode = MODE_NEVER;
            }

            int minChars = Math.max(1,
                    parseIntSafe(getParam(params, P_OCR_MIN_CHARS, String.valueOf(DEFAULT_MIN_CHARS)), DEFAULT_MIN_CHARS));
            int dpi = clamp(parseIntSafe(getParam(params, P_OCR_DPI, String.valueOf(DEFAULT_DPI)), DEFAULT_DPI),
                    DPI_MIN, DPI_MAX);
            String clientId = getParam(params, P_CLIENTID, "AUTO");
            String prompt = getParam(params, P_PROMPTS, OcrByLlmUtils.DEFAULT_PROMPT);
            int timeoutSec = Math.max(1,
                    parseIntSafe(getParam(params, P_OCR_TIMEOUT_SEC, String.valueOf(DEFAULT_TIMEOUT_SEC)), DEFAULT_TIMEOUT_SEC));
            int totalBudget = Math.max(0,
                    parseIntSafe(getParam(params, P_OCR_TOTAL_BUDGET_SEC, String.valueOf(DEFAULT_TOTAL_BUDGET_SEC)), DEFAULT_TOTAL_BUDGET_SEC));
            int maxFails = Math.max(1,
                    parseIntSafe(getParam(params, P_OCR_MAX_CONSECUTIVE_FAILS, String.valueOf(DEFAULT_MAX_CONSECUTIVE_FAILS)),
                            DEFAULT_MAX_CONSECUTIVE_FAILS));
            return new OcrOptions(mode, minChars, dpi, clientId, prompt, timeoutSec, totalBudget, maxFails);
        }
    }

    /** 单页 OCR 结果——success + text/error 两态，避免把错误串写入语料。 */
    public static final class OcrPageResult {
        public final boolean success;
        public final String text;
        public final Throwable error;

        private OcrPageResult(boolean success, String text, Throwable error) {
            this.success = success;
            this.text = text;
            this.error = error;
        }

        public static OcrPageResult ok(String text) {
            return new OcrPageResult(true, text, null);
        }

        public static OcrPageResult fail(Throwable e) {
            return new OcrPageResult(false, null, e);
        }
    }
}
