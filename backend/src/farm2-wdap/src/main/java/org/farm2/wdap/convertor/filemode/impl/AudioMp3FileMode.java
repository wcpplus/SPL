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
 * Mp3音频文件
 */
@Slf4j
public class AudioMp3FileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new AudioMp3FileMode());
    }

    @Override
    public String getKey() {
        return "AUDIO_MP3_FILE";
    }

    @Override
    public String getTitle() {
        return "Mp3音频文件";
    }

    @Override
    public String getNote() {
        return "Mp3音频文件";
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
        Path path = Paths.get(viewPath.toURI()).resolve("audio");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        // 获取基础扩展目录
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        // 构造标准音频文件路径：exDir/audio/audio.mp3
        Path audioDir = exDir.toPath().resolve("audio");
        Path audioFile = audioDir.resolve("audio.mp3");
        // 尝试创建 audio 目录（幂等操作，安全）
        try {
            Files.createDirectories(audioDir);
        } catch (IOException e) {
            log.warn("Unable to create audio directory: {}", audioDir, e);
            // 即使创建失败，仍返回目标路径（由调用方决定是否写入）
        }
        return audioFile.toFile();
    }
}
