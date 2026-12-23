package org.farm2.perf.archive.dto;

import lombok.Data;

/** 单表归档预览；不包含任何服务器文件路径。 */
@Data
public class ArchiveTablePreview {
    private String tableName;
    private long rowCount;
    /** KEEP=在线保留，CLEAN=完整入包后在线清理 */
    private String onlineAction;

    public ArchiveTablePreview() {
    }

    public ArchiveTablePreview(String tableName, long rowCount, String onlineAction) {
        this.tableName = tableName;
        this.rowCount = rowCount;
        this.onlineAction = onlineAction;
    }
}
