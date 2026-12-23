package org.farm2.perf.archive.dto;

import lombok.Data;

/** 归档完成结果；不回传 ARCHPACKPATH。 */
@Data
public class ArchiveResult {
    private String cycleId;
    private String archivePackId;
    private String archiveTime;
    private String packageHash;
    private long totalExportRows;
    private long totalCleanRows;
    private long attachmentCount;
    private long attachmentBytes;

    public ArchiveResult(String cycleId, String archivePackId, String archiveTime, String packageHash,
                         long totalExportRows, long totalCleanRows, long attachmentCount, long attachmentBytes) {
        this.cycleId = cycleId;
        this.archivePackId = archivePackId;
        this.archiveTime = archiveTime;
        this.packageHash = packageHash;
        this.totalExportRows = totalExportRows;
        this.totalCleanRows = totalCleanRows;
        this.attachmentCount = attachmentCount;
        this.attachmentBytes = attachmentBytes;
    }
}
