package org.farm2.deploy.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 目录大小统计与人类可读格式化（打包总结展示用）。
 */
class FileCopyUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void dirSizeSumsRegularFiles() throws IOException {
        Files.write(tempDir.resolve("a.bin"), new byte[1000]);
        Path sub = Files.createDirectories(tempDir.resolve("sub"));
        Files.write(sub.resolve("b.bin"), new byte[24]);
        assertEquals(1024, FileCopyUtils.dirSize(tempDir));
        assertEquals(2, FileCopyUtils.fileCount(tempDir));
    }

    @Test
    void dirSizeMissingDirIsZero() {
        assertEquals(0, FileCopyUtils.dirSize(tempDir.resolve("nope")));
        assertEquals(0, FileCopyUtils.fileCount(tempDir.resolve("nope")));
    }

    @Test
    void formatSizeHumanReadable() {
        assertEquals("512 B", FileCopyUtils.formatSize(512));
        assertEquals("1.0 KB", FileCopyUtils.formatSize(1024));
        assertEquals("1.5 MB", FileCopyUtils.formatSize(1024 * 1024 + 512 * 1024));
        assertEquals("2.0 GB", FileCopyUtils.formatSize(2L * 1024 * 1024 * 1024));
    }
}
