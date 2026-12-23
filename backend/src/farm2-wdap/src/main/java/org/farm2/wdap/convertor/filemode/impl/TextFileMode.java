package org.farm2.wdap.convertor.filemode.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.wdap.convertor.filemode.enums.ThumbnalEnum;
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

/**
 * 文本文件类型
 */
@Slf4j
public class TextFileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new TextFileMode());
    }

    @Override
    public String getKey() {
        return "TEXT_FILE";
    }

    @Override
    public String getTitle() {
        return "文本文件";
    }

    @Override
    public String getNote() {
        return "可以直接读取展示的文件类型";
    }

    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("text");
        return Arrays.stream(path.toFile().listFiles(new HiddenFileFilter())).toList();
    }

    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("text");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        // 获取基础扩展目录
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        // 构造 text 目录和文件路径：exDir/text/text.txt
        Path textDir = exDir.toPath().resolve("text");
        Path textFile = textDir.resolve("text.txt");
        // 尝试创建 text 目录（如已存在则无操作）
        try {
            Files.createDirectories(textDir);
        } catch (IOException e) {
            log.warn("Unable to create text directory: {}", textDir, e);
            // 即使创建失败，仍返回目标文件路径（调用方决定是否写入）
        }
        return textFile.toFile();
    }
}
