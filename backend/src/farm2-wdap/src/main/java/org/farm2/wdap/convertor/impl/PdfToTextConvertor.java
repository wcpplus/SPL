package org.farm2.wdap.convertor.impl;

import com.farm2.llm.client.inter.Farm2LlmClientInter;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.wdap.convertor.filemode.impl.PdfFileMode;
import org.farm2.wdap.convertor.filemode.impl.ResourceFileMode;
import org.farm2.wdap.convertor.filemode.impl.TextFileMode;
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
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * PDF → 纯文本转换器（整篇合并为单个 text.txt）。
 *
 * <p><b>两阶段流程：</b></p>
 * <ol>
 *   <li>快路径：PDFBox 逐页抽取原生文本层。</li>
 *   <li>OCR 兜底：按 {@link PdfOcrSupport#P_OCR_MODE} 决定是否对文本层过少（或全部）的页面
 *       渲染成图片后走视觉模型识别。</li>
 * </ol>
 *
 * <p><b>OCR 相关参数、模式判定、降级/熔断规则统一在 {@link PdfOcrSupport}，
 * 与 {@link PdfToTextByPageConvertor} 共用；本类只承担"整篇拼接输出"这一职责。</b></p>
 *
 * <p><b>边界与假设：</b></p>
 * <ul>
 *   <li>默认 {@code OCR_MODE=never}——旧行为保持不变，字节级对齐历史输出。</li>
 *   <li>{@code auto} 判定条件：单页文本层 trim 后长度 &lt; {@code OCR_MIN_CHARS}。</li>
 *   <li>{@code force} 时若视觉模型未配置直接失败；{@code auto} 时未配置降级为纯 PDFBox。</li>
 *   <li>单页 OCR 失败仅写空串占位（避免污染下游语料/检索），并记录到日志。</li>
 *   <li>连续 {@code OCR_MAX_CONSECUTIVE_FAILS} 页失败视为模型侧不可用，整篇降级为纯 PDFBox
 *       （前面已 OCR 的结果丢弃，重新走 PDFBox 输出，保证整体文本一致性）。</li>
 *   <li>整篇 OCR 总耗时超过 {@code OCR_TOTAL_BUDGET_SEC} 后停止后续 OCR、剩余页写空。</li>
 *   <li>外部通过 {@link Thread#interrupt()} cancel 时，主循环在下一页开始处检测到并抛异常整篇中止。</li>
 * </ul>
 */
@Slf4j
public class PdfToTextConvertor implements FileConvertorInter {

    static {
        //注册转换器实现类
        ConvertUtils.registImpl(PdfToTextConvertor.class);
    }

    @Override
    public List<ConvertorParam> getParams() {
        return PdfOcrSupport.buildParams();
    }

    @Override
    public String getTitle() {
        return "PDF文件转文本";
    }

    @Override
    public String getNote() {
        return "将pdf文件转换为文本文件；可选对扫描版页面走视觉模型OCR兜底";
    }

    @Override
    public ConvertResult runConvert(ResourceFile resourcefile, FileModel filemodel, WdapConvertor convertor, Map<String, ConvertorParam> params, Map<String, Object> flowContext, ResourceFileServiceInter resourceFileServiceImpl) {
        File pdfFile = filemodel.getFile(resourcefile, resourceFileServiceImpl);
        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");

        OcrOptions opts = OcrOptions.from(params);

        //----------------------------------------------------
        TextFileMode textFileMode = new TextFileMode();
        File textdir = textFileMode.getDir(resourcefile, resourceFileServiceImpl);
        File textFile = Paths.get(textdir.toURI()).resolve("text.txt").toFile();

        try (PDDocument document = PDDocument.load(pdfFile)) {
            String text;
            if (PdfOcrSupport.MODE_NEVER.equals(opts.mode)) {
                // 快路径：完全等价于历史实现，保证字节级兼容
                text = new PDFTextStripper().getText(document);
            } else {
                text = extractWithOcr(document, opts, resourcefile.getId());
            }
            Farm2FileUtils.writeToFile(text, textFile);
        } catch (IOException e) {
            throw new RuntimeException("Failed to extract text from PDF: " + e.getMessage(), e);
        }
        //-----------------------------------------------------
        ConvertResult result = new ConvertResult(true);
        result.addFileModel(new TextFileMode().getKey());
        return result;
    }

    /**
     * 逐页抽取 + OCR 兜底。
     * <p><b>降级链：</b>
     * <ol>
     *   <li>客户端解析失败 → force 抛异常；auto 退纯 PDFBox。</li>
     *   <li>连续 N 页失败 → 整篇改走纯 PDFBox，前面已 OCR 的结果丢弃。</li>
     *   <li>累计耗时超预算 → 停止后续 OCR，剩余页写空。</li>
     * </ol>
     * </p>
     */
    private String extractWithOcr(PDDocument document, OcrOptions opts, String resourceFileId) throws IOException {
        Farm2LlmClientInter client = PdfOcrSupport.resolveClientForMode(opts);
        if (client == null) {
            // auto 模式下未配置客户端——降级为纯 PDFBox
            return new PDFTextStripper().getText(document);
        }

        int totalPages = document.getNumberOfPages();
        PDFTextStripper stripper = new PDFTextStripper();
        PDFRenderer renderer = null; // 懒加载：所有页都有文本层时无需构造
        StringBuilder sink = new StringBuilder(totalPages * 512);

        int consecutiveFails = 0;
        long budgetMillis = opts.totalBudgetSec * 1000L;
        long ocrStart = System.currentTimeMillis();
        long ocrElapsed = 0L;
        boolean budgetExhausted = false;

        for (int i = 1; i <= totalPages; i++) {
            // 外部 cancel（future.cancel(true) → Thread.interrupt）在这里最先响应
            if (Thread.currentThread().isInterrupted()) {
                throw new RuntimeException("[PdfToText] OCR 被中断于第 " + i + " 页");
            }

            FarmProcessUtils.setProcess(resourceFileId, FarmProcessTypeEnum.CONVERT_EXFILE,
                    getTitle() + " (" + i + "/" + totalPages + ")...");

            stripper.setStartPage(i);
            stripper.setEndPage(i);
            String pageText = stripper.getText(document);
            String pageTextTrim = pageText == null ? "" : pageText.trim();

            boolean needOcr = PdfOcrSupport.MODE_FORCE.equals(opts.mode)
                    || (PdfOcrSupport.MODE_AUTO.equals(opts.mode) && pageTextTrim.length() < opts.minChars);

            if (needOcr && budgetExhausted) {
                // 预算耗尽后剩余页写空占位；日志已在触发点记录过一次，这里不重复打
                sink.append("");
            } else if (needOcr) {
                FarmProcessUtils.setProcess(resourceFileId, FarmProcessTypeEnum.CONVERT_EXFILE,
                        getTitle() + " OCR (" + i + "/" + totalPages + ")...");
                if (renderer == null) {
                    renderer = new PDFRenderer(document);
                }
                OcrPageResult r = PdfOcrSupport.tryOcrPage(renderer, i, opts.dpi, client, opts.prompt, opts.timeoutSec);

                if (r.success) {
                    sink.append(r.text);
                    consecutiveFails = 0;
                } else {
                    // 失败仅日志，不把错误信息写入语料——避免污染下游向量化/检索
                    sink.append("");
                    consecutiveFails++;
                    if (consecutiveFails >= opts.maxConsecutiveFails) {
                        log.warn("[PdfToText] 连续 {} 页 OCR 失败，整篇降级为纯 PDFBox 输出",
                                consecutiveFails);
                        return new PDFTextStripper().getText(document);
                    }
                }

                ocrElapsed = System.currentTimeMillis() - ocrStart;
                if (!budgetExhausted && budgetMillis > 0 && ocrElapsed > budgetMillis) {
                    budgetExhausted = true;
                    log.warn("[PdfToText] 整篇 OCR 累计耗时 {}s 超过预算 {}s，剩余 {} 页留空",
                            ocrElapsed / 1000, opts.totalBudgetSec, totalPages - i);
                }
            } else {
                sink.append(pageText == null ? "" : pageText);
            }

            // OCR 分支的输出不保证以换行结尾，统一在此补齐避免相邻页粘连
            if (sink.length() > 0 && sink.charAt(sink.length() - 1) != '\n') {
                sink.append('\n');
            }
        }
        return sink.toString();
    }

    @Override
    public List<FileModel> getSourceFileModel() {
        return List.of(new PdfFileMode(), new ResourceFileMode());
    }

    @Override
    public FileModel getTargetFileModel() {
        return new TextFileMode();
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {
        PdfOcrSupport.validateParams(params);
    }
}
