package org.farm2.luser.service;

import org.farm2.luser.domain.LocalOrg;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/**
 * 用户列表共享装配器单测：用户管理（非强制模式）与员工管理（强制模式）规则预处理的等价性与差异。
 */
@ExtendWith(MockitoExtension.class)
class LocalUserListQuerySupportTest {

    @Mock
    private LocalOrgServiceInter localOrgServiceImpl;

    @InjectMocks
    private LocalUserListQuerySupport support;

    /** 构造与 LocalUserDao.queryData 同构的 select/from，供 getRunSql 断言 */
    private DataQuery newQuery() {
        DataQuery q = new DataQuery();
        q.setSql("A.ID, B.NAME AS ORGNAME",
                "FARM2_LOCAL_USER A LEFT JOIN FARM2_LOCAL_ORG B ON A.ORGID=B.ID");
        return q;
    }

    @Test
    void defaultConfig_无STATE规则时补排除删除账号() {
        DataQuery q = new DataQuery();
        support.configure(q, false);
        assertEquals("9", q.getRuleValue("A.STATE"));
    }

    @Test
    void defaultConfig_显式STATE规则原样保留() {
        DataQuery q = new DataQuery();
        q.addRule(new DBRule("A.STATE", "1", "="));
        support.configure(q, false);
        assertEquals("1", q.getRuleValue("A.STATE"));
    }

    @Test
    void forceConfig_无条件排除删除账号_构造STATE9也被覆盖() {
        DataQuery q = newQuery();
        q.addRule(new DBRule("A.STATE", "9", "="));
        support.configure(q, true);
        assertEquals("9", q.getRuleValue("A.STATE"));
        String sql = q.getRunSql()[0];
        assertTrue(sql.contains("A.STATE !="), "强制模式应为 !='9'，实际：" + sql);
    }

    @Test
    void orgid_NONE与空值都移除规则_不加子树条件() {
        DataQuery q1 = newQuery();
        q1.addRule(new DBRule("ORGID", "NONE", "="));
        support.configure(q1, false);
        assertNull(q1.getRuleValue("ORGID"));
        assertFalse(q1.getRunSql()[0].contains("TREECODE"));

        DataQuery q2 = newQuery();
        support.configure(q2, true);
        assertNull(q2.getRuleValue("ORGID"));
        assertFalse(q2.getRunSql()[0].contains("TREECODE"));
    }

    @Test
    void orgid_真实机构改写为TREECODE前缀_数据与计数SQL都带条件() {
        LocalOrg org = new LocalOrg();
        org.setTreecode("abc123");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org);

        DataQuery q = newQuery();
        q.addRule(new DBRule("ORGID", "org1", "="));
        support.configure(q, false);

        assertNull(q.getRuleValue("ORGID"), "ORGID 规则应被移除并翻译");
        String dataSql = q.getRunSql()[0].toUpperCase();
        String countSql = q.getRunSql()[1].toUpperCase();
        assertTrue(dataSql.contains("TREECODE LIKE"), dataSql);
        assertTrue(countSql.contains("TREECODE LIKE"), "count 与数据须共用 WHERE：" + countSql);
        // 绑定参数值为 treecode + "%"（SQL 里只有占位符，值在 safeValues）
        boolean hasPrefixParam = q.getRules().stream()
                .filter(r -> r instanceof SqlRule)
                .flatMap(r -> r.getSafeValues().values().stream())
                .anyMatch("abc123%"::equals);
        assertTrue(hasPrefixParam, "子树绑定值应为 treecode + %");
    }

    @Test
    void default关键字与默认排序生效() {
        DataQuery q = newQuery();
        q.addRule(new DBRule("default", "张三", "="));
        support.configure(q, false);

        String sql = q.getRunSql()[0].toUpperCase();
        assertTrue(sql.contains("A.NAME LIKE"), "关键字应映射姓名/登录名模糊：" + sql);
        assertTrue(sql.contains("LOGINNAME LIKE"), sql);
        assertTrue(sql.contains("ORDER BY LOGINNAME DESC"), "默认排序 LOGINNAME DESC：" + sql);
    }

    @Test
    void 装配后规则数量符合预期_无重复追加() {
        DataQuery q = new DataQuery();
        support.configure(q, false);
        long stateRules = q.getRules().stream()
                .filter(r -> r instanceof DBRule d && "A.STATE".equals(d.getKey()))
                .count();
        assertEquals(1, stateRules);
        support.configure(q, false);
        long stateRulesAfterSecond = q.getRules().stream()
                .filter(r -> r instanceof DBRule d && "A.STATE".equals(d.getKey()))
                .count();
        assertEquals(1, stateRulesAfterSecond, "重复装配不应叠加 STATE 规则");
    }
}
