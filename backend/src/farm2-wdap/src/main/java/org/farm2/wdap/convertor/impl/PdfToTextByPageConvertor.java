package org.farm2.wdap.convertor.impl;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.web.domain.TextParagraph;
import org.farm2.wdap.convertor.filemode.impl.PageTextFileMode;
import org.farm2.wdap.convertor.filemode.impl.PdfFileMode;
import org.farm2.wdap.convertor.filemode.impl.ResourceFileMode;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.convertor.inter.FileConvertorInter;
import org.farm2.wdap.convertor.utils.ConvertResult;
import org.farm2.wdap.convertor.utils.ConvertUtils;
import org.farm2.wdap.convertor.utils.ConvertorParam;
import org.farm2.wdap.convertor.utils.PdfOcrSupport;
import org.farm2.wdap.convertor.utils.PdfOcrSupport.OcrOptions;
import org.farm2.wdap.convertor.utils.PdfOcrSupport.OcrPageResult;
import org.farm2.wdap.domain.WdapConvertor;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * PDF → 按页 JSON 文本转换器（每页输出独立 page_XXXX.json）。
 *
 * <p><b>两阶段流程：</b></p>
 * <ol>
 *   <li>快路径：PDFBox 逐页抽取原生文本层。</li>
 *   <li>OCR 兜底：按 {@link PdfOcrSupport#P_OCR_MODE} 决定是否对文本层过少（或全部）的页面
 *       渲染成图片后走视觉模型识别。</li>
 * </ol>
 *
 * <p><b>与 {@link PdfToTextConvertor} 的关系：</b>参数元数据、模式判定、单页 OCR、参数校验统一在
 * {@link PdfOcrSupport}；本类只承担"每页写一个 JSON 文件"这一职责。</p>
 *
 * <p><b>分页语义下的降级策略（与整篇版差异）：</b></p>
 * <ul>
 *   <li>{@code never}：完全等价于历史逐页 stripper 行为，输出内容字节级一致。</li>
 *   <li>连续 {@code OCR_MAX_CONSECUTIVE_FAILS} 页 OCR 失败：<b>触发页起</b>停止 OCR，改用 PDFBox 文本层
 *       （不重写已 OCR 成功的页 —— 分页输出是"边写边落"的，重头再来会导致文件已存在的语义混乱）。</li>
 *   <li>{@code auto} 模式下单页 OCR 失败（未触发熔断）：fallback 到该页 PDFBox 文本层，
 *       避免把已有原生文本层丢成空串。{@code force} 模式下失败仍写空串（force 语义不信任文本层）。</li>
 *   <li>累计耗时超预算：停止后续 OCR，剩余页只用 PDFBox 文本层（若某页文本层为空，则该页 JSON 的 text 为空串）。</li>
 * </ul>
 *
 * <p><b>写出契约：</b>{@link TextParagraph} 结构未变；OCR 成功时把识别文本填入 {@code text}，
 * 长度取 {@code text.length()}，下游消费方对"文本来源是 PDFBox 还是 OCR"无感。</p>
 */
@Slf4j
public class PdfToTextByPageConvertor implements FileConvertorInter {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    static {
        ConvertUtils.registImpl(new PdfToTextByPageConvertor().getClass());
    }

    @Override
    public List<ConvertorParam> getParams() {
        return PdfOcrSupport.buildParams();
    }

    @Override
    public String getTitle() {
        return "PDF转分页JSON文本";
    }

    @Override
    public String getNote() {
        return "将PDF每一页提取为独立的JSON文本文件（page_0001.json, page_0002.json...）；可选对扫描版页面走视觉模型OCR兜底";
    }

    @Override
    public ConvertResult runConvert(
            ResourceFile resourcefile,
            FileModel filemodel,
            WdapConvertor convertor,
            Map<String, ConvertorParam> params,
            Map<String, Object> flowContext,
            ResourceFileServiceInter resourceFileServiceImpl) {

        File pdfFile = filemodel.getFile(resourcefile, resourceFileServiceImpl);
        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");

        OcrOptions opts = OcrOptions.from(params);

        // 获取目标目录：text_pages/
        PageTextFileMode textFileMode = new PageTextFileMode();
        File textPagesDir = textFileMode.getDir(resourcefile, resourceFileServiceImpl);
        if (!textPagesDir.exists()) {
            textPagesDir.mkdirs();
        }

        try (PDDocument document = PDDocument.load(pdfFile)) {
            int totalPages = document.getNumberOfPages();

            if (PdfOcrSupport.MODE_NEVER.equals(opts.mode)) {
                // 快路径：完全等价于历史逐页 stripper 行为，字节级兼容
                extractWithoutOcr(document, totalPages, textPagesDir, resourcefile.getId());
            } else {
                extractWithOcr(document, totalPages, textPagesDir, opts, resourcefile.getId());
            }
        } catch (IOException e) {
            throw new RuntimeException("PDF文本提取失败: " + pdfFile.getAbsolutePath(), e);
        }

        ConvertResult result = new ConvertResult(true);
        result.addFileModel(textFileMode.getKey());
        return result;
    }

    /** never 模式的原实现——逐页 stripper 直接落盘 */
    private void extractWithoutOcr(PDDocument document, int totalPages, File textPagesDir, String resourceFileId)
            throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        for (int pageNumber = 1; pageNumber <= totalPages; pageNumber++) {
            FarmProcessUtils.setProcess(resourceFileId, FarmProcessTypeEnum.CONVERT_EXFILE,
                    getTitle() + " (" + pageNumber + "/" + totalPages + ")");
            stripper.setStartPage(pageNumber);
            stripper.setEndPage(pageNumber);
            String pageText = stripper.getText(document);
            writePageJson(textPagesDir, pageNumber, pageText == null ? "" : pageText);
        }
    }

    /**
     * auto/force 模式：逐页判断是否走 OCR，失败/超预算后剩余页只写 PDFBox 文本层。
     *
     * <p><b>与 {@link PdfToTextConvertor} 的差异：</b>分页写文件不能"整篇重算"，因此
     * 连续失败熔断后<b>触发页起的所有页</b>只走 PDFBox，已 OCR 成功页保留其结果，避免与磁盘状态冲突。</p>
     *
     * <p><b>单页 OCR 失败的处理（重要）：</b></p>
     * <ul>
     *   <li>{@code auto} 模式下失败：fallback 到 {@code pageText}——原文本层是 PDFBox 官方产物，
     *       不算错误信息，即使不够 {@code OCR_MIN_CHARS} 阈值也比丢成空串好，避免"OCR 抖动一次导致该页在下游被当成空白页"。</li>
     *   <li>{@code force} 模式下失败：写空串——force 语义是"完全不信任文本层"，此时写文本层等于违反用户意图。</li>
     *   <li>无论哪种模式，失败都记入 {@code consecutiveFails}；连续达到阈值即置 {@code ocrAbandoned=true}，
     *       从熔断触发页的<b>下一页</b>起彻底不再调用 OCR（触发页本身已按上面规则处理过）。</li>
     * </ul>
     *
     * <p><b>阻断优先级：</b>{@code ocrAbandoned}（熔断）优先于 {@code budgetExhausted}（预算）；
     * 熔断后即使预算尚未耗尽，也不再触发 budgetExhausted 分支——但两者最终 fallback 走向一致，
     * 无功能差异，此处仅提醒未来若二者行为分化时需要注意时序。</p>
     */
    private void extractWithOcr(PDDocument document, int totalPages, File textPagesDir,
                                OcrOptions opts, String resourceFileId) throws IOException {
        Farm2LlmClientInter client = PdfOcrSupport.resolveClientForMode(opts);
        // auto 模式下未配置客户端：完全降级为纯 PDFBox 逐页输出
        if (client == null) {
            extractWithoutOcr(document, totalPages, textPagesDir, resourceFileId);
            return;
        }

        PDFTextStripper stripper = new PDFTextStripper();
        PDFRenderer renderer = null; // 懒加载：所有页都有文本层时无需构造

        int consecutiveFails = 0;
        long budgetMillis = opts.totalBudgetSec * 1000L;
        long ocrStart = System.currentTimeMillis();
        boolean budgetExhausted = false;
        boolean ocrAbandoned = false; // 熔断后置 true，剩余页只走 PDFBox

        for (int i = 1; i <= totalPages; i++) {
            // 外部 cancel 在下一页开始处最先响应
            if (Thread.currentThread().isInterrupted()) {
                throw new RuntimeException("[PdfToTextByPage] OCR 被中断于第 " + i + " 页");
            }

            FarmProcessUtils.setProcess(resourceFileId, FarmProcessTypeEnum.CONVERT_EXFILE,
                    getTitle() + " (" + i + "/" + totalPages + ")");

            stripper.setStartPage(i);
            stripper.setEndPage(i);
            String pageText = stripper.getText(document);
            String pageTextSafe = pageText == null ? "" : pageText;
            String pageTextTrim = pageTextSafe.trim();

            boolean wantOcr = PdfOcrSupport.MODE_FORCE.equals(opts.mode)
                    || (PdfOcrSupport.MODE_AUTO.equals(opts.mode) && pageTextTrim.length() < opts.minChars);
            boolean canOcr = wantOcr && !budgetExhausted && !ocrAbandoned;

            String finalText;
            if (canOcr) {
                FarmProcessUtils.setProcess(resourceFileId, FarmProcessTypeEnum.CONVERT_EXFILE,
                        getTitle() + " OCR (" + i + "/" + totalPages + ")");
                if (renderer == null) {
                    renderer = new PDFRenderer(document);
                }
                OcrPageResult r = PdfOcrSupport.tryOcrPage(renderer, i, opts.dpi, client, opts.prompt, opts.timeoutSec);
                if (r.success) {
                    finalText = r.text;
                    consecutiveFails = 0;
                } else {
                    // auto 模式下 fallback 到文本层（PDFBox 原生产物，非错误信息；至少不比抖动前更差）；
                    // force 模式下写空——force 语义是不信任文本层，此时写文本层违反用户意图
                    if (PdfOcrSupport.MODE_AUTO.equals(opts.mode)) {
                        finalText = pageTextSafe;
                    } else {
                        finalText = "";
                    }
                    consecutiveFails++;
                    if (consecutiveFails >= opts.maxConsecutiveFails) {
                        log.warn("[PdfToTextByPage] 连续 {} 页 OCR 失败，触发页起改用 PDFBox 文本层", consecutiveFails);
                        ocrAbandoned = true;
                    }
                }

                long ocrElapsed = System.currentTimeMillis() - ocrStart;
                if (!budgetExhausted && budgetMillis > 0 && ocrElapsed > budgetMillis) {
                    budgetExhausted = true;
                    log.warn("[PdfToTextByPage] 整篇 OCR 累计耗时 {}s 超过预算 {}s，剩余 {} 页只用 PDFBox 文本层",
                            ocrElapsed / 1000, opts.totalBudgetSec, totalPages - i);
                }
            } else if (wantOcr) {
                // 需要 OCR 但预算/熔断阻断——退回 PDFBox 文本层（若为空则写空串）
                finalText = pageTextSafe;
            } else {
                // 文本层足够，直接用
                finalText = pageTextSafe;
            }

            writePageJson(textPagesDir, i, finalText);
        }
    }

    /** 生成 page_XXXX.json 并落盘。文件名/JSON 结构与历史实现一致，下游消费方无感。 */
    private void writePageJson(File textPagesDir, int pageNumber, String text) {
        TextParagraph paragraph = new TextParagraph(pageNumber, text.length(), text);
        String fileName = String.format("page_%04d.json", pageNumber);
        Path jsonFilePath = Paths.get(textPagesDir.toURI()).resolve(fileName);
        File jsonFile = jsonFilePath.toFile();
        String jsonString = toJson(paragraph);
        Farm2FileUtils.writeToFile(jsonString, jsonFile);
    }

    @Override
    public List<FileModel> getSourceFileModel() {
        return List.of(new PdfFileMode(), new ResourceFileMode());
    }

    @Override
    public FileModel getTargetFileModel() {
        return new PageTextFileMode();
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {
        PdfOcrSupport.validateParams(params);
    }

    private static String toJson(Object obj) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSON序列化失败", e);
        }
    }
}
