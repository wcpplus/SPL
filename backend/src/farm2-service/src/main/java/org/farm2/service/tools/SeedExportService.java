package org.farm2.service.tools;

import org.farm2.service.tools.exporter.SeedExporter;
import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedExportRequest;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.model.SeedVersionPurge;
import org.farm2.service.tools.model.SeedWarning;
import org.farm2.service.tools.support.CascadeSeedCollectors;
import org.farm2.service.tools.support.SeedSqlWriter;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 初始化 SQL 导出编排：meta 选项 / preview 统计与警示 / download 生成。
 * 流程：各导出器 collect → 引用满足性分析（级联字典/角色 + 警示分级）→ 按段序拼 SQL。
 */
@Service
public class SeedExportService {

    /** 锚点唯一键碰撞预检（表 -> 锚点列） */
    private static final Map<String, String> ANCHOR_KEYS = new LinkedHashMap<>() {{
        put("flow_define", "FLOWKEY");
        put("form_define", "FORMKEY");
        put("farm2_auth_dicentity", "KEYID");
        put("aiflow_app", "KEYID");
    }};

    /**
     * 按业务键守卫插入的表（表 -> 业务键列）：key 锚点纯配置表，目标库已有同键行
     * （不论 ID）即跳过不覆盖——引用按键解析即已满足。flow_biztype 因此不进
     * ANCHOR_KEYS 碰撞预检（同键不同 ID 对其是合法情形，非必须清零的碰撞）。
     */
    private static final Map<String, String> KEY_GUARD_TABLES = Map.of("flow_biztype", "TYPEKEY");

    private final List<SeedExporter> exporters;
    private final CascadeSeedCollectors cascadeCollectors;
    private final SeedTableReader reader;

    public SeedExportService(List<SeedExporter> exporters, CascadeSeedCollectors cascadeCollectors,
                             SeedTableReader reader) {
        this.exporters = exporters.stream().sorted(Comparator.comparingInt(SeedExporter::getOrder)).toList();
        this.cascadeCollectors = cascadeCollectors;
        this.reader = reader;
    }

    /** meta：全部导出项及可选项 */
    public List<Map<String, Object>> meta() {
        List<Map<String, Object>> groups = new ArrayList<>();
        for (SeedExporter exporter : exporters) {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("key", exporter.getKey());
            group.put("title", exporter.getTitle());
            List<SeedOption> options = exporter.options();
            group.put("options", options);
            group.put("optionCount", options.size());
            groups.add(group);
        }
        return groups;
    }

