package org.farm2.service.tools;

import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.service.tools.exporter.UserSeedExporter;
import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.support.SeedTableReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * UserSeedExporter 单测：密码重置口径 / userrole 级联（USERKEY=登录名）/ 引用声明 / 选项过滤。
 * 读表与参数走 Mock，密码校验用真实 FarmPasswordEncoder。
 */
@ExtendWith(MockitoExtension.class)
class UserSeedExporterTest {

    private static final String DEFAULT_PASSWORD = "123456";

    @Mock
    private SeedTableReader reader;
    @Mock
    private FarmParameterInter farmParameter;

    private Map<String, Object> userRow(String id, String name, String loginName, String orgId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", id);
        row.put("NAME", name);
        row.put("LOGINNAME", loginName);
        row.put("ORGID", orgId);
        row.put("STATE", "1");
        row.put("PASSWORD", "源环境密文哈希");
        row.put("ENCODE", "OLD");
        return row;
    }

    @Test
    void options_排除已删除用户() {
        Map<String, Object> active = userRow("u1", "老狼", "wolf", "o1");
        Map<String, Object> deleted = userRow("u2", "已删", "gone", "o1");
        deleted.put("STATE", "9");
        when(reader.all("farm2_local_user")).thenReturn(List.of(active, deleted));
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        List<SeedOption> options = exporter.options();
        assertEquals(1, options.size());
        assertEquals("u1", options.get(0).getId());
        assertEquals("老狼", options.get(0).getLabel());
        assertEquals("wolf", options.get(0).getSub());
    }

