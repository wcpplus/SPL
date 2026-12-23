package org.farm2.perf.archive.model;

import java.nio.file.Path;

/** 写入结束但尚未完成独立校验的归档包。 */
public record ArchiveWriteResult(Path path, ArchiveManifest manifest) {
}
