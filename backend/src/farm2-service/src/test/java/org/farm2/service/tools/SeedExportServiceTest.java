package org.farm2.service.tools;

import org.farm2.service.tools.exporter.SeedExporter;
import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedExportRequest;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.model.SeedVersionPurge;
import org.farm2.service.tools.model.SeedWarning;
import org.farm2.service.tools.support.CascadeSeedCollectors;
import org.farm2.service.tools.support.SeedTableReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * SeedExportService 编排单测：引用满足性分析（级联/警示）、段序、碰撞预检、SQL 结构。
 * 导出器用桩实现，不触库。
 */
@ExtendWith(MockitoExtension.class)
class SeedExportServiceTest {

    @Mock
    private CascadeSeedCollectors cascadeCollectors;
    @Mock
    private SeedTableReader reader;

    private SeedExportService service;

    /** 桩导出器：按构造参数产出行与引用 */
    private SeedExporter stubExporter(String key, String title, int order, SeedCollectResult result) {
        return new SeedExporter() {
            @Override
            public String getKey() {
                return key;
            }

            @Override
            public String getTitle() {
                return title;
            }

            @Override
            public int getOrder() {
                return order;
            }

            @Override
            public List<SeedOption> options() {
                return List.of();
            }

            @Override
            public SeedCollectResult collect(Set<String> selectedIds) {
                return result;
            }
        };
    }

    private SeedCollectResult resultWith(String table, String rowId, SeedRef... refs) {
        SeedCollectResult result = new SeedCollectResult();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("ID", rowId);
        row.put("NAME", "n-" + rowId);
        row.put("FLOWKEY", "K-" + rowId);
        result.addRow(table, row);
        result.getRefs().addAll(List.of(refs));
        return result;
    }

    private SeedExportRequest request(String key, String id, boolean includeRoles) {
        SeedExportRequest request = new SeedExportRequest();
        request.setSelections(Map.of(key, List.of(id)));
        request.setIncludeCascadeRoles(includeRoles);
        return request;
    }

    @SuppressWarnings("unchecked")
    private List<SeedWarning> warningsOf(Map<String, Object> preview) {
        return (List<SeedWarning>) preview.get("warnings");
    }

    @BeforeEach
    void setUp() {
        lenient().when(reader.columnNames(anyString())).thenReturn(List.of("ID", "NAME"));
    }

    @Test
    void 字典引用_级联带出并入段() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("DICT_ENTITY", "DIC-K1", "字段绑定字典"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);
        SeedCollectResult dictCascade = new SeedCollectResult();
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("ID", "e1");
        entity.put("KEYID", "DIC-K1");
        dictCascade.addRow("farm2_auth_dicentity", entity);
        when(cascadeCollectors.dictByEntityKeys(anySet())).thenReturn(dictCascade);