    /** preview：统计 + 级联说明 + 全部警示（不生成 SQL） */
    public Map<String, Object> preview(SeedExportRequest request) {
        Bundle bundle = collectAll(request);
        List<Map<String, Object>> groups = new ArrayList<>();
        bundle.sections.forEach((title, result) -> {
            Map<String, Object> group = new LinkedHashMap<>();
            group.put("title", title);
            List<Map<String, Object>> tables = new ArrayList<>();
            result.getTables().forEach((table, rows) -> {
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("table", table);
                t.put("rows", rows.size());
                tables.add(t);
            });
            group.put("tables", tables);
            group.put("rows", result.totalRows());
            groups.add(group);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("groups", groups);
        out.put("totalRows", bundle.totalRows());
        out.put("warnings", bundle.warnings);
        out.put("blockCount", bundle.warnings.stream().filter(w -> "BLOCK".equals(w.getLevel())).count());
        return out;
    }

    /** download：生成完整 SQL 文本 */
    public String buildSql(SeedExportRequest request) {
        Bundle bundle = collectAll(request);
        StringBuilder sql = new StringBuilder(64 * 1024);
        writeHeader(sql, bundle);
        bundle.sections.forEach((title, result) -> {
            if (result.totalRows() == 0) {
                return;
            }
            sql.append("\n-- ============================================================\n");
            sql.append("-- ").append(title).append('\n');
            sql.append("-- ============================================================\n\n");
            result.getTables().forEach((table, rows) -> {
                //版本类配套语句先于该表 INSERT
                for (SeedVersionPurge purge : result.getPurges()) {
                    if (purge.getTable().equals(table)) {
                        sql.append(SeedSqlWriter.versionPurge(purge)).append('\n');
                    }
                }
                List<String> columns = reader.columnNames(table);
                String keyGuardColumn = KEY_GUARD_TABLES.get(table);
                rows.values().forEach(row -> sql.append(keyGuardColumn == null
                                ? SeedSqlWriter.guardedInsert(table, columns, row)
                                : SeedSqlWriter.guardedInsertByKey(table, columns, row, keyGuardColumn))
                        .append('\n'));
                sql.append('\n');
            });
        });
        // 碰撞预检集中放文件末尾（执行前先单独运行本段，全部返回 0 行方可执行上文）
        sql.append("\n-- ============================================================\n");
        sql.append("-- 碰撞预检（同 KEY 不同 ID 检测，应全部返回 0 行）\n");
        sql.append("-- ============================================================\n");
        bundle.collisionChecks.forEach(check -> sql.append(check).append('\n'));
        return sql.toString();
    }

    // ============================== 收集与分析 ==============================

    private Bundle collectAll(SeedExportRequest request) {
        Bundle bundle = new Bundle();
        Map<String, List<String>> selections = request.getSelections() == null
                ? Map.of() : request.getSelections();
        // 1) 各导出器按勾选收集
        for (SeedExporter exporter : exporters) {
            List<String> selected = selections.get(exporter.getKey());
            if (selected == null || selected.isEmpty()) {
                continue;
            }
            SeedCollectResult result = exporter.collect(new LinkedHashSet<>(selected));
            bundle.sections.computeIfAbsent(exporter.getOrder() + "-" + exporter.getTitle(),
                    k -> new SeedCollectResult()).merge(result);
        }
        // 2) 引用满足性分析（级联字典/角色/业务分组 + 警示）
        Set<String> cascadeDicKeys = new LinkedHashSet<>();
        Set<String> cascadeRoleIds = new LinkedHashSet<>();
        Set<String> cascadeRoleKeys = new LinkedHashSet<>();
        Set<String> cascadeBiztypeKeys = new LinkedHashSet<>();
        Set<String> orgRowIds = bundle.rowIdsOf("farm2_local_org");
        Set<String> dutyRowIds = bundle.rowIdsOf("hr_duty");
        // 随包导出的用户登录名集（USER_LOGIN 引用满足性判断）
        Set<String> userLogins = new LinkedHashSet<>();
        bundle.allRowsOf("farm2_local_user").values().forEach(row -> {
            Object login = row.get("LOGINNAME");
            if (login != null) {
                userLogins.add(String.valueOf(login));
            }
        });
        for (SeedCollectResult section : bundle.sections.values()) {
            for (SeedRef ref : section.getRefs()) {
                switch (ref.getKind()) {
                    case "DICT_ENTITY" -> cascadeDicKeys.add(ref.getRefId());
                    case "ROLE_ID" -> {
                        if (request.isIncludeCascadeRoles()) {
                            cascadeRoleIds.add(ref.getRefId());
                        } else {
                            bundle.warn("WARN", "ROLE", ref.getRefId(),
                                    "引用角色未随包导出（级联开关已关）：" + ref.getLabel());
                        }
                    }
                    case "ROLE_KEY" -> {
                        if (request.isIncludeCascadeRoles()) {
                            cascadeRoleKeys.add(ref.getRefId());
                        } else {
                            bundle.warn("WARN", "ROLE", ref.getRefId(),
                                    "引用角色未随包导出（级联开关已关）：" + ref.getLabel());
                        }
                    }
                    case "POSITION" -> {
                        if (!bundle.rowIdsOf("hr_position").contains(ref.getRefId())) {
                            bundle.warn("WARN", "POSITION", ref.getRefId(),
                                    "引用 HR 岗位未随包导出（可勾选岗位导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "ORG" -> {
                        if (!orgRowIds.contains(ref.getRefId())) {
                            bundle.warn("WARN", "ORG", ref.getRefId(),
                                    "引用机构未随包导出（可勾选机构导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "DUTY" -> {
                        if (!dutyRowIds.contains(ref.getRefId())) {
                            bundle.warn("WARN", "DUTY", ref.getRefId(),
                                    "引用职务未随包导出（可勾选 HR 主数据导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "HR_SERIES" -> {
                        if (!bundle.rowIdsOf("hr_job_series").contains(ref.getRefId())) {
                            bundle.warn("WARN", "HR_SERIES", ref.getRefId(),
                                    "引用岗位序列未随包导出（可勾选 HR 主数据导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "HR_GRADE" -> {
                        if (!bundle.rowIdsOf("hr_job_grade").contains(ref.getRefId())) {
                            bundle.warn("WARN", "HR_GRADE", ref.getRefId(),
                                    "引用职等未随包导出（可勾选 HR 主数据导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "HR_LEVEL" -> {
                        if (!bundle.rowIdsOf("hr_job_level").contains(ref.getRefId())) {
                            bundle.warn("WARN", "HR_LEVEL", ref.getRefId(),
                                    "引用职级未随包导出（可勾选 HR 主数据导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "USER_LOGIN" -> {
                        if (!userLogins.contains(ref.getRefId())) {
                            bundle.warn("WARN", "USER_LOGIN", ref.getRefId(),
                                    "引用具体用户登录名未随包导出（可勾选用户导出项满足，或目标库需存在同名账号）：" + ref.getLabel());
                        }
                    }
                    case "AI_APP" -> {
                        boolean satisfied = bundle.allRowsOf("aiflow_app").values().stream()
                                .anyMatch(row -> ref.getRefId().equals(String.valueOf(row.get("KEYID"))));
                        if (!satisfied) {
                            bundle.warn("WARN", "AI_APP", ref.getRefId(),
                                    "引用智能应用未随包导出（可勾选智能应用导出项满足）：" + ref.getLabel());
                        }
                    }
                    case "FLOW_BIZTYPE" -> cascadeBiztypeKeys.add(ref.getRefId());
                    case "AI_CLIENT" -> bundle.warn("WARN", "AI_CLIENT", ref.getRefId(),
                            "引用模型客户端（含密钥，不导出；目标库需人工配置同名客户端）：" + ref.getLabel());
                    case "MENU" -> bundle.warn("WARN", "MENU", ref.getRefId(),
                            "引用菜单权限点（非脚本种子的菜单在目标库为悬挂引用）：" + ref.getLabel());
                    default -> bundle.warn("WARN", ref.getKind(), ref.getRefId(),
                            "未识别引用类型：" + ref.getLabel());
                }
            }
        }
        // 3) 级联带出（字典/角色），并入各自段
        if (!cascadeDicKeys.isEmpty()) {
            SeedCollectResult dictCascade = cascadeCollectors.dictByEntityKeys(cascadeDicKeys);
            dictCascade.getTables().keySet().forEach(t ->
                    bundle.warn("INFO", "CASCADE_DICT", t,
                            "级联带出字典：" + cascadeDicKeys.size() + " 个实体（被表单字段绑定引用）"));
            bundle.sections.computeIfAbsent("10-数据字典(级联)", k -> new SeedCollectResult()).merge(dictCascade);
        }
        if (!cascadeRoleIds.isEmpty() || !cascadeRoleKeys.isEmpty()) {
            SeedCollectResult roleCascade = cascadeCollectors.rolesByIdsAndKeys(cascadeRoleIds, cascadeRoleKeys);
            bundle.sections.computeIfAbsent("40-角色权限(级联)", k -> new SeedCollectResult()).merge(roleCascade);
            bundle.warn("INFO", "CASCADE_ROLE", "",
                    "级联带出角色：" + (cascadeRoleIds.size() + cascadeRoleKeys.size()) + " 枚（被流程/消息规则引用）");
        }
        if (!cascadeBiztypeKeys.isEmpty()) {
            SeedCollectResult biztypeCascade = cascadeCollectors.biztypeByKeys(cascadeBiztypeKeys);
            //源库悬空检测：引用的 key 在源库 flow_biztype 查无行（历史脏数据/分组被手工清库），
            //不随包导出，降级 WARN 提示人工处理（导入库 normalize 只验 key 存在，悬空 key 会卡住流程编辑）
            Map<String, Map<String, Object>> biztypeRows = biztypeCascade.getTables().get("flow_biztype");
            Set<String> foundKeys = new LinkedHashSet<>();
            if (biztypeRows != null) {
                biztypeRows.values().forEach(row -> foundKeys.add(String.valueOf(row.get("TYPEKEY"))));
            }
            for (String key : cascadeBiztypeKeys) {
                if (!foundKeys.contains(key)) {
                    bundle.warn("WARN", "BIZTYPE", key,
                            "业务分组在源库不存在（源流程标签悬空，未随包导出；目标库需人工创建同标识分组）：" + key);
                }
            }
            bundle.sections.computeIfAbsent("71-业务分组(级联)", k -> new SeedCollectResult()).merge(biztypeCascade);
            bundle.warn("INFO", "CASCADE_BIZTYPE", "",
                    "级联带出业务分组：" + foundKeys.size() + " 个（被流程业务类型引用；"
                            + "按标识守卫：目标库已有同标识分组时跳过不覆盖，配置以目标库为准）");
        }
        // 4) 段序整理（按 order 前缀排序）
        bundle.sortSections();
        // 5) 唯一键碰撞预检语句（头部）
        ANCHOR_KEYS.forEach((table, keyColumn) -> {
            Map<String, Map<String, Object>> rows = bundle.allRowsOf(table);
            if (rows.isEmpty()) {
                return;
            }
            List<String> keys = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            rows.forEach((id, row) -> {
                Object key = row.get(keyColumn);
                if (key != null) {
                    keys.add(String.valueOf(key));
                    ids.add(id);
                }
            });
            if (!keys.isEmpty()) {
                bundle.collisionChecks.add(SeedSqlWriter.collisionCheck(table, keyColumn, keys, ids));
            }
        });
        return bundle;
    }

    private void writeHeader(StringBuilder sql, Bundle bundle) {
        sql.append("-- ============================================================\n");
        sql.append("-- SPL 初始化种子（系统工具-初始化SQL导出 生成）\n");
        sql.append("-- 生成时间：").append(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))).append('\n');
        sql.append("-- 口径：NOT EXISTS 守卫（只装缺失、不覆盖既有行、可重复执行）；版本类含配套置历史语句。\n");
        sql.append("-- 注意：含大字段单行 INSERT，目标库 max_allowed_packet 建议 >= 16M；\n");
        sql.append("--       反斜杠按标准 sql_mode 转义（NO_BACKSLASH_ESCAPES 环境请先调整）。\n");
        sql.append("-- 执行前请先跑碰撞预检（文件末尾），全部返回 0 行方可执行本文件。\n");
        sql.append("-- ============================================================\n");
        // 警告清单
        List<SeedWarning> warns = bundle.warnings.stream()
                .filter(w -> !"INFO".equals(w.getLevel())).toList();
        if (!warns.isEmpty()) {
            sql.append("--\n-- ⚠ 警告清单（").append(warns.size()).append(" 条，目标环境需人工处理）：\n");
            warns.forEach(w -> sql.append("--   [").append(w.getRefType()).append("] ")
                    .append(w.getMessage()).append('\n'));
        }
        bundle.warnings.stream().filter(w -> "INFO".equals(w.getLevel())).forEach(w ->
                sql.append("-- ℹ ").append(w.getMessage()).append('\n'));
    }

    /** 收集批次（sections 段名带 order 前缀用于排序） */
    private static final class Bundle {
        private final Map<String, SeedCollectResult> sections = new LinkedHashMap<>();
        private final List<SeedWarning> warnings = new ArrayList<>();
        private final List<String> collisionChecks = new ArrayList<>();

        void warn(String level, String refType, String refId, String message) {
            warnings.add(new SeedWarning(level, refType, refId, message));
        }

        Set<String> rowIdsOf(String table) {
            Set<String> ids = new LinkedHashSet<>();
            sections.values().forEach(s -> ids.addAll(s.rowIdsOf(table)));
            return ids;
        }

        Map<String, Map<String, Object>> allRowsOf(String table) {
            Map<String, Map<String, Object>> rows = new LinkedHashMap<>();
            sections.values().forEach(s -> {
                LinkedHashMap<String, Map<String, Object>> sectionRows = s.getTables().get(table);
                if (sectionRows != null) {
                    rows.putAll(sectionRows);
                }
            });
            return rows;
        }

        int totalRows() {
            return sections.values().stream().mapToInt(SeedCollectResult::totalRows).sum();
        }

        void sortSections() {
            List<Map.Entry<String, SeedCollectResult>> entries = new ArrayList<>(sections.entrySet());
            entries.sort(Comparator.comparing(Map.Entry::getKey));
            sections.clear();
            entries.forEach(e -> sections.put(e.getKey().substring(e.getKey().indexOf('-') + 1), e.getValue()));
        }
    }
}
