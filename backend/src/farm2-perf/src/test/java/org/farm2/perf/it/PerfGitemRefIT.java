package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfGitemMapper;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 指标"方案引用"真库 IT：验证生产 Mapper 的两条只读统计 SQL。
 *
 * <p>不起 Spring，原生 JDBC 插最小夹具（项目/评价组/挂接），经生产 Mapper 验证：
 * ①COUNT(DISTINCT PROJECTID) 方案去重口径（同方案多组挂接只算 1）；
 * ②STATE='0' 禁用挂接不计、指标间互不串数（uk(GROUPID,INDID) 物理唯一，同组造不出第二行）；
 * ③联表清单的方案×组扁平行顺序（方案 CTIME 倒序、组 SORTCODE 升序）与发布态透传。
 * 连不上真库时由 {@link AbstractPerfIT} 假设性跳过，不制造假红。
 */
class PerfGitemRefIT extends AbstractPerfIT {

    private static final String TS = "20261209100000";

    @Test
    void refCountAndProjectRowsFollowDistinctAndStateRules() throws SQLException {
        String p1 = itId("PR1");
        String p2 = itId("PR2");
        String g1 = itId("GP1");
        String g2 = itId("GP2");
        String g3 = itId("GP3");
        String g4 = itId("GP4");
        String indA = itId("INA");
        String indB = itId("INB");
        String indNone = itId("NON");
        try {
            //P1 先建（CTIME 早），P2 后建（CTIME 晚）→清单里 P2 应排前
            insertProject(p1, "it_pk1", "IT方案甲", "1", "20261101100000");
            insertProject(p2, "it_pk2", "IT方案乙", "0", TS);
            insertGroup(g1, p1, "g1", "IT环评组", "2", 1);
            insertGroup(g2, p1, "g2", "IT共评组", "4", 2);
            insertGroup(g3, p2, "g3", "IT环评组B", "2", 1);
            //G4 专挂 STATE='0' 禁用行（同组同指标物理 uk 唯一，禁用态只能换组造）
            insertGroup(g4, p1, "g4", "IT禁用行组", "2", 3);
            //INDA：P1 两组 + P2 一组共 3 处有效挂接；G4 上 1 行 STATE='0' 不计入任何统计
            insertGitem(itId("GI1"), p1, g1, indA, "1", 1);
            insertGitem(itId("GI2"), p1, g2, indA, "1", 2);
            insertGitem(itId("GI3"), p2, g3, indA, "1", 1);
            insertGitem(itId("GI0"), p1, g4, indA, "0", 9);
            //INDB：仅 P2 一组
            insertGitem(itId("GI4"), p2, g3, indB, "1", 2);

            try (SqlSession session = openSession()) {
                PerfGitemMapper mapper = session.getMapper(PerfGitemMapper.class);

                //①批量计数：INDA 去重后 2 个方案，INDB 1 个；未挂接的指标不出现在结果 Map
                Map<String, Integer> counts = toIntMap(
                        mapper.countRefProjectsByIndIds(List.of(indA, indB, indNone)));
                assertEquals(2, counts.get(indA));
                assertEquals(1, counts.get(indB));
                assertFalse(counts.containsKey(indNone));

                //②清单扁平行：INDA 3 行（G4 的 STATE='0' 行被滤），P2 因 CTIME 晚排前；P1 内按组位次 G1→G2
                List<Map<String, Object>> rows = mapper.findRefProjectRows(indA);
                assertEquals(3, rows.size());
                assertEquals(p2, rows.get(0).get("PROJECTID"));
                assertEquals("IT方案乙", rows.get(0).get("PROJECTNAME"));
                assertEquals("0", rows.get(0).get("PUBSTATE"));
                assertEquals(g3, rows.get(0).get("GROUPID"));
                assertEquals(p1, rows.get(1).get("PROJECTID"));
                assertEquals("1", rows.get(1).get("PUBSTATE"));
                assertEquals(g1, rows.get(1).get("GROUPID"));
                assertEquals("2", rows.get(1).get("GROUPTYPE"));
                assertEquals(p1, rows.get(2).get("PROJECTID"));
                assertEquals(g2, rows.get(2).get("GROUPID"));
                assertEquals("4", rows.get(2).get("GROUPTYPE"));

                //③无引用指标返空表（不报错）
                assertTrue(mapper.findRefProjectRows(indNone).isEmpty());
                session.rollback();
            }
        } finally {
            //自清：挂接→组→项目（夹具 ID 全带 ITR3A 前缀，LIKE 兜底防半道断言失败残留）
            deleteByPrefix("DELETE FROM PERF_GITEM WHERE ID LIKE ?");
            deleteByPrefix("DELETE FROM PERF_GROUP WHERE ID LIKE ?");
            deleteByPrefix("DELETE FROM PERF_PROJECT WHERE ID LIKE ?");
        }
    }

    private void deleteByPrefix(String sql) throws SQLException {
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, ID_PREFIX + "%");
            ps.executeUpdate();
        }
    }

    private static Map<String, Integer> toIntMap(List<Map<String, Object>> rows) {
        Map<String, Integer> map = new HashMap<>();
        for (Map<String, Object> row : rows) {
            map.put(row.get("INDID").toString(), ((Number) row.get("REFCOUNT")).intValue());
        }
        return map;
    }

    /** 最小项目行：审计五列齐，其余 NOT NULL 列吃表默认值 */
    private void insertProject(String id, String prokey, String name, String pubstate, String ctime)
            throws SQLException {
        String sql = "INSERT INTO PERF_PROJECT (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PUBSTATE,"
                + "PROKEY,NAME) VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, ctime);
            ps.setString(3, ctime);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "1");
            ps.setString(7, pubstate);
            ps.setString(8, prokey);
            ps.setString(9, name);
            ps.executeUpdate();
        }
    }

    private void insertGroup(String id, String projectId, String grpkey, String name,
                             String groupType, int sortcode) throws SQLException {
        String sql = "INSERT INTO PERF_GROUP (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,"
                + "PARENTID,TREECODE,SORTCODE,GRPKEY,NAME,GROUPTYPE) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, "1");
            ps.setString(7, projectId);
            ps.setString(8, "NONE");
            ps.setString(9, id);
            ps.setInt(10, sortcode);
            ps.setString(11, grpkey);
            ps.setString(12, name);
            ps.setString(13, groupType);
            ps.executeUpdate();
        }
    }

    private void insertGitem(String id, String projectId, String groupId, String indId,
                             String state, int sortcode) throws SQLException {
        String sql = "INSERT INTO PERF_GITEM (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,PROJECTID,"
                + "GROUPID,INDID,SORTCODE) VALUES (?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection().prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, TS);
            ps.setString(3, TS);
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, state);
            ps.setString(7, projectId);
            ps.setString(8, groupId);
            ps.setString(9, indId);
            ps.setInt(10, sortcode);
            ps.executeUpdate();
        }
    }
}
