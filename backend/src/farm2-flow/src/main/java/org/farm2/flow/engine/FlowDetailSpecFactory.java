package org.farm2.flow.engine;

import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.flow.engine.model.FlowGraph;
import org.farm2.flow.engine.model.FlowGraphNode;
import org.farm2.flow.engine.model.NodeParas;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 明细结构元数据工厂（M4.2）：扫描图内 START/USER_FORM 节点引用的全部表单发布树，
 * 为每个明细分组（GTYPE=2）产出 {@link DetailSpec}（供 env 组装 count/sum）。
 *
 * @author SPL
 */
@Component
public class FlowDetailSpecFactory {
    private static final Logger log = LoggerFactory.getLogger(FlowDetailSpecFactory.class);

    private final FormVersionServiceInter formVersionService;

    @Autowired
    public FlowDetailSpecFactory(FormVersionServiceInter formVersionService) {
        this.formVersionService = formVersionService;
    }

    public List<DetailSpec> create(FlowGraph graph) {
        //同图内去重 formDefineId（一个表单可能被多个节点复用）
        Map<String, NodeParas> forms = new LinkedHashMap<>();
        for (FlowGraphNode node : graph.getNodes().values()) {
            NodeParas paras = node.getParas();
            if (paras == null || paras.getFormDefineId() == null
                    || paras.getFormKey() == null) {
                continue;
            }
            forms.putIfAbsent(paras.getFormDefineId(), paras);
        }

        List<DetailSpec> result = new java.util.ArrayList<>();
        for (Map.Entry<String, NodeParas> entry : forms.entrySet()) {
            String formDefineId = entry.getKey();
            String formKey = entry.getValue().getFormKey();
            FormTreeDto tree;
            try {
                tree = formVersionService.getPublished(formDefineId);
            } catch (Exception e) {
                log.warn("加载表单发布树失败，跳过其明细派生: formDefineId={} {}", formDefineId, e.getMessage());
                continue;
            }
            if (tree == null || tree.getGroups() == null) {
                continue;
            }
            for (FormGroupNodeDto group : tree.getGroups()) {
                if (!"2".equals(group.getGtype()) || group.getGroupkey() == null) {
                    continue;
                }
                Set<String> numericFieldkeys = new HashSet<>();
                if (group.getFields() != null) {
                    for (FormFieldNodeDto field : group.getFields()) {
                        if ("3".equals(field.getFieldtype()) && field.getFieldkey() != null) {
                            numericFieldkeys.add(field.getFieldkey());
                        }
                    }
                }
                result.add(new DetailSpec(formKey + "." + group.getGroupkey(), numericFieldkeys));
            }
        }
        return result;
    }
}
