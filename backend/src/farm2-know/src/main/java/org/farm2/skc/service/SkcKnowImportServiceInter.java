package org.farm2.skc.service;

import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.nio.file.Path;
import java.util.List;

/**
 * 知识导入服务
 */
public interface SkcKnowImportServiceInter {

    /**
     * 获得知识文件的导入目录
     *
     * @return
     */
    public Path getKnowImportPath();

    /**
     * 开始扫描导入文件目录（主要获取文件数量）
     *
     * @return
     */
    public String startScanImportFiles();

    /**
     * 开始导入文件目录
     *
     * @return
     */
    public String startImportFiles();
}