    /** 人员级联四表统一空桩（具体值 stub 后同方法异参调用会触严格打桩问题，用 startsWith 分流） */
    private void stubEmptyHrCascade() {
        when(reader.whereEq(org.mockito.ArgumentMatchers.startsWith("hr_emp_"),
                org.mockito.ArgumentMatchers.eq("USERKEY"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of());
    }

    @Test
    void collect_密码重置为默认密码且可校验() {
        when(reader.byIds("farm2_local_user", Set.of("u1")))
                .thenReturn(List.of(userRow("u1", "老狼", "wolf", "o1")));
        when(reader.whereEq("farm2_auth_userrole", "USERKEY", "wolf")).thenReturn(List.of());
        stubEmptyHrCascade();
        when(farmParameter.getStringParameter("farm2.config.password.default")).thenReturn(DEFAULT_PASSWORD);
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        SeedCollectResult result = exporter.collect(Set.of("u1"));
        Map<String, Object> exported = result.getTables().get("farm2_local_user").get("u1");
        String password = String.valueOf(exported.get("PASSWORD"));
        assertNotEquals("源环境密文哈希", password);
        assertEquals("FARM2", exported.get("ENCODE"));
        assertTrue(new FarmPasswordEncoder().matchesByPlainPwd(DEFAULT_PASSWORD, password),
                "导出密码须能用系统默认密码明文校验通过");
        // 密码重置提示（INFO 级，进 SQL 头部）
        assertTrue(result.getWarnings().stream().anyMatch(w -> "USER_PASSWORD".equals(w.getRefType())
                && "INFO".equals(w.getLevel())));
    }

    @Test
    void collect_级联角色绑定并登记机构与角色引用() {
        when(reader.byIds("farm2_local_user", Set.of("u1")))
                .thenReturn(List.of(userRow("u1", "老狼", "wolf", "o1")));
        Map<String, Object> roleRel = new LinkedHashMap<>();
        roleRel.put("ID", "ur1");
        roleRel.put("USERKEY", "wolf");
        roleRel.put("ROLEID", "r1");
        when(reader.whereEq("farm2_auth_userrole", "USERKEY", "wolf")).thenReturn(List.of(roleRel));
        stubEmptyHrCascade();
        when(farmParameter.getStringParameter("farm2.config.password.default")).thenReturn(DEFAULT_PASSWORD);
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        SeedCollectResult result = exporter.collect(Set.of("u1"));
        assertTrue(result.getTables().get("farm2_auth_userrole").containsKey("ur1"));
        assertTrue(result.getRefs().stream().anyMatch(r -> "ORG".equals(r.getKind()) && "o1".equals(r.getRefId())));
        assertTrue(result.getRefs().stream().anyMatch(r -> "ROLE_ID".equals(r.getKind()) && "r1".equals(r.getRefId())));
    }

    @Test
    void collect_登录名为空则跳过角色绑定查询() {
        Map<String, Object> noLogin = userRow("u1", "无登录名", null, "NONE");
        when(reader.byIds("farm2_local_user", Set.of("u1"))).thenReturn(List.of(noLogin));
        when(farmParameter.getStringParameter("farm2.config.password.default")).thenReturn(DEFAULT_PASSWORD);
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        SeedCollectResult result = exporter.collect(Set.of("u1"));
        assertTrue(result.getTables().get("farm2_local_user").containsKey("u1"));
        assertTrue(result.getRefs().isEmpty(), "无登录名且机构为 NONE 时不应产生引用");
        verify(reader, never()).whereEq(org.mockito.ArgumentMatchers.eq("farm2_auth_userrole"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        verify(reader, never()).whereEq(org.mockito.ArgumentMatchers.startsWith("hr_emp_"),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void collect_级联人员数据并登记岗位与汇报引用() {
        when(reader.byIds("farm2_local_user", Set.of("u1")))
                .thenReturn(List.of(userRow("u1", "老狼", "wolf", "o1")));
        when(reader.whereEq("farm2_auth_userrole", "USERKEY", "wolf")).thenReturn(List.of());
        Map<String, Object> position = new LinkedHashMap<>();
        position.put("ID", "ep1");
        position.put("USERKEY", "wolf");
        position.put("POSITIONID", "p1");
        position.put("STATE", "1");
        when(reader.whereEq("hr_emp_position", "USERKEY", "wolf")).thenReturn(List.of(position));
        Map<String, Object> manager = new LinkedHashMap<>();
        manager.put("ID", "em1");
        manager.put("USERKEY", "wolf");
        manager.put("MANAGERKEY", "boss");
        manager.put("STATE", "1");
        when(reader.whereEq("hr_emp_manager", "USERKEY", "wolf")).thenReturn(List.of(manager));
        Map<String, Object> lifecycle = new LinkedHashMap<>();
        lifecycle.put("ID", "el1");
        lifecycle.put("USERKEY", "wolf");
        lifecycle.put("EVENT", "1");
        lifecycle.put("STATE", "1");
        when(reader.whereEq("hr_emp_lifecycle", "USERKEY", "wolf")).thenReturn(List.of(lifecycle));
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("ID", "pv1");
        profile.put("USERKEY", "wolf");
        profile.put("FIELDKEY", "f001");
        profile.put("STATE", "1");
        when(reader.whereEq("hr_emp_profile_value", "USERKEY", "wolf")).thenReturn(List.of(profile));
        when(farmParameter.getStringParameter("farm2.config.password.default")).thenReturn(DEFAULT_PASSWORD);
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        SeedCollectResult result = exporter.collect(Set.of("u1"));
        assertTrue(result.getTables().get("hr_emp_position").containsKey("ep1"));
        assertTrue(result.getTables().get("hr_emp_manager").containsKey("em1"));
        assertTrue(result.getTables().get("hr_emp_lifecycle").containsKey("el1"));
        assertTrue(result.getTables().get("hr_emp_profile_value").containsKey("pv1"));
        //任职岗位→POSITION 引用（可勾岗位导出项满足）；汇报对象→USER_LOGIN 引用（可勾用户导出项）
        assertTrue(result.getRefs().stream().anyMatch(r -> "POSITION".equals(r.getKind()) && "p1".equals(r.getRefId())));
        assertTrue(result.getRefs().stream().anyMatch(r -> "USER_LOGIN".equals(r.getKind()) && "boss".equals(r.getRefId())));
    }

    @Test
    void collect_级联只带有效行() {
        //纠错旧行 STATE='0'/作废 STATE='9' 不搬（开箱迁移=当前态）
        when(reader.byIds("farm2_local_user", Set.of("u1")))
                .thenReturn(List.of(userRow("u1", "老狼", "wolf", "o1")));
        when(reader.whereEq("farm2_auth_userrole", "USERKEY", "wolf")).thenReturn(List.of());
        Map<String, Object> active = new LinkedHashMap<>();
        active.put("ID", "ep1");
        active.put("USERKEY", "wolf");
        active.put("POSITIONID", "p1");
        active.put("STATE", "1");
        Map<String, Object> corrected = new LinkedHashMap<>();
        corrected.put("ID", "ep0");
        corrected.put("USERKEY", "wolf");
        corrected.put("POSITIONID", "p0");
        corrected.put("STATE", "0");
        when(reader.whereEq("hr_emp_position", "USERKEY", "wolf")).thenReturn(List.of(active, corrected));
        when(reader.whereEq("hr_emp_manager", "USERKEY", "wolf")).thenReturn(List.of());
        when(reader.whereEq("hr_emp_lifecycle", "USERKEY", "wolf")).thenReturn(List.of());
        when(reader.whereEq("hr_emp_profile_value", "USERKEY", "wolf")).thenReturn(List.of());
        when(farmParameter.getStringParameter("farm2.config.password.default")).thenReturn(DEFAULT_PASSWORD);
        UserSeedExporter exporter = new UserSeedExporter(reader, farmParameter);

        SeedCollectResult result = exporter.collect(Set.of("u1"));
        assertTrue(result.getTables().get("hr_emp_position").containsKey("ep1"));
        assertTrue(!result.getTables().get("hr_emp_position").containsKey("ep0"), "纠错旧行不应导出");
    }
}
