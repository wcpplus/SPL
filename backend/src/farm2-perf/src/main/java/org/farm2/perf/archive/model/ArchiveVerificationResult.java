package org.farm2.perf.archive.model;

import java.nio.file.Path;

/** 独立复读、逐条校验通过后的归档包及整包 SHA-256。 */
public record ArchiveVerificationResult(Path path, ArchiveManifest manifest, String packageHash) {
}
