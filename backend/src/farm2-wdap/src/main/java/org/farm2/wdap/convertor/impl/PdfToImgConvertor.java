package org.farm2.wdap.convertor.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.validation.Farm2ValidUtils;
import org.farm2.base.validation.ValidType;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.wdap.convertor.filemode.impl.ImgsFileMode;
import org.farm2.wdap.convertor.filemode.impl.PdfFileMode;
import org.farm2.wdap.convertor.filemode.impl.ResourceFileMode;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.convertor.inter.FileConvertorInter;
import org.farm2.wdap.convertor.utils.ConvertResult;
import org.farm2.wdap.convertor.utils.ConvertUtils;
import org.farm2.wdap.convertor.utils.ConvertorParam;
import org.farm2.wdap.domain.WdapConvertor;
import org.farm2.wdap.utils.ThumbnailUtils;
import org.farm2.wdap.utils.WdapJsonLogs;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
public class PdfToImgConvertor implements FileConvertorInter {
    public static final String MIN_DIR_NAME = "imgs-min";
    public static final String MAX_DIR_NAME = "imgs-max";

    static {
        //注册转换器实现类
        ConvertUtils.registImpl((new PdfToImgConvertor()).getClass());
    }

    @Override
    public List<ConvertorParam> getParams() {
        List<ConvertorParam> paras = new ArrayList<>();
        paras.add(new ConvertorParam("dpi", "转换DPI", "每英寸内包含的点数,打印所需的PDF文件通常需要较高DPI（如300 DPI或更高）而用于屏幕显示的PDF文件，72 DPI或96 DPI往往就足够了", "96", ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam("img-max-width", "缩略图宽度", "图片册左侧缩略图大小，默认150", "150", ConvertorParam.TYPE_NUMBER));
        paras.add(new ConvertorParam("img-min-width", "详情图宽度", "图片册右侧详情图大小，默认1000", "1000", ConvertorParam.TYPE_NUMBER));
        return paras;
    }

    @Override
    public String getTitle() {
        return "PDF转图片";
    }

    @Override
    public String getNote() {
        return "PDF转图片";
    }

    @Override
    public ConvertResult runConvert(ResourceFile resourcefile, FileModel filemodel, WdapConvertor convertor,
                                    Map<String, ConvertorParam> params, Map<String, Object> flowContext, ResourceFileServiceInter resourceFileServiceImpl) {

        File pdfFile = filemodel.getFile(resourcefile, resourceFileServiceImpl);
        ImgsFileMode imgsFileMode = new ImgsFileMode();
        FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE, getTitle() + "...");

        // 创建输出目录
        File outputDir = imgsFileMode.getDir(resourcefile, resourceFileServiceImpl);
        if (!outputDir.exists()) {
            outputDir.mkdirs();
        }

        // MIN/MAX 目录
        File minDir = new File(outputDir.getParent(), MIN_DIR_NAME);
        File maxDir = new File(outputDir.getParent(), MAX_DIR_NAME);
        minDir.mkdirs();
        maxDir.mkdirs();

        int dpi = Math.min(200, Integer.parseInt(params.get("dpi").getValue()));
        int minWidth = Integer.parseInt(params.get("img-max-width").getValue());
        int maxWidth = Integer.parseInt(params.get("img-min-width").getValue());

        try (PDDocument document = PDDocument.load(pdfFile)) {
            PDFRenderer pdfRenderer = new PDFRenderer(document);
            int pageSize = document.getNumberOfPages();

            for (int page = 0; page < pageSize; page++) {
                FarmProcessUtils.setProcess(resourcefile.getId(), FarmProcessTypeEnum.CONVERT_EXFILE,
                        getTitle() + " (" + (page + 1) + "/" + pageSize + ") by " + dpi + "...");
                try {
                    // 渲染页面到指定DPI
                    BufferedImage fullImage = pdfRenderer.renderImageWithDPI(page, dpi, ImageType.RGB);
                    String fileName = "image-" + String.format("%04d", page + 1) + ".png";
                    // 保存原图
                    File originalFile = new File(outputDir, fileName);
                    ImageIO.write(fullImage, "png", originalFile);
                    // 缩放并保存 MIN 图
                    BufferedImage minImg = ThumbnailUtils.resize(fullImage, minWidth);
                    ImageIO.write(minImg, "png", new File(minDir, fileName));
                    // 缩放并保存 MAX 图
                    BufferedImage maxImg = ThumbnailUtils.resize(fullImage, maxWidth);
                    ImageIO.write(maxImg, "png", new File(maxDir, fileName));
                    // 显式释放内存（帮助 GC）
                    fullImage.flush();
                    minImg.flush();
                    maxImg.flush();
                } catch (IOException e) {
                    // 单页渲染/写盘失败：先落堆栈到日志，再往上抛。
                    // 上层 WdapFlowRunner 的 catch 只写 message，如果这里不打堆栈，
                    // 具体是哪一页、什么 IO 原因就永远看不到了。
                    log.error("PDF 转图片失败: resourceFileId={}, page={}/{}, dpi={}",
                            resourcefile.getId(), page + 1, pageSize, dpi, e);
                    throw new RuntimeException(e);
                }
            }
        } catch (IOException e) {
            // PDF 加载失败：文件损坏 / 加密 / 磁盘 IO 等。同样先记堆栈再抛。
            log.error("加载 PDF 失败: resourceFileId={}, file={}", resourcefile.getId(), pdfFile, e);
            throw new RuntimeException("Failed to load PDF: " + pdfFile, e);
        }

        ConvertResult result = new ConvertResult(true);
        result.addFileModel(imgsFileMode.getKey());
        return result;
    }


    @Override
    public List<FileModel> getSourceFileModel() {
        List<FileModel> list = new ArrayList<>();
        list.add(new ResourceFileMode());
        list.add(new PdfFileMode());
        return list;
    }

    @Override
    public FileModel getTargetFileModel() {
        return new ImgsFileMode();
    }

    @Override
    public void valideParams(List<ConvertorParam> params) {
        for (ConvertorParam param : params) {
            Farm2ValidUtils.valid(param.getValue(), ValidType.pInteger, false, true, param.getTitle());
        }
    }
}
