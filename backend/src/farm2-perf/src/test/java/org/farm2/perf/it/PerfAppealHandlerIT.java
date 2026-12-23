package org.farm2.perf.it;

import org.apache.ibatis.session.SqlSession;
import org.farm2.perf.dao.PerfAppealHandlerMapper;
import org.farm2.perf.domain.NameRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R3b 真库 IT：处理人解析 SQL 五语义（详设 §20.4，施工方案 §4.1 权限组件配套项）。
 *
 * <p>auth 四表夹具与生产 Mapper 查询在同一 SqlSession 连接内完成，结尾整体 rollback，
 * 不污染真实权限数据。验证：精确授权命中、TYPE=9 接口账号剔除、停用剔除、type=3 管理员隐式命中、
 * 中文逗号归一、通配符不收口、默认角色虚拟授权。
 */
class PerfAppealHandlerIT extends AbstractPerfIT {

    /** IT 专用动作键，与真实 perfAppeal.handle 授权隔离，断言不受环境数据影响 */
    private static final String TEST_KEY = "perfAppeal.handle.itR3b";
    private static final String DEFAULT_ROLE_KEY = "ITR3B-DEFAULT-ROLE";

    /**
     * auth 五表夹具物理清理（沿用本包 IT 基建既定纪律：连接池会话 rollback 不可靠，
     * 既有 IT 均靠 @AfterEach 物理清理）。所有夹具 ID 统一 ITR3A 前缀，用户登录名 itr3b_ 前缀。
     */
    @AfterEach
    void cleanAuthFixtures() throws SQLException {
        try (Statement st = rawConnection().createStatement()) {
            st.executeUpdate("DELETE FROM FARM2_AUTH_USERROLE WHERE ID LIKE 'ITR3A%'");
            st.executeUpdate("DELETE FROM FARM2_AUTH_ROLEACTION WHERE ID LIKE 'ITR3A%'");
            st.executeUpdate("DELETE FROM FARM2_AUTH_ACTIONS WHERE ID LIKE 'ITR3A%'");
            st.executeUpdate("DELETE FROM FARM2_AUTH_ROLE WHERE ID LIKE 'ITR3A%'");
            st.executeUpdate("DELETE FROM FARM2_LOCAL_USER WHERE ID LIKE 'ITR3A%'");
        }
    }

    @Test
    void holderPredicateImplementsFiveSemantics() throws SQLException {
        try (SqlSession session = openSession()) {
            Connection conn = session.getConnection();
            try {
                seedFixtures(conn);
                PerfAppealHandlerMapper mapper = session.getMapper(PerfAppealHandlerMapper.class);

                //无虚拟授权时：精确授权/管理员/中文逗号三语义命中，通配符不收口，无角色的 g 不命中
                List<NameRow> precise = mapper.findCandidates(TEST_KEY, List.of(), List.of());
                Set<String> preciseLogins = precise.stream()
                        .map(NameRow::getUserkey).collect(Collectors.toSet());
                assertTrue(preciseLogins.contains("itr3b_a"), "精确授权账号应命中");
                assertTrue(preciseLogins.contains("itr3b_d"), "type=3 管理员隐式全通过");
                assertTrue(preciseLogins.contains("itr3b_e"), "ACTIONS 中文逗号应归一后命中");
                assertFalse(preciseLogins.contains("itr3b_b"), "TYPE=9 接口账号不计候选");
                assertFalse(preciseLogins.contains("itr3b_c"), "停用账号不计候选");
                assertFalse(preciseLogins.contains("itr3b_f"), "通配符 * 不收口具体动作键");
                assertFalse(preciseLogins.contains("itr3b_g"), "无角色且无虚拟授权时不命中");
                //不做总数断言：type=3 管理员分支与用户无关，开发库真实 admin 会一并计入

                //默认角色虚拟授权：EXISTS 与用户无关=全员语义，无 user_role 行的 g 据此命中
                List<NameRow> virtual = mapper.findCandidates(TEST_KEY,
                        List.of(DEFAULT_ROLE_KEY), List.of());
                Set<String> virtualLogins = virtual.stream()
                        .map(NameRow::getUserkey).collect(Collectors.toSet());
                assertTrue(virtualLogins.contains("itr3b_g"), "默认角色虚拟授权应命中（无 user_role 行）");
                assertTrue(virtualLogins.contains("itr3b_f"), "虚拟授权对全体启用账号生效，f 一并命中");
                assertFalse(virtualLogins.contains("itr3b_b"), "接口账号仍被 TYPE 闸剔除");
                assertFalse(virtualLogins.contains("itr3b_c"), "停用账号仍被 STATE 闸剔除");

                //写口硬校同尺：撤权/停用/接口账号持权判定为 0
                assertEquals(1, mapper.countHolding("itr3b_a", TEST_KEY, List.of(), List.of()));
                assertEquals(0, mapper.countHolding("itr3b_b", TEST_KEY, List.of(), List.of()));
                assertEquals(0, mapper.countHolding("itr3b_c", TEST_KEY, List.of(), List.of()));
                assertEquals(1, mapper.countHolding("itr3b_g", TEST_KEY,
                        List.of(DEFAULT_ROLE_KEY), List.of()));
                assertEquals(0, mapper.countHolding("itr3b_unknown", TEST_KEY, List.of(), List.of()));
            } finally {
                session.rollback();
            }
        }
    }

