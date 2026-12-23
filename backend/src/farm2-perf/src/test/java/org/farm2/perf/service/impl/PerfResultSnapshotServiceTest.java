package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfResultSnapshotServiceTest {

    @Mock
    private PerfRsnapshotChunkDao chunkDao;

    @Test
    void splitUtf8_supportsOver16MbWithoutBreakingCharacters() {
        String raw = "中😀".repeat(3 * 1024 * 1024);
        assertTrue(raw.getBytes(StandardCharsets.UTF_8).length > 16 * 1024 * 1024);

        List<String> chunks = PerfResultSnapshotService.splitUtf8(raw);

        assertTrue(chunks.size() > 16);
        assertEquals(raw, String.join("", chunks));
        for (String chunk : chunks) {
            assertTrue(chunk.getBytes(StandardCharsets.UTF_8).length <= 1024 * 1024);
            assertTrue(!Character.isLowSurrogate(chunk.charAt(0)));
            assertTrue(!Character.isHighSurrogate(chunk.charAt(chunk.length() - 1)));
        }
    }

    @Test
    void saveAndRead_checksWholePayloadAndDetectsCorruption() {
        PerfResultSnapshotService service = new PerfResultSnapshotService(chunkDao);
        List<PerfRsnapshotChunk> stored = new ArrayList<>();
        doAnswer(invocation -> {
            PerfRsnapshotChunk row = invocation.getArgument(0);
            //模拟真实 SuperDao.insert 的字段清洗，确保 ASCII 转义后摘要不漂移。
            org.farm2.base.utils.FarmEmojiUtils.emojiHandle(row);
            stored.add(row);
            return null;
        }).when(chunkDao).insert(org.mockito.ArgumentMatchers.any());
        when(chunkDao.listBySnapId(anyString())).thenAnswer(invocation -> stored.stream()
                .filter(row -> invocation.getArgument(0).equals(row.getSnapid())).toList());
        Map<String, Object> input = Map.of("text", "中😀".repeat(400000));

        String meta = service.save("VERSION", "v1", Map.of("AFTERINPUT", input));
        String restored = service.read(meta, "AFTERINPUT");

        assertEquals(input.get("text"), com.alibaba.fastjson2.JSON.parseObject(restored).getString("text"));
        stored.get(0).setContent("broken");
        assertThrows(RuntimeException.class, () -> service.read(meta, "AFTERINPUT"));
    }
}
