package org.farm2.service.tools.exporter;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.engine.model.NodeParas;
import org.farm2.service.tools.model.SeedCollectResult;
import org.farm2.service.tools.model.SeedOption;
import org.farm2.service.tools.model.SeedRef;
import org.farm2.service.tools.model.SeedVersionPurge;
import org.farm2.service.tools.support.SeedTableReader;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程模板导出：定义 + 当前发布版本（FLOWJSON，配套旧版置历史）+ 有效节点（PARAS）
 * + 流程分类祖先链 + 内联/共享表单（按 PARAS formDefineId 精确收集，不用前缀猜）。
 * 引用分级：发起范围与办理人规则中的角色级联，岗位/登录名/职务/智能应用/模型客户端警示。
 */
@Component
public class FlowSeedExporter implements SeedExporter {

    private static final String DEFINE = "flow_define";
    private static final String VERSION = "flow_version";
    private static final String NODE = "flow_node";
    private static final String CATEGORY = "flow_category";

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final SeedTableReader reader;
    private final FormSeedExporter formSeedExporter;

    public FlowSeedExporter(SeedTableReader reader, FormSeedExporter formSeedExporter) {
        this.reader = reader;
        this.formSeedExporter = formSeedExporter;
    }

    @Override
    public String getKey() {
        return "flow";
    }

    @Override
    public String getTitle() {
        return "流程模板";
    }

    @Override
    public int getOrder() {
        return 70;
    }

    @Override
    public List<SeedOption> options() {
        return reader.all(DEFINE).stream()
                .filter(row -> "1".equals(String.valueOf(row.get("STATE"))))
                .map(row -> new SeedOption(String.valueOf(row.get("ID")),
                        String.valueOf(row.get("NAME")), String.valueOf(row.get("FLOWKEY"))))
                .toList();
    }

    @Override
    public SeedCollectResult collect(Set<String> selectedIds) {
        SeedCollectResult result = new SeedCollectResult();
        for (String defineId : selectedIds) {
            Map<String, Object> define = reader.byId(DEFINE, defineId);
            if (define == null || "9".equals(String.valueOf(define.get("STATE")))) {
                continue;
            }
            result.addRow(DEFINE, define);
            String flowName = String.valueOf(define.get("NAME"));
            // 流程分类祖先链
            Object categoryId = define.get("CATEGORYID");
            if (categoryId != null && !"NONE".equals(String.valueOf(categoryId))) {
                result.addRows(CATEGORY, reader.ancestors(CATEGORY, String.valueOf(categoryId)));
            }
            // 发起范围引用
            collectScopeRefs(result, define, flowName);
            // 业务分组引用（PORTALTYPES 逗号串）
            collectBiztypeRefs(result, define, flowName);
            // 只导当前发布版本 + 有效节点
            for (Map<String, Object> version : reader.whereEq(VERSION, "DEFINEID", defineId)) {
                if (!"1".equals(String.valueOf(version.get("STATE")))) {
                    continue;
                }
                result.addRow(VERSION, version);
                result.getPurges().add(new SeedVersionPurge(VERSION, "DEFINEID", defineId,
                        String.valueOf(version.get("ID"))));
                Set<String> formDefineIds = new LinkedHashSet<>();
                for (Map<String, Object> node : reader.whereEq(NODE, "VERSIONID", version.get("ID"))) {
                    if (!"1".equals(String.valueOf(node.get("STATE")))) {
                        continue;
                    }
                    result.addRow(NODE, node);
                    NodeParas paras = parseParas(node.get("PARAS"));
                    if (paras != null) {
                        collectNodeRefs(result, paras, flowName, String.valueOf(node.get("NODEID")));
                        if (paras.getFormDefineId() != null && !paras.getFormDefineId().isBlank()) {
                            formDefineIds.add(paras.getFormDefineId());
                        }
                    }
                }
                // 内联/共享表单（含表单自身的分类/版本/分组/字段/字典引用）
                result.merge(formSeedExporter.collectByDefineIds(formDefineIds));
            }
        }
        return result;
    }

