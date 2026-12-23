package org.farm2.perf.archive;

import org.farm2.base.parameter.FarmParameterInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PerfArchiveDirectoryResolverTest {
    @TempDir
    Path tempDir;

    private final FarmParameterInter parameters = mock(FarmParameterInter.class);
    private final PerfArchiveDirectoryResolver resolver = new PerfArchiveDirectoryResolver(parameters);

    @Test
    void createPathsAndPublish_staysInsideConfiguredRoot() throws Exception {
        configure(tempDir.toString());
        ArchivePackagePaths paths = resolver.createPaths("CYCLE_1");
        assertEquals(tempDir.toRealPath(), paths.root());
        assertTrue(paths.finalFile().startsWith(paths.root()));
        assertTrue(paths.temporaryFile().startsWith(paths.root()));
        assertNotEquals(paths.temporaryFile(), paths.finalFile());

        Files.writeString(paths.temporaryFile(), "archive");
        resolver.publish(paths.temporaryFile(), paths.finalFile());
        assertEquals("archive", Files.readString(paths.finalFile()));
        assertTrue(Files.notExists(paths.temporaryFile()));
    }

    @Test
    void requireRoot_rejectsBlankRelativeAndMissingDirectory() {
        configure(" ");
        assertThrows(IllegalStateException.class, resolver::requireRoot);
        configure("relative/archive");
        assertThrows(IllegalStateException.class, resolver::requireRoot);
        configure(tempDir.resolve("missing").toString());
        assertThrows(IllegalStateException.class, resolver::requireRoot);
    }

    @Test
    void createPaths_rejectsUnsafeCycleId() {
        configure(tempDir.toString());
        assertThrows(IllegalArgumentException.class, () -> resolver.createPaths("../escape"));
        assertThrows(IllegalArgumentException.class, () -> resolver.createPaths("CYCLE/1"));
    }

    @Test
    void requireUsableSpace_rejectsClearlyInsufficientEstimate() {
        configure(tempDir.toString());
        Path root = resolver.requireRoot();
        assertThrows(IllegalStateException.class,
                () -> resolver.requireUsableSpace(root, Long.MAX_VALUE));
    }

    private void configure(String value) {
        when(parameters.getStringParameter(PerfArchiveDirectoryResolver.PARAM_ARCHIVE_DIR)).thenReturn(value);
    }
}
