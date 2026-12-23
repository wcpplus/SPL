package org.farm2.wdap.convertor.filemode.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.utils.FileModelUtils;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * PDF每页文本模型：将PDF每一页提取为一个 JSON 文件（如 page_0001.json, page_0002.json...），
 * 每个文件序列化自 {@code TextParagraph(sort, size, text)}。命名规则与
 * {@code PdfToTextByPageConvertor.writePageJson} 严格一致，以便 {@link #getFiles} 的字典序等价于页序。
 */
@Slf4j
public class PageTextFileMode implements FileModel {

    static {
        FileModelUtils.registFileModel(new PageTextFileMode());
    }

    @Override
    public String getKey() {
        return "PAGE_TEXT";
    }

    @Override
    public String getTitle() {
        return "每页文本";
    }

    @Override
    public String getNote() {
        return "文档每一页被提取为独立的文本文件，用于全文检索或展示";
    }

    /**
     * 获取所有文本文件（按页码排序）
     * <p>text_pages 目录尚未生成（PDF 转文本未完成、被清理、无权限）时返回空列表，
     * 与本类 3-arg 重载的降级语义保持一致；调用方应自行处理"暂无文本"的情形。</p>
     */
    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path textPagesDir = Paths.get(viewPath.toURI()).resolve("text_pages");
        if (!textPagesDir.toFile().isDirectory()) {
            // 目录缺失：可能是 PDF 转文本未完成、被清理或无权限；告警便于排查"该有的文本页去哪了"
            log.warn("每页文本目录不存在, fileId={}, path={}", resourceFile.getId(), textPagesDir);
            return new ArrayList<>();
        }
        return Farm2FileUtils.getSortedFiles(textPagesDir);
    }

    /**
     * 获取文本文件所在目录
     */
    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path textPagesDir = Paths.get(viewPath.toURI()).resolve("text_pages");
        return textPagesDir.toFile();
    }

    /**
     * 获取第一个文本文件（用于快速预览）
     */
    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = getFiles(resourceFile, resourceFileServiceImpl);
        if (!files.isEmpty()) {
            return files.get(0);
        }
        // 若无文件，返回一个默认占位文件路径（不会自动创建）
        // 命名与 PdfToTextByPageConvertor.writePageJson 的 "page_%04d.json" 保持一致，
        // 避免调用方误以为存在一份 .txt 文件——历史注释中的 page_1.txt 是过时残留。
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path defaultFile = Paths.get(viewPath.toURI())
                .resolve("text_pages")
                .resolve("page_0001.json");
        return defaultFile.toFile();
    }

    /**
     * 兼容缩略图接口（文本无缩略图，统一返回全部文本文件）
     *
     * @param type 缩略图类型（"0"小/"2"大），此处忽略
     */
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl, String type) {
        try {
            return getFiles(resourceFile, resourceFileServiceImpl);
        } catch (Exception e) {
            log.error("获取PDF页面文本文件失败，resourceId: {}", resourceFile.getId(), e);
            return new ArrayList<>();
        }
    }
}