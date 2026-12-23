package org.farm2.auth.face;

import org.farm2.auth.service.ParameterServiceInter;
import org.farm2.tools.files.Farm2FileUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** 归档目录空白初始化：复用附件路径能力，但不覆盖用户自定义目录。 */
class FarmParameterArchivePathTest {
    private static final String KEY = "farm2.config.perf.cycle.archive.dir";
    @TempDir
    Path tempDir;

    @Test
    void blankValue_initializesDefaultArchiveDirectory() {
        ParameterServiceInter parameterService = mock(ParameterServiceInter.class);
        FarmParameter parameter = parameterWithValue(" ");
        ReflectionTestUtils.setField(parameter, "parameterServiceImpl", parameterService);
        try (MockedStatic<Farm2FileUtils> utils = mockStatic(Farm2FileUtils.class)) {
            utils.when(() -> Farm2FileUtils.getDefaultFileBasePath("perfArchive"))
                    .thenReturn(tempDir.toFile());
            ReflectionTestUtils.invokeMethod(parameter, "initParasFilePath", KEY, "perfArchive", true);
        }
        verify(parameterService).editParameterVal(eq(KEY), eq(tempDir.toString()), isNull());
    }

    @Test
    void customValue_isNeverOverwritten() {
        ParameterServiceInter parameterService = mock(ParameterServiceInter.class);
        FarmParameter parameter = parameterWithValue(tempDir.resolve("AUTO-BACKUP").toString());
        ReflectionTestUtils.setField(parameter, "parameterServiceImpl", parameterService);
        ReflectionTestUtils.invokeMethod(parameter, "initParasFilePath", KEY, "perfArchive", true);
        verify(parameterService, never()).editParameterVal(eq(KEY), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void legacyDefaultAutoSegment_stillInitializes() {
        ParameterServiceInter parameterService = mock(ParameterServiceInter.class);
        FarmParameter parameter = parameterWithValue("DEFAULT:AUTO");
        ReflectionTestUtils.setField(parameter, "parameterServiceImpl", parameterService);
        try (MockedStatic<Farm2FileUtils> utils = mockStatic(Farm2FileUtils.class)) {
            utils.when(() -> Farm2FileUtils.getDefaultFileBasePath("perfArchive"))
                    .thenReturn(tempDir.toFile());
            ReflectionTestUtils.invokeMethod(parameter, "initParasFilePath", KEY, "perfArchive", true);
        }
        verify(parameterService).editParameterVal(KEY, "DEFAULT:" + tempDir, null);
    }

    private FarmParameter parameterWithValue(String value) {
        return new FarmParameter() {
            @Override
            public String getStringParameter(String key) {
                return value;
            }
        };
    }
}
