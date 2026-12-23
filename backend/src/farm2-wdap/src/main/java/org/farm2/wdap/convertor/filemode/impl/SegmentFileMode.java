package org.farm2.wdap.convertor.filemode.impl;

import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.web.domain.TextParagraph;
import org.farm2.wdap.convertor.filemode.inter.FileModel;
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
 * 段落
 */
@Slf4j
public class SegmentFileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new SegmentFileMode());
    }

    public static void main(String[] args) {
        String path = "D:\\temp\\farm2files\\wdap\\tempdir\\2025\\02\\14\\16\\b8599f8ae5c141448558df25d8fd9ee2\\segment\\segment.json";

        List<TextParagraph> paras = getTextParagraphs(new File(path));
    }


    /**
     * 从文件读取所有分段文本
     *
     * @param jsonFile
     * @return
     */
    public static List<TextParagraph> getTextParagraphs(File jsonFile) {
        try {
            String json = Farm2FileUtils.readText(jsonFile);
            List<TextParagraph> paragraphs = new ArrayList<>();
            List<JSONObject> list = FarmJsons.toBean(json, List.class);
            for (JSONObject obj : list) {
                paragraphs.add(FarmJsons.toBean(obj.toString(), TextParagraph.class));
            }
            return paragraphs;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public String getKey() {
        return "SEGMENT_FILE";
    }

    @Override
    public String getTitle() {
        return "段落文件";
    }

    @Override
    public String getNote() {
        return "分段为JSON数组格式[{sort:number,text:string}]";
    }

    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("segment");
        return Arrays.stream(path.toFile().listFiles()).toList();
    }

    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        List<File> files = new ArrayList<>();
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("segment");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        // 获取基础扩展目录
        File exDir = resourceFileServiceImpl.getExDirPath(resourceFile);
        // 构造 segment 目录和标准文件路径：exDir/segment/segment.json
        Path segmentDir = exDir.toPath().resolve("segment");
        Path segmentFile = segmentDir.resolve("segment.json");
        // 尝试创建 segment 目录（幂等操作）
        try {
            Files.createDirectories(segmentDir);
        } catch (IOException e) {
            log.warn("Unable to create segment directory: {}", segmentDir, e);
            // 即使失败，仍返回目标路径（由调用方决定是否写入）
        }
        return segmentFile.toFile();
    }
}
