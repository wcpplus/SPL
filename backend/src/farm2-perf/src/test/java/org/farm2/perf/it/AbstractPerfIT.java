package org.farm2.perf.it;

import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfAppealHandlerMapper;
import org.farm2.perf.dao.PerfAppealLogMapper;
import org.farm2.perf.dao.PerfAppealMapper;
import org.farm2.perf.dao.PerfRsnapshotChunkMapper;
import org.farm2.perf.dao.PerfRversionMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.opentest4j.TestAbortedException;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * R3 真库集成测试基类（D8，Failsafe perf-it profile）。
 *
 * <p>与 mock 单测的分工：mock 验服务编排与分支，IT 只验真库独有的东西——唯一索引多 NULL 语义、
 * 条件 UPDATE 谓词、锁与对撞。通过原生 MyBatis（不起 Spring、不依赖 farm2-main 启动类）
 * 加载生产 Mapper 接口，SQL 语句保持单一来源，避免测试里复制语句后漂移。
 *
 * <p>连接配置走系统属性 perf.it.url/user/password（pom profile 给默认值 localhost:3306/spl_trunk）。
 * 连不上库或版本 SQL 未执行时假设性跳过（TestAbortedException），不制造假红；
 * 本地/流水线具备真库时必须实跑。所有夹具 ID 带 {@link #ID_PREFIX} 前缀，每测后物理清理。
 */
public abstract class AbstractPerfIT {

    /** IT 夹具统一前缀（32 位 ID 的前 5 位），清理与人工识别共用 */
    protected static final String ID_PREFIX = "ITR3A";
    protected static final String TEST_SHEET = "ITR3A-SHEET-001";
    protected static final String TEST_CYCLE = "ITR3A-CYCLE-001";
    protected static final String LOGIN = "ituser1";

    private static SqlSessionFactory factory;
    private static Connection rawConnection;

    @BeforeAll
    static void initFactory() {
        String url = System.getProperty("perf.it.url",
                "jdbc:mysql://localhost:3306/spl_trunk?useUnicode=true&characterEncoding=utf8"
                        + "&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true");
        String user = System.getProperty("perf.it.user", "root");
        String password = System.getProperty("perf.it.password", "root");
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            Connection connection = DriverManagerAccess.connect(url, user, password);
            //表未建=版本 SQL 未执行，整条 IT 链路假设跳过并给操作提示
            try (ResultSet rs = connection.getMetaData()
                    .getTables(connection.getCatalog(), null, "perf_appeal", null)) {
                assumeTrue(rs.next(), "perf_appeal 表不存在：请先执行 versions/v0.0.6-v0.0.7.sql");
            }
            //R4b：rrun/interview 两表随 v0.0.8-v0.0.9.sql 建好，未执行则 R4 系列 IT 假设跳过
            try (ResultSet rs = connection.getMetaData()
                    .getTables(connection.getCatalog(), null, "perf_rrun", null)) {
                assumeTrue(rs.next(), "perf_rrun 表不存在：请先执行 versions/v0.0.8-v0.0.9.sql");
            }
            try (ResultSet rs = connection.getMetaData()
                    .getTables(connection.getCatalog(), null, "perf_interview", null)) {
                assumeTrue(rs.next(), "perf_interview 表不存在：请先执行 versions/v0.0.8-v0.0.9.sql");
            }
            rawConnection = connection;
            DataSource dataSource = new PooledDataSource("com.mysql.cj.jdbc.Driver", url, user, password);
            Configuration configuration = new Configuration(
                    new Environment("perf-it", new JdbcTransactionFactory(), dataSource));
            //加载生产 Mapper：IT 执行的就是上线语句本身
            configuration.addMapper(PerfAppealMapper.class);
            configuration.addMapper(PerfAppealLogMapper.class);
            configuration.addMapper(PerfRsnapshotChunkMapper.class);
            configuration.addMapper(PerfRversionMapper.class);
            configuration.addMapper(PerfAppealHandlerMapper.class);
            //R3d 强停 lock-first 对撞：周期行 X 锁与 stopCycle 期望态 UPDATE
            configuration.addMapper(org.farm2.perf.dao.PerfCycleMapper.class);
            //R3d 刀2 删周期零残留：删除序列全套 Mapper＋只读终检（IT 跑真实删除 SQL，编排由 mock 单测守护）
            configuration.addMapper(org.farm2.perf.dao.PerfCleanupVerifyMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfSharedScoreMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfScoreMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfCheckinMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfKeyeventMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfDynitemMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfEtaskMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfResolveFailMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfRaterListMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfCycleWindowMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfRversionItemMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfRecalcRetryMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfPublicMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfSheetMapper.class);
            // P6-3 分析只读窄列 SQL：真库直接执行生产 Mapper，禁止测试复制一份语句。
            configuration.addMapper(org.farm2.perf.analysis.dao.PerfAnalysisMapper.class);
            //R4b：结果规则历史骨架查询、执行记录、点评面谈记录（终检 17 表与级联删除用）
            configuration.addMapper(org.farm2.perf.dao.PerfRuleHistoryMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfRrunMapper.class);
            configuration.addMapper(org.farm2.perf.dao.PerfInterviewMapper.class);
            //删周期审计级联：生产删除 SQL 本身（谓词由 PerfArchiveCatalog 字典生成）
            configuration.addMapper(org.farm2.perf.dao.PerfAuditMapper.class);
            //指标"方案引用"列/弹窗：挂接统计与联表清单真库 SQL（COUNT DISTINCT/JOIN/GROUP BY）
            configuration.addMapper(org.farm2.perf.dao.PerfGitemMapper.class);
            factory = new SqlSessionFactoryBuilder().build(configuration);
        } catch (ClassNotFoundException | SQLException e) {
            throw new TestAbortedException("真库 IT 环境不可用，跳过（" + e.getMessage() + "）", e);
        }
    }

    /**
     * 每个用例补测试登录上下文：经 SuperDao/FarmDbFields 插入的行（如快照块）CUSERKEY/EUSERKEY
     * 取当前登录人，缺上下文会撞 NOT NULL 无默认值。原生 JDBC 夹具显式给列不受影响。
     */
    @BeforeEach
    void setUpUserContext() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname(LOGIN);
        user.setName("IT测试人");
        user.setType("1");
        FarmUserContextLoader.put(user);
    }

    /** 打开会话（自动提交关闭，测试内显式 commit；异常回滚不污染夹具清理）。 */
    protected SqlSession openSession() {
        return factory.openSession(false);
    }

    /** R4d 起供 SqlSessionTemplate + 编程事务驱动真实 Service；Mapper 仍全部来自本工厂的生产注册。 */
    protected SqlSessionFactory sessionFactory() {
        return factory;
    }

    /** JDBC 直连：夹具准备与库内复查用。 */
    protected Connection rawConnection() {
        return rawConnection;
    }

    /**
     * 插一条最小必填列齐全的申诉工单（其余列吃表默认值）。
     * workguard/astate/source/objkey 可按用例覆盖。
     */
    protected void insertAppeal(String id, String astate, String source,
                                String workguard, String objkey) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "CYCLEID,SHEETID,OBJKEY,OBJNAME,REASON,SOURCE,ASTATE,RESOLVERKEY,DEADLINE,"
                + "DRAFTEDITREV,VERSIONID,WORKGUARD) VALUES (?,?,?,?,?,?,"
                + "?,?,?,?,?,?,?,?,?,0,'NONE',?)";
        try (PreparedStatement ps = rawConnection.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261123100000");
            ps.setString(3, "20261123100000");
            ps.setString(4, objkey);
            ps.setString(5, objkey);
            ps.setString(6, "1");
            ps.setString(7, TEST_CYCLE);
            ps.setString(8, TEST_SHEET);
            ps.setString(9, objkey);
            ps.setString(10, "IT被测人");
            ps.setString(11, "IT 申诉理由");
            ps.setString(12, source);
            ps.setString(13, astate);
            ps.setString(14, "NONE");
            ps.setString(15, "20991231235959");
            ps.setString(16, workguard);
            ps.executeUpdate();
        }
    }

    protected String itId(String suffix) {
        //32 位定长：前缀 5 + 补零序号/随机段 27
        String raw = java.util.UUID.randomUUID().toString().replace("-", "");
        return ID_PREFIX + raw.substring(0, 27 - suffix.length()) + suffix;
    }

    protected int countAppeals(String id) throws SQLException {
        try (PreparedStatement ps = rawConnection.prepareStatement(
                "SELECT COUNT(1) FROM PERF_APPEAL WHERE ID=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * 插一条带草稿编辑版本的工单（改派/作废草稿归档对撞用）；
     * workguard/astate/source/objkey/draftEditRev 可按用例覆盖。
     */
    protected void insertAppeal(String id, String astate, String source,
                                String workguard, String objkey, int draftEditRev) throws SQLException {
        String sql = "INSERT INTO PERF_APPEAL (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "CYCLEID,SHEETID,OBJKEY,OBJNAME,REASON,SOURCE,ASTATE,RESOLVERKEY,DEADLINE,"
                + "DRAFTEDITREV,VERSIONID,WORKGUARD) VALUES (?,?,?,?,?,?,"
                + "?,?,?,?,?,?,?,?,?,?,'NONE',?)";
        try (PreparedStatement ps = rawConnection.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261123100000");
            ps.setString(3, "20261123100000");
            ps.setString(4, objkey);
            ps.setString(5, objkey);
            ps.setString(6, "1");
            ps.setString(7, TEST_CYCLE);
            ps.setString(8, TEST_SHEET);
            ps.setString(9, objkey);
            ps.setString(10, "IT被测人");
            ps.setString(11, "IT 申诉理由");
            ps.setString(12, source);
            ps.setString(13, astate);
            ps.setString(14, "NONE");
            ps.setString(15, "20991231235959");
            ps.setInt(16, draftEditRev);
            ps.setString(17, workguard);
            ps.executeUpdate();
        }
    }

    /** 插一块快照（草稿块属主转移/GC 对撞用），同 SNAPID 单块。 */
    protected void insertChunk(String id, String snapId, String ownerKind,
                               String ownerId, int chunkNo) throws SQLException {
        String sql = "INSERT INTO PERF_RSNAPSHOT_CHUNK (ID,CTIME,ETIME,CUSERKEY,EUSERKEY,STATE,"
                + "SNAPID,OWNERKIND,OWNERID,CHUNKNO,CONTENT) VALUES (?,?,?,?,?,'1',?,?,?,?,?)";
        try (PreparedStatement ps = rawConnection.prepareStatement(sql)) {
            ps.setString(1, id);
            ps.setString(2, "20261123100000");
            ps.setString(3, "20261123100000");
            ps.setString(4, LOGIN);
            ps.setString(5, LOGIN);
            ps.setString(6, snapId);
            ps.setString(7, ownerKind);
            ps.setString(8, ownerId);
            ps.setInt(9, chunkNo);
            ps.setString(10, "{\"it\":\"draft\"}");
            ps.executeUpdate();
        }
    }

    @AfterEach
    void cleanFixtures() throws SQLException {
        SecurityContextHolder.clearContext();
        //物理清理本批 IT 夹具（块/日志表先于工单表；ID 与属主双口径防孤儿块）
        try (Statement st = rawConnection.createStatement()) {
            st.executeUpdate("DELETE FROM PERF_RSNAPSHOT_CHUNK WHERE ID LIKE '" + ID_PREFIX + "%' "
                    + "OR OWNERID LIKE '" + ID_PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_APPEAL_LOG WHERE ID LIKE '" + ID_PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_APPEAL WHERE ID LIKE '" + ID_PREFIX + "%'");
            //R4b：执行记录/点评面谈记录按 ID 与周期双口径清理（ITR4A 系列由各自 IT 的 @AfterEach 自清）
            st.executeUpdate("DELETE FROM PERF_RRUN WHERE ID LIKE '" + ID_PREFIX + "%' "
                    + "OR CYCLEID LIKE '" + ID_PREFIX + "%'");
            st.executeUpdate("DELETE FROM PERF_INTERVIEW WHERE ID LIKE '" + ID_PREFIX + "%' "
                    + "OR CYCLEID LIKE '" + ID_PREFIX + "%'");
        }
    }

    /** 延迟驱动加载的小壳，避免基类静态块对驱动类的硬依赖。 */
    private static class DriverManagerAccess {
        static Connection connect(String url, String user, String password) throws SQLException {
            return java.sql.DriverManager.getConnection(url, user, password);
        }
    }
}
