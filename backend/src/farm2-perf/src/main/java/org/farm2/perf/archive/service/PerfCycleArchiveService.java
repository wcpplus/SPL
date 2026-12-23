package org.farm2.perf.archive.service;

import org.farm2.perf.archive.dto.ArchivePreview;
import org.farm2.perf.archive.dto.ArchiveResult;

/** 已发布周期不可逆归档。 */
public interface PerfCycleArchiveService {
    ArchivePreview preview(String cycleId);

    ArchiveResult archive(String cycleId);
}