        Map<String, Object> preview = service.preview(request("flow", "f1", true));
        assertEquals(2, preview.get("totalRows"));
        assertTrue(warningsOf(preview).stream().anyMatch(w -> "CASCADE_DICT".equals(w.getRefType())));
    }

    @Test
    void 业务分组引用_级联带出并入段且按键守卫() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("FLOW_BIZTYPE", "transfer", "流程「调岗」业务分组"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);
        SeedCollectResult biztypeCascade = new SeedCollectResult();
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("ID", "bt1");
        group.put("TYPEKEY", "transfer");
        biztypeCascade.addRow("flow_biztype", group);
        when(cascadeCollectors.biztypeByKeys(anySet())).thenReturn(biztypeCascade);

        Map<String, Object> preview = service.preview(request("flow", "f1", true));
        assertEquals(2, preview.get("totalRows"));
        assertTrue(warningsOf(preview).stream().anyMatch(w -> "CASCADE_BIZTYPE".equals(w.getRefType())));

        //SQL 结构：flow_biztype 行走按 TYPEKEY 守卫（同标识不同 ID 跳过不覆盖，不进碰撞预检）
        String sql = service.buildSql(request("flow", "f1", true));
        assertTrue(sql.contains("SELECT 1 FROM `flow_biztype` WHERE `TYPEKEY` = 'transfer'"), sql);
        assertFalse(sql.contains("flow_biztype.TYPEKEY' AS COLLISION"), sql);
    }

    @Test
    void 业务分组引用_源库悬空降级警示() {
        //引用的 key 连源库 flow_biztype 都查无行（源数据悬空）：不导出，WARN 提示人工处理
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("FLOW_BIZTYPE", "ghost", "流程「x」业务分组"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);
        when(cascadeCollectors.biztypeByKeys(anySet())).thenReturn(new SeedCollectResult());

        Map<String, Object> preview = service.preview(request("flow", "f1", true));
        assertEquals(1, preview.get("totalRows"));
        assertTrue(warningsOf(preview).stream().anyMatch(w -> "BIZTYPE".equals(w.getRefType())
                && "WARN".equals(w.getLevel())));
    }

    @Test
    void 角色引用_开关开则级联_关则警示() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("ROLE_KEY", "ROLE-X", "发起范围角色"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);
        when(cascadeCollectors.rolesByIdsAndKeys(anySet(), anySet())).thenReturn(new SeedCollectResult());

        Map<String, Object> on = service.preview(request("flow", "f1", true));
        assertTrue(warningsOf(on).stream().noneMatch(w -> "ROLE".equals(w.getRefType())));

        Map<String, Object> off = service.preview(request("flow", "f1", false));
        assertTrue(warningsOf(off).stream().anyMatch(w -> "ROLE".equals(w.getRefType())
                && "WARN".equals(w.getLevel())));
    }

    @Test
    void 岗位引用_岗位随包导出则满足不警示() {
        //POSITION 引用满足性与 ORG/USER_LOGIN 同构：包内含 hr_position 行即满足（岗位导出项存在前的"只警示"已升级）
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("POSITION", "p1", "办理人岗位"));
        SeedCollectResult positionResult = new SeedCollectResult();
        Map<String, Object> position = new LinkedHashMap<>();
        position.put("ID", "p1");
        positionResult.addRow("hr_position", position);
        service = new SeedExportService(List.of(
                stubExporter("flow", "流程模板", 70, flowResult),
                stubExporter("position", "岗位", 35, positionResult)), cascadeCollectors, reader);

        SeedExportRequest both = new SeedExportRequest();
        both.setSelections(Map.of("flow", List.of("f1"), "position", List.of("p1")));
        Map<String, Object> satisfied = service.preview(both);
        assertTrue(warningsOf(satisfied).stream().noneMatch(w -> "POSITION".equals(w.getRefType())));

        Map<String, Object> missing = service.preview(request("flow", "f1", true));
        assertTrue(warningsOf(missing).stream().anyMatch(w -> "POSITION".equals(w.getRefType())));
    }

    @Test
    void 岗位与登录名引用_未随包则警示() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("POSITION", "p1", "办理人岗位"),
                new SeedRef("USER_LOGIN", "wolf", "指定办理人"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);
        Map<String, Object> preview = service.preview(request("flow", "f1", true));
        List<SeedWarning> warnings = warningsOf(preview);
        assertTrue(warnings.stream().anyMatch(w -> "POSITION".equals(w.getRefType())));
        assertTrue(warnings.stream().anyMatch(w -> "USER_LOGIN".equals(w.getRefType())));
    }

    @Test
    void 登录名引用_用户随包导出则满足不警示() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("USER_LOGIN", "wolf", "指定办理人"));
        SeedCollectResult userResult = new SeedCollectResult();
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("ID", "u1");
        user.put("NAME", "老狼");
        user.put("LOGINNAME", "wolf");
        userResult.addRow("farm2_local_user", user);
        service = new SeedExportService(List.of(
                stubExporter("flow", "流程模板", 70, flowResult),
                stubExporter("user", "用户", 32, userResult)), cascadeCollectors, reader);

        SeedExportRequest both = new SeedExportRequest();
        both.setSelections(Map.of("flow", List.of("f1"), "user", List.of("u1")));
        Map<String, Object> satisfied = service.preview(both);
        assertTrue(warningsOf(satisfied).stream().noneMatch(w -> "USER_LOGIN".equals(w.getRefType())));

        Map<String, Object> missing = service.preview(request("flow", "f1", true));
        assertTrue(warningsOf(missing).stream().anyMatch(w -> "USER_LOGIN".equals(w.getRefType())));
    }

    @Test
    void 智能应用引用_包内满足则不警示() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1",
                new SeedRef("AI_APP", "APP_QA_HR", "AI节点"));
        SeedCollectResult appResult = new SeedCollectResult();
        Map<String, Object> app = new LinkedHashMap<>();
        app.put("ID", "a1");
        app.put("KEYID", "APP_QA_HR");
        appResult.addRow("aiflow_app", app);
        service = new SeedExportService(List.of(
                stubExporter("flow", "流程模板", 70, flowResult),
                stubExporter("aiapp", "智能应用", 90, appResult)), cascadeCollectors, reader);

        SeedExportRequest request = new SeedExportRequest();
        request.setSelections(Map.of("flow", List.of("f1"), "aiapp", List.of("a1")));
        Map<String, Object> satisfied = service.preview(request);
        assertTrue(warningsOf(satisfied).stream().noneMatch(w -> "AI_APP".equals(w.getRefType())));

        Map<String, Object> missing = service.preview(request("flow", "f1", true));
        assertTrue(warningsOf(missing).stream().anyMatch(w -> "AI_APP".equals(w.getRefType())));
    }

    @Test
    void 生成SQL_段序与版本配套与碰撞预检() {
        SeedCollectResult flowResult = resultWith("flow_define", "f1");
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("ID", "v1");
        flowResult.addRow("flow_version", version);
        flowResult.getPurges().add(new SeedVersionPurge("flow_version", "DEFINEID", "f1", "v1"));
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, flowResult)),
                cascadeCollectors, reader);

        String sql = service.buildSql(request("flow", "f1", true));
        assertTrue(sql.contains("NOT EXISTS"), sql);
        // 版本配套 UPDATE 先于版本表 INSERT
        assertTrue(sql.indexOf("UPDATE `flow_version` SET `STATE` = '9'")
                < sql.indexOf("INSERT INTO `flow_version`"), sql);
        // 碰撞预检在文件末尾且含 FLOWKEY 双清单（头部说明也含"碰撞预检"字样，须按整段标题定位）
        int collisionPos = sql.indexOf("碰撞预检（同 KEY");
        assertTrue(collisionPos > sql.indexOf("INSERT INTO `flow_define`"), sql);
        assertTrue(sql.contains("`FLOWKEY` IN ('K-f1')"), sql);
    }

    @Test
    void 生成SQL_无勾选为空壳头部() {
        service = new SeedExportService(List.of(stubExporter("flow", "流程模板", 70, new SeedCollectResult())),
                cascadeCollectors, reader);
        SeedExportRequest request = new SeedExportRequest();
        request.setSelections(Map.of());
        String sql = service.buildSql(request);
        assertTrue(sql.contains("初始化种子"), sql);
        assertFalse(sql.contains("INSERT INTO"), sql);
    }
}
