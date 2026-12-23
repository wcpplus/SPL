package org.farm2.perf.archive.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 周期归档预览。 */
@Data
public class ArchivePreview {
    private String cycleId;
    private String cycleName;
    private String projectId;
    private String projectName;
    private int archiveRev;
    private boolean canArchive;
    private List<String> blockers = new ArrayList<>();
    private long unfinishedInterviewCount;
    private long attachmentCount;
    private long attachmentRegistrationCount;
    private long attachmentBytes;
    private long totalExportRows;
    private long totalCleanRows;
    private List<ArchiveTablePreview> tables = new ArrayList<>();
}