    /** 同连接内造 auth 夹具（不提交）：7 个用户、4 个角色、3 个动作键、关联表若干。 */
    private void seedFixtures(Connection conn) throws SQLException {
        String now = "20261124100000";
        String actionId = itId("ACT1");
        String actionCnId = itId("ACT2");
        String wildcardActionId = itId("ACT3");
        insertAction(conn, actionId, TEST_KEY, now);
        insertAction(conn, actionCnId, "other.key，" + TEST_KEY, now);
        insertAction(conn, wildcardActionId, "*", now);

        //R1 精确授权 / R2 中文逗号授权 / R3 通配授权 / R4 默认角色虚拟授权
        String role1 = itId("ROLE1");
        String role2 = itId("ROLE2");
        String role3 = itId("ROLE3");
        String role4 = itId("ROLE4");
        insertRole(conn, role1, null, now);
        insertRole(conn, role2, null, now);
        insertRole(conn, role3, null, now);
        insertRole(conn, role4, DEFAULT_ROLE_KEY, now);
        execute(conn, "INSERT INTO FARM2_AUTH_ROLEACTION (ID,ACTIONSID,ROLEID) VALUES (?,?,?)",
                itId("RA001"), actionId, role1);
        execute(conn, "INSERT INTO FARM2_AUTH_ROLEACTION (ID,ACTIONSID,ROLEID) VALUES (?,?,?)",
                itId("RA002"), actionCnId, role2);
        execute(conn, "INSERT INTO FARM2_AUTH_ROLEACTION (ID,ACTIONSID,ROLEID) VALUES (?,?,?)",
                itId("RA003"), wildcardActionId, role3);
        execute(conn, "INSERT INTO FARM2_AUTH_ROLEACTION (ID,ACTIONSID,ROLEID) VALUES (?,?,?)",
                itId("RA004"), actionId, role4);

        //用户：a 普通持权 / b 接口账号 / c 停用 / d 管理员 / e 中文逗号角色 / f 通配角色 / g 无角色走默认
        insertUser(conn, "itr3b_a", "1", "1", now);
        insertUser(conn, "itr3b_b", "9", "1", now);
        insertUser(conn, "itr3b_c", "1", "0", now);
        insertUser(conn, "itr3b_d", "3", "1", now);
        insertUser(conn, "itr3b_e", "1", "1", now);
        insertUser(conn, "itr3b_f", "1", "1", now);
        insertUser(conn, "itr3b_g", "1", "1", now);
        linkUserRole(conn, itId("UR001"), "itr3b_a", role1);
        linkUserRole(conn, itId("UR002"), "itr3b_b", role1);
        linkUserRole(conn, itId("UR003"), "itr3b_c", role1);
        linkUserRole(conn, itId("UR004"), "itr3b_e", role2);
        linkUserRole(conn, itId("UR005"), "itr3b_f", role3);
    }

    private void insertAction(Connection conn, String id, String actions, String now) throws SQLException {
        execute(conn, "INSERT INTO FARM2_AUTH_ACTIONS (ID,CTIME,ETIME,EUSERKEY,CUSERKEY,STATE,"
                        + "NAME,SORTCODE,PARENTID,TREECODE,TYPE,ACTIONS,DOMAIN) VALUES "
                        + "(?,?,?,?,?,?,'IT动作',1,'0','x','2',?,'FRAME')",
                id, now, now, LOGIN, LOGIN, "1", actions);
    }

    private void insertRole(Connection conn, String id, String keyId, String now) throws SQLException {
        execute(conn, "INSERT INTO FARM2_AUTH_ROLE (ID,CTIME,ETIME,EUSERKEY,CUSERKEY,STATE,"
                        + "NAME,KEYID) VALUES (?,?,?,?,?,?,'IT角色',?)",
                id, now, now, LOGIN, LOGIN, "1", keyId);
    }

    private void insertUser(Connection conn, String login, String type, String state, String now)
            throws SQLException {
        execute(conn, "INSERT INTO FARM2_LOCAL_USER (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,PASSWORD,ENCODE,"
                        + "TYPE,LOGINNAME,NAME,STATE,PHOTOID) VALUES "
                        + "(?,?,?,?,?,'x','x',?,?,?,?,'NONE')",
                "ITR3A-USR-" + login, now, now, LOGIN, LOGIN, type, login, login, state);
    }

    private void linkUserRole(Connection conn, String id, String userKey, String roleId) throws SQLException {
        execute(conn, "INSERT INTO FARM2_AUTH_USERROLE (ID,USERKEY,ROLEID) VALUES (?,?,?)",
                id, userKey, roleId);
    }

    private void execute(Connection conn, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }
}
