package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import org.farm2.perf.utils.PerfSha256Utils;
import org.farm2.tools.db.commons.FarmUUID;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** P5 大快照统一分块存储：单块不超过 1MB，读取校验块号、总字节数和 SHA-256。 */
@Component
public class PerfResultSnapshotService {

    private static final int CHUNK_BYTES = 1024 * 1024;
    private final PerfRsnapshotChunkDao chunkDao;

    public PerfResultSnapshotService(PerfRsnapshotChunkDao chunkDao) {
        this.chunkDao = chunkDao;
    }

    /** 一次保存多份逻辑快照，返回可写入 rversion.SNAPJSON 的定位与摘要。 */
    public String save(String ownerKind, String ownerId, Map<String, ?> snapshots) {
        Map<String, Object> metas = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : snapshots.entrySet()) {
            String json = storageJson(entry.getValue());
            String snapId = FarmUUID.getUUID32();
            List<String> chunks = splitUtf8(json);
            for (int i = 0; i < chunks.size(); i++) {
                PerfRsnapshotChunk row = new PerfRsnapshotChunk();
                FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
                row.setId(FarmUUID.getUUID32());
                row.setSnapid(snapId);
                row.setOwnerkind(ownerKind);
                row.setOwnerid(ownerId);
                row.setChunkno(i + 1);
                row.setContent(chunks.get(i));
                chunkDao.insert(row);
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("snapId", snapId);
            meta.put("byteSize", json.getBytes(StandardCharsets.UTF_8).length);
            meta.put("chunkCount", chunks.size());
            meta.put("sha256", PerfSha256Utils.sha256Hex(json));
            metas.put(entry.getKey(), meta);
        }
        return JSON.toJSONString(metas);
    }

    /** 按 SNAPJSON 中某个键读取并校验完整快照。 */
    public String read(String snapJson, String key) {
        JSONObject metas = JSON.parseObject(snapJson);
        JSONObject meta = metas == null ? null : metas.getJSONObject(key);
        if (meta == null) {
            throw new RuntimeException("快照定位缺失：" + key);
        }
        String snapId = meta.getString("snapId");
        List<PerfRsnapshotChunk> rows = chunkDao.listBySnapId(snapId);
        int expectedChunks = meta.getIntValue("chunkCount");
        if (rows.size() != expectedChunks) {
            throw new RuntimeException("快照块数不完整：" + key);
        }
        StringBuilder json = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).getChunkno() == null || rows.get(i).getChunkno() != i + 1) {
                throw new RuntimeException("快照块号不连续：" + key);
            }
            json.append(rows.get(i).getContent());
        }
        String raw = json.toString();
        if (raw.getBytes(StandardCharsets.UTF_8).length != meta.getLongValue("byteSize")
                || !meta.getString("sha256").equals(PerfSha256Utils.sha256Hex(raw))) {
            throw new RuntimeException("快照内容摘要不一致：" + key);
        }
        return raw;
    }

    /**
     * 非 BMP 字符统一转为 JSON  surrogate 转义。SuperDao 的 emoji 清洗不会改变 ASCII 内容，
     * MySQL utf8 也可原样保存；读取方经 JSON.parse 可还原原字符。
     */
    static String storageJson(Object value) {
        String canonical = PerfSha256Utils.canonicalJson(value);
        StringBuilder out = new StringBuilder(canonical.length());
        for (int i = 0; i < canonical.length();) {
            int cp = canonical.codePointAt(i);
            if (cp <= 0xffff) {
                out.appendCodePoint(cp);
            } else {
                for (char unit : Character.toChars(cp)) {
                    out.append(String.format("\\u%04x", (int) unit));
                }
            }
            i += Character.charCount(cp);
        }
        return out.toString();
    }

    static List<String> splitUtf8(String raw) {
        if (raw.isEmpty()) {
            return List.of("");
        }
        List<String> out = new ArrayList<>();
        int offset = 0;
        while (offset < raw.length()) {
            int end = offset;
            int bytes = 0;
            while (end < raw.length()) {
                int cp = raw.codePointAt(end);
                int cpBytes = cp <= 0x7f ? 1 : cp <= 0x7ff ? 2 : cp <= 0xffff ? 3 : 4;
                if (bytes + cpBytes > CHUNK_BYTES) {
                    break;
                }
                bytes += cpBytes;
                end += Character.charCount(cp);
            }
            out.add(raw.substring(offset, end));
            offset = end;
        }
        return out;
    }
}
