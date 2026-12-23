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
 * 图片册模型
 */
@Slf4j
public class ImgsFileMode implements FileModel {
    static {
        FileModelUtils.registFileModel(new ImgsFileMode());
    }

    @Override
    public String getKey() {
        return "IMGS_FILE";
    }

    @Override
    public String getTitle() {
        return "图片册文件夹";
    }

    @Override
    public String getNote() {
        return "有多个图片组成展示一个附件";
    }

    @Override
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("imgs");
        // imgs 目录尚未生成（PDF/PPT 转图片未完成、被清理、无权限）时返回空列表，
        // 与本类 3-arg 重载的降级语义保持一致。
        if (!path.toFile().isDirectory()) {
            // 告警便于排查"该有的图片册去哪了"；调用方拿到空列表会显示无预览
            log.warn("图片册目录不存在, fileId={}, path={}", resourceFile.getId(), path);
            return new ArrayList<>();
        }
        return Farm2FileUtils.getSortedFiles(path);
    }

    @Override
    public File getDir(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("imgs");
        return path.toFile();
    }

    @Override
    public File getFile(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl) {
        File viewPath = resourceFileServiceImpl.getExDirPath(resourceFile);
        Path path = Paths.get(viewPath.toURI()).resolve("imgs");
        File dir = path.toFile();
        // 图片册目录可能尚未生成（PDF/PPT 转图片未完成、目录被清理、或没有读权限），
        // 此时 listFiles() 返回 null；原实现在此 NPE 会把整条搜索结果拖垮，这里降级返回占位文件。
        File[] files = dir.isDirectory() ? dir.listFiles() : null;
        if (files != null && files.length > 0) {
            return files[0];
        }
        // 走到这里说明目录不可读或目录里没有图；告警保留可观测性，调用方会拿到一个不存在的占位路径
        log.warn("图片册首图不可用, fileId={}, path={}", resourceFile.getId(), path);
        return path.resolve("img." + resourceFile.getExname()).toFile();
    }

    /**
     * 获得缩略图
     *
     * @param resourceFile
     * @param resourceFileServiceImpl
     * @param type                    缩略图类型   0:小,2:大
     * @return
     */
    public List<File> getFiles(ResourceFile resourceFile, ResourceFileServiceInter resourceFileServiceImpl, String type) {
        // type 0(小缩略图)/2(大缩略图) 当前实现都返回 imgs 目录下的分页原图；真正的 min/max 缩略图
        // 由 PdfToImgConvertor 输出到独立的 min/max 目录、由下载链路另行读取，此处不区分。
        // 目录缺失（转图未完成/被清理/无权限）属于业务上正常的"暂无预览"，由 2 参重载 warn 并返回空列表，
        // 这里不再对其打 error+堆栈；try/catch 仅兜住 SecurityException 等真正意外的系统级错误。
        try {
            return getFiles(resourceFile, resourceFileServiceImpl);
        } catch (Exception e) {
            log.error("获取图片册文件失败, fileId={}",
                    resourceFile == null ? null : resourceFile.getId(), e);
            return new ArrayList<>();
        }
    }
}
