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

/**
 * 多媒体MP4视频文
 */
@Slf4j
public class VideoMp4FileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new VideoMp4FileMode());
    }

    @Override
    public String getKey() {
        return "VIDEO_MP4_FILE";
    }

    @Override
    public String getTitle() {
        return "Mp4视频文件";
    }

    @Override
    public String getNote() {
        return "通常为H264格式的MP4文件";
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
        Path path = Paths.get(viewPath.toURI()).resolve("video");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path videoDir = exDir.toPath().resolve("video");
        Path videoFile = videoDir.resolve("video.mp4");
        // 尝试创建目录（记录异常但不中断流程）
        try {
            Files.createDirectories(videoDir);
        } catch (IOException e) {
            // 根据业务重要性选择：记录日志 / 抛异常 / 忽略
            log.warn("Unable to create video directory: {}", videoDir, e);
        }
        return videoFile.toFile();
    }
}
