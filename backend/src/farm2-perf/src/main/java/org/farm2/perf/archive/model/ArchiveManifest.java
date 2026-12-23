package org.farm2.perf.archive.model;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 周期离线归档包总清单。 */
@Data
public class ArchiveManifest {
    private int formatVersion;
    private String archivePackId;
    private String cycleId;
    private String cycleName;
    private String createdAt;
    private String createdBy;
    private List<ArchiveEntry> entries = new ArrayList<>();
}
