package org.farm2.perf.archive;

import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;

import java.io.File;
import java.util.List;
import java.util.Map;

/** 一个周期需要离盘的附件归属、元数据和本地文件。 */
public record ArchiveAttachmentBundle(List<ResourceFileRegiste> registrations,
                                      List<ResourceFile> resources,
                                      Map<String, File> files,
                                      long totalBytes) {
    public ArchiveAttachmentBundle {
        registrations = List.copyOf(registrations);
        resources = List.copyOf(resources);
        files = Map.copyOf(files);
    }

    public int fileCount() {
        return resources.size();
    }
}
