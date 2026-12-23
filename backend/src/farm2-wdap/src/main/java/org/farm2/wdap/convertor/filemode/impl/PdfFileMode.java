package org.farm2.wdap.convertor.filemode.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
import org.farm2.wdap.convertor.utils.HiddenFileFilter;
import org.farm2.wdap.utils.FileModelUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Slf4j
public class PdfFileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new PdfFileMode());
    }

    @Override
    public String getKey() {
        return "PDF_FILE";
    }

    @Override
    public String getTitle() {
        return "pdf文件";
    }

    @Override
    public String getNote() {
        return "可以直接预览或下载";
    }

    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("pdf");
        return Arrays.stream(path.toFile().listFiles(new HiddenFileFilter())).toList();
    }

    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("pdf");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        // 获取基础扩展目录
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        // 构造 PDF 目录和文件路径：exDir/pdf/file.pdf
        Path pdfDir = exDir.toPath().resolve("pdf");
        Path pdfFile = pdfDir.resolve("file.pdf");
        // 尝试创建父目录（pdf 目录）
        try {
            Files.createDirectories(pdfDir);
        } catch (IOException e) {
            log.warn("Unable to create PDF directory: {}", pdfDir, e);
            // 不中断流程，仍返回目标文件路径
        }
        return pdfFile.toFile();
    }
}