    /**
     * 业务分组引用：PORTALTYPES 逗号串逐 key 登记，由 SeedExportService 无条件级联带出
     * （同字典形态；按标识守卫插入，目标库已有同标识分组时跳过不覆盖）。
     * 系统种子（入职/转正/离职，ISSYS=1 禁删）各库恒有，不登记不导出。
     */
    private void collectBiztypeRefs(SeedCollectResult result, Map<String, Object> define, String flowName) {
        Object portalTypes = define.get("PORTALTYPES");
        if (portalTypes == null || String.valueOf(portalTypes).isBlank()) {
            return;
        }
        Set<String> seedKeys = java.util.Arrays.stream(
                        org.farm2.flow.enums.FlowBiztypeSeedEnum.values())
                .map(org.farm2.flow.enums.FlowBiztypeSeedEnum::getKey)
                .collect(java.util.stream.Collectors.toSet());
        for (String k : String.valueOf(portalTypes).split(",")) {
            String key = k.trim();
            if (!key.isEmpty() && !seedKeys.contains(key)) {
                result.getRefs().add(new SeedRef("FLOW_BIZTYPE", key, "流程「" + flowName + "」业务分组"));
            }
        }
    }

    /** 发起范围：SCOPETYPE 1=角色（SCOPEKEYS=KEYID 集，级联）/2=HR岗位（警示） */
    private void collectScopeRefs(SeedCollectResult result, Map<String, Object> define, String flowName) {
        String scopeType = String.valueOf(define.get("SCOPETYPE"));
        Object scopeKeys = define.get("SCOPEKEYS");
        if (scopeKeys == null || String.valueOf(scopeKeys).isBlank()) {
            return;
        }
        List<String> keys = parseStringArray(String.valueOf(scopeKeys));
        for (String key : keys) {
            if ("1".equals(scopeType)) {
                result.getRefs().add(new SeedRef("ROLE_KEY", key, "流程「" + flowName + "」发起范围角色"));
            } else if ("2".equals(scopeType)) {
                result.getRefs().add(new SeedRef("POSITION", key, "流程「" + flowName + "」发起范围岗位"));
            }
        }
    }

    /** 节点引用：办理人规则 / 职务 / 智能应用 / 模型客户端 */
    private void collectNodeRefs(SeedCollectResult result, NodeParas paras, String flowName, String nodeId) {
        String rule = paras.getAssigneeRule();
        List<String> keys = paras.getAssigneeKeys() == null ? List.of() : paras.getAssigneeKeys();
        if (rule != null) {
            switch (rule) {
                case "ROLE" -> keys.forEach(key ->
                        result.getRefs().add(new SeedRef("ROLE_KEY", key,
                                "流程「" + flowName + "」节点「" + nodeId + "」办理人角色")));
                case "POSITION" -> keys.forEach(key ->
                        result.getRefs().add(new SeedRef("POSITION", key,
                                "流程「" + flowName + "」节点「" + nodeId + "」办理人岗位")));
                case "USER" -> keys.forEach(key ->
                        result.getRefs().add(new SeedRef("USER_LOGIN", key,
                                "流程「" + flowName + "」节点「" + nodeId + "」指定办理人")));
                case "DUTY_UPORG" -> {
                    if (paras.getDutyid() != null && !paras.getDutyid().isBlank()) {
                        result.getRefs().add(new SeedRef("DUTY", paras.getDutyid(),
                                "流程「" + flowName + "」节点「" + nodeId + "」目标职务"));
                    }
                }
                default -> {
                    // MANAGER/STARTER：运行时按汇报关系/发起人解析，无静态引用
                }
            }
        }
        if (paras.getAppId() != null && !paras.getAppId().isBlank()) {
            result.getRefs().add(new SeedRef("AI_APP", paras.getAppId(),
                    "流程「" + flowName + "」节点「" + nodeId + "」智能应用"));
        }
        if (paras.getLlmClientId() != null && !paras.getLlmClientId().isBlank()) {
            result.getRefs().add(new SeedRef("AI_CLIENT", paras.getLlmClientId(),
                    "流程「" + flowName + "」节点「" + nodeId + "」模型客户端"));
        }
    }

    private NodeParas parseParas(Object parasText) {
        if (parasText == null || String.valueOf(parasText).isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(String.valueOf(parasText), NodeParas.class);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> parseStringArray(String text) {
        try {
            return MAPPER.readValue(text, MAPPER.getTypeFactory()
                    .constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            return List.of();
        }
    }
}
