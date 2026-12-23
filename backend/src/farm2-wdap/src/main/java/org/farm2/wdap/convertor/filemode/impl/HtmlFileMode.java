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
import java.util.List;

@Slf4j
public class HtmlFileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new HtmlFileMode());
    }

    @Override
    public String getKey() {
        return "HTML_FILE";
    }

    @Override
    public String getTitle() {
        return "HTML文件";
    }

    @Override
    public String getNote() {
        return "HTML文件";
    }

    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        files.add(getFile(resourceFile, resourceFileServiceImpl));
        return files;
    }

    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("html");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        // 获取基础扩展目录
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        // 构造标准 HTML 路径：exDir/html/file.html
        Path htmlDir = exDir.toPath().resolve("html");
        Path htmlFile = htmlDir.resolve("file.html");
        // 尝试创建 html 目录（幂等，安全）
        try {
            Files.createDirectories(htmlDir);
        } catch (IOException e) {
            log.warn("Unable to create HTML directory: {}", htmlDir, e);
            // 即使失败，仍返回目标路径（由调用方处理）
        }
        return htmlFile.toFile();
    }
}
