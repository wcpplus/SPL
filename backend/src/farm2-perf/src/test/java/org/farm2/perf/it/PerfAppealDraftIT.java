package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.constant.PerfAppealConstants;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.dao.PerfRsnapshotChunkMapper;
import org.farm2.perf.domain.PerfAppeal;
import org.farm2.perf.domain.PerfRsnapshotChunk;
import org.farm2.perf.service.impl.PerfResultSnapshotService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3c 真库 IT：草稿保存条件 UPDATE 对撞与大草稿分块全链（施工方案 §5.3）。
 *
 * <p>mock 测不到的库级语义：①saveDraft 四谓词同句（本人＋2/3 态＋EDITREV）的 0 行/1 行分流；
 * ②A→B→A 旧编辑版本被拒（DRAFTEDITREV 只增不复用）；③非属主/终态/1 态谓词；
 * ④超过 16MB 草稿分块保存、SHA-256 校验读回与旧 SNAPID 作用域 GC。
 * 全部夹具随 session rollback 与 @AfterEach 物理清理双保险，零残留。
 */
class PerfAppealDraftIT extends AbstractPerfIT {

    private static final String NOW = "20261124150000";

    /**
     * 插一条工单（ASTATE/RESOLVERKEY/DRAFTEDITREV/WORKGUARD 可指定）。
     * 同 sheet 至多一条 WORKGUARD='1'（uk_perf_appeal_work 多 NULL 共存），1 态待受理单必须传 null。
     */
    private void insertWritableAppeal(String id, String astate, String resolverKey,
                                      int draftEditRev, String workguard) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "CYCLEID,SHEETID,OBJKEY,OBJNAME,REASON,SOURCE,ASTATE,RESOLVERKEY,DEADLINE,"
                + "DRAFTEDITREV,VERSIONID,WORKGUARD) VALUES (?,?,?,?,?,'1',"
                + "?,?,?,?,?,?,?,?,?,?,'NONE',?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261124100000");
            ps.setString(3, "20261124100000");
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, TEST_CYCLE);
            ps.setString(7, TEST_SHEET);
            ps.setString(8, LOGIN);
            ps.setString(9, "IT被测人");
            ps.setString(10, "IT 申诉理由");
            ps.setString(11, PerfAppealConstants.SOURCE_SELF);
            ps.setString(12, astate);
            ps.setString(13, resolverKey);
            ps.setString(14, "20991231235959");
            ps.setInt(15, draftEditRev);
            ps.setString(16, workguard);
            ps.executeUpdate();
        }
    }

    @Test
    void saveDraftFirstSaveFlipsStateAndRejectsStaleEditRev() throws SQLException {
        String id = itId("DR01");
        insertWritableAppeal(id, PerfAppealConstants.ASTATE_ASSIGNED, LOGIN, 0,
                PerfAppealConstants.WORKGUARD_ON);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            //首存：2→3、EDITREV 0→1、DRAFTREV 续命为 3
            assertEquals(1, mapper.saveDraft(id, LOGIN, 0, "{\"schemaVersion\":1}", 3, NOW, LOGIN));
            PerfAppeal after = mapper.findById("PERF_APPEAL", id);
            assertEquals(PerfAppealConstants.ASTATE_HANDLING, after.getAstate());
            assertEquals(1, after.getDrafteditrev());
            assertEquals(3, after.getDraftrev());
            assertEquals(NOW, after.getDrafttime());
            //ABA：旧 editRev=0 迟到保存必须 0 行，库里版本仍是 1
            assertEquals(0, mapper.saveDraft(id, LOGIN, 0, "{\"schemaVersion\":1,\"x\":2}", 3, NOW, LOGIN));
            assertEquals(1, mapper.findById("PERF_APPEAL", id).getDrafteditrev());
            //当前 editRev=1 续存成功，版本到 2、DRAFTREV 重盖为 5
            assertEquals(1, mapper.saveDraft(id, LOGIN, 1, "{\"schemaVersion\":1,\"x\":2}", 5, NOW, LOGIN));
            PerfAppeal second = mapper.findById("PERF_APPEAL", id);
            assertEquals(2, second.getDrafteditrev());
            assertEquals(5, second.getDraftrev());
            //他人登录名 0 行，属主谓词挡死
            assertEquals(0, mapper.saveDraft(id, "intruder", 2, "{}", 5, NOW, "intruder"));
            session.rollback();
        }
    }

    @Test
    void saveDraftRejectsTerminalAndPendingStates() throws SQLException {
        String finished = itId("DR02");
        String terminated = itId("DR03");
        String pending = itId("DR04");
        //终态单 WORKGUARD 已释放（生产作废/办结路径都会置 NULL）
        insertWritableAppeal(finished, PerfAppealConstants.ASTATE_FINISHED, LOGIN, 1, null);
        insertWritableAppeal(terminated, PerfAppealConstants.ASTATE_TERMINATED, LOGIN, 1, null);
        //1 态无处理人（RESOLVERKEY=NONE），无修改通道
        insertWritableAppeal(pending, PerfAppealConstants.ASTATE_PENDING,
                PerfAppealConstants.NONE, 0, null);
        try (SqlSession session = openSession()) {
            PerfAppealMapper mapper = session.getMapper(PerfAppealMapper.class);
            assertEquals(0, mapper.saveDraft(finished, LOGIN, 1, "{}", 3, NOW, LOGIN));
            assertEquals(0, mapper.saveDraft(terminated, LOGIN, 1, "{}", 3, NOW, LOGIN));
            assertEquals(0, mapper.saveDraft(pending, PerfAppealConstants.NONE, 0, "{}", 3, NOW, LOGIN));
            session.rollback();
        }
    }

    @Test
    void largeDraftOver16MbChunksRoundTripAndScopedGc() throws SQLException {
        String appealId = itId("DR05");
        insertWritableAppeal(appealId, PerfAppealConstants.ASTATE_HANDLING, LOGIN, 0,
                PerfAppealConstants.WORKGUARD_ON);
        try (SqlSession session = openSession()) {
            PerfRsnapshotChunkMapper chunkMapper = session.getMapper(PerfRsnapshotChunkMapper.class);
            PerfRsnapshotChunkDao chunkDao = new PerfRsnapshotChunkDao();
            ReflectionTestUtils.setField(chunkDao, "mapper", chunkMapper);
            PerfResultSnapshotService snapshotService = new PerfResultSnapshotService(chunkDao);

            //16MB+ 草稿（ASCII 字符，字节数=字符数），单块上限 1MB，必须拆成 17 块
            char[] big = new char[16 * 1024 * 1024 + 1024];
            java.util.Arrays.fill(big, 'a');
            Map<String, Object> draft = new LinkedHashMap<>();
            draft.put("sheetId", TEST_SHEET);
            draft.put("payload", new String(big));
            String firstMeta = snapshotService.save(
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId,
                    Map.of(PerfAppealConstants.DRAFT_SNAPSHOT_KEY, draft));
            String firstSnapId = com.alibaba.fastjson2.JSON.parseObject(firstMeta)
                    .getJSONObject(PerfAppealConstants.DRAFT_SNAPSHOT_KEY).getString("snapId");
            List<PerfRsnapshotChunk> firstChunks = chunkMapper.listBySnapId(firstSnapId);
            assertTrue(firstChunks.size() >= 17, "16MB 草稿应拆成至少 17 块，实际 " + firstChunks.size());
            //read 内部做块号连续性/字节数/SHA-256 三重校验；canonicalJson 会按 Map 键字典序规范化，
            //故解析回对象比对内容（大 payload 逐字相等）而非 JSON 字符串
            String roundTrip = snapshotService.read(firstMeta, PerfAppealConstants.DRAFT_SNAPSHOT_KEY);
            com.alibaba.fastjson2.JSONObject restored = com.alibaba.fastjson2.JSON.parseObject(roundTrip);
            assertEquals(TEST_SHEET, restored.getString("sheetId"));
            assertEquals(draft.get("payload"), restored.getString("payload"));

            //续存：第二份快照落库后，旧 SNAPID 按 APPEAL+工单双属主谓词 GC，新块不受影响
            String secondMeta = snapshotService.save(
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId,
                    Map.of(PerfAppealConstants.DRAFT_SNAPSHOT_KEY, draft));
            String secondSnapId = com.alibaba.fastjson2.JSON.parseObject(secondMeta)
                    .getJSONObject(PerfAppealConstants.DRAFT_SNAPSHOT_KEY).getString("snapId");
            assertNotEquals(firstSnapId, secondSnapId);
            int deleted = chunkDao.deleteBySnapIdScoped(firstSnapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, appealId);
            assertTrue(deleted >= 17);
            assertEquals(0, chunkMapper.listBySnapId(firstSnapId).size());
            assertTrue(chunkMapper.listBySnapId(secondSnapId).size() >= 17);
            //属主不匹配时 GC 0 行，防误删他单/日志留档块
            assertEquals(0, chunkDao.deleteBySnapIdScoped(secondSnapId,
                    PerfAppealConstants.SNAPSHOT_OWNER_KIND_APPEAL, itId("OTHER")));
            session.rollback();
        }
        //复查回滚后零残留（同 raw 连接，rollback 的 session 内容不应可见）
        try (PreparedStatement ps = rawConnection().prepareStatement(
                "SELECT COUNT(1) FROM PERF_RSNAPSHOT_CHUNK WHERE OWNERID=?")) {
            ps.setString(1, appealId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals(0, rs.getInt(1));
            }
        }
    }
}
