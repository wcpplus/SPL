package org.farm2.perf.archive;

import java.nio.file.Path;

/** 单次归档使用的根目录、临时包和最终包路径。 */
public record ArchivePackagePaths(Path root, Path temporaryFile, Path finalFile) {
}
