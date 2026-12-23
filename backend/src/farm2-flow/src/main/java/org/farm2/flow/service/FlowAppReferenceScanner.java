package org.farm2.flow.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowNode;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.enums.FlowVersionState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 应用引用扫描器（M4.4 B.8）：扫描全部非试运行版本的 AI 节点，
 * 找出 APP 形态引用指定智能应用的节点，返回 flow 侧中立记录（不感知 farm2-ai 的 face）。
 *
 * <p>为什么不直接返回 face 类型：farm2-flow 不依赖 farm2-ai（两模块互不依赖，
 * 对接由 farm2-service 承担），故返回本模块 record，由 farm2-service 的 face 实现转换。
 *
 * <p>内部系统小表（版本/节点均为配置数据），全量扫描可接受；
 * 试运行快照（TEST）不参与——其临时引用不应阻断应用删除。
 *
 * @author SPL
 */
@Component
public class FlowAppReferenceScanner {

    /** 引用记录（flow 中立模型；字段见各注释） */
    public record FlowAppReference(String defineName, String nodeName, String versionState) {
    }


    private final FlowVersionDao versionDao;
    private final FlowNodeDao nodeDao;
    private final FlowDefineDao defineDao;
    private final ObjectMapper objectMapper;

    @Autowired
    public FlowAppReferenceScanner(FlowVersionDao versionDao, FlowNodeDao nodeDao,
                                   FlowDefineDao defineDao, ObjectMapper objectMapper) {
        this.versionDao = versionDao;
        this.nodeDao = nodeDao;
        this.defineDao = defineDao;
        this.objectMapper = objectMapper;
    }

    /** 扫描引用 appKey 的节点（含草稿/发布/历史版本；不含试运行） */
    public List<FlowAppReference> scan(String appKey) {
        List<FlowAppReference> references = new ArrayList<>();
        if (appKey == null || appKey.isBlank()) {
            return references;
        }
        List<FlowNode> allAiNodes = nodeDao.findAllValid();
        Map<String, List<FlowNode>> nodesByVersion = new LinkedHashMap<>();
        for (FlowNode node : allAiNodes) {
            nodesByVersion.computeIfAbsent(node.getVersionid(), k -> new ArrayList<>()).add(node);
        }

        Map<String, FlowDefine> defineCache = new HashMap<>();
        for (FlowVersion version : versionDao.findAllNonTest()) {
            List<FlowNode> nodes = nodesByVersion.get(version.getId());
            if (nodes == null || nodes.isEmpty()) {
                continue;
            }
            FlowDefine define = defineCache.computeIfAbsent(
                    version.getDefineid(), defineDao::findById);
            String defineName = define == null ? version.getDefineid() : define.getName();
            Map<String, String> nodeTitles = parseNodeTitles(version.getFlowjson());

            for (FlowNode node : nodes) {
                if (referencesApp(node.getParas(), appKey)) {
                    String nodeName = nodeTitles.getOrDefault(node.getNodeid(), node.getNodeid());
                    references.add(new FlowAppReference(
                            defineName, nodeName, versionStateName(version.getState())));
                }
            }
        }
        return references;
    }

    /** PARAS 是否为 APP 形态且 appId 匹配 */
    private boolean referencesApp(String paras, String appKey) {
        if (paras == null || paras.isBlank()) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(paras);
            return "APP".equals(text(node.get("aiMode")))
                    && appKey.equals(text(node.get("appId")));
        } catch (Exception e) {
            return false;
        }
    }

    /** flowjson 节点 id → 标题（取 data.title；缺失回退 id 由调用方处理） */
    private Map<String, String> parseNodeTitles(String flowjson) {
        Map<String, String> titles = new LinkedHashMap<>();
        if (flowjson == null || flowjson.isBlank()) {
            return titles;
        }
        try {
            JsonNode nodes = objectMapper.readTree(flowjson).get("nodes");
            if (nodes != null && nodes.isArray()) {
                for (JsonNode node : nodes) {
                    String id = text(node.get("id"));
                    String title = text(node.path("data").get("title"));
                    if (!id.isEmpty() && !title.isEmpty()) {
                        titles.put(id, title);
                    }
                }
            }
        } catch (Exception e) {
            //图解析失败：标题回退 nodeid，不影响拦截
        }
        return titles;
    }

    private static String versionStateName(String state) {
        return switch (state == null ? "" : state) {
            case FlowVersionState.DRAFT -> "草稿";
            case FlowVersionState.PUBLISHED -> "已发布";
            case FlowVersionState.HISTORY -> "历史版本";
            default -> state;
        };
    }

    private static String text(JsonNode node) {
        return node == null || node.isNull() ? "" : node.asText("");
    }
}
