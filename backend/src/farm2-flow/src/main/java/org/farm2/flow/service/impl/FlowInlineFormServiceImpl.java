package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.StringUtils;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.dto.FlowInlineFormDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.service.FlowDefineServiceInter;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.form.domain.FormCategory;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.service.FormCategoryServiceInter;
import org.farm2.form.service.FormDefineServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

/**
 * 节点专属表单：节点即表单（1:1），打开节点配置/保存草稿时自动创建，无新建/复制/解绑操作。
 *
 * @author SPL
 */
@Service
public class FlowInlineFormServiceImpl implements FlowInlineFormServiceInter {

    /** 节点表单 KEY 前缀（与 FlowVersionServiceImpl 级联发布扫描口径一致） */
    private static final String INLINE_FORM_KEY_PREFIX = "FLOW_";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private FlowDefineServiceInter flowDefineServiceImpl;
    @Autowired
    private FormDefineServiceInter formDefineServiceImpl;
    @Autowired
    private org.farm2.form.service.FormVersionServiceInter formVersionServiceImpl;
    @Autowired
    private FormCategoryServiceInter formCategoryServiceImpl;

    @Transactional
    @Override
    public FormDefine createInlineForm(FlowInlineFormDto req) {
        if (req == null || StringUtils.isBlank(req.getDefineid()) || StringUtils.isBlank(req.getNodeid())) {
            throw new RuntimeException("节点表单创建缺少流程定义或节点参数");
        }
        FlowDefine flowDefine = flowDefineServiceImpl.getById(req.getDefineid());
        if (flowDefine == null || "9".equals(flowDefine.getState())) {
            throw new RuntimeException("流程定义不存在:" + req.getDefineid());
        }
        String formkey = buildInlineFormKey(flowDefine.getFlowkey(), req.getNodeid());
        //幂等：同节点重复调用直接返回已有定义（保留既有设计，防重复点击产生空表覆盖）
        FormDefine exist = formDefineServiceImpl.getByKey(formkey);
        if (exist != null) {
            return exist;
        }
        String nodeName = StringUtils.isBlank(req.getNodeName()) ? req.getNodeid() : req.getNodeName().trim();
        FormDefine entity = new FormDefine();
        entity.setName(flowDefine.getName() + "-" + nodeName);
        entity.setFormkey(formkey);
        entity.setCategoryid(findOrCreateCategoryPath(flowDefine.getName(), nodeName));
        entity.setNote("节点专属表单：流程[" + flowDefine.getFlowkey() + "]节点[" + req.getNodeid() + "]");
        formDefineServiceImpl.insert(entity);
        return entity;
    }

    @Override
    public void ensureNodeForms(String defineid, List<FlowNodeDto> nodes) {
        if (nodes == null) {
            return;
        }
        for (FlowNodeDto node : nodes) {
            if (!"START".equals(node.getNodetype()) && !"USER_FORM".equals(node.getNodetype())) {
                continue;
            }
            try {
                JsonNode parasNode = (node.getParas() == null || node.getParas().isEmpty())
                        ? MAPPER.createObjectNode() : MAPPER.readTree(node.getParas());
                JsonNode boundId = parasNode.get("formDefineId");
                if (boundId != null && !boundId.isNull() && !boundId.asText().isBlank()) {
                    continue;
                }
                FlowInlineFormDto req = new FlowInlineFormDto();
                req.setDefineid(defineid);
                req.setNodeid(node.getNodeid());
                //幂等：同节点重复调用返回既有表单，不重建空表
                FormDefine form = createInlineForm(req);
                ObjectNode writable = parasNode instanceof ObjectNode ob ? ob : MAPPER.createObjectNode();
                writable.put("formDefineId", form.getId());
                writable.put("formKey", form.getFormkey());
                writable.put("formName", form.getName());
                node.setParas(MAPPER.writeValueAsString(writable));
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException("节点表单自动绑定失败:" + node.getNodeid(), e);
            }
        }
    }

    @Override
    public String buildInlineFormKey(String flowkey, String nodeid) {
        //表单 KEY 约束 ^[A-Z][A-Z0-9_]{1,63}$：节点 ID 大写清洗，超长截断
        String cleanNode = nodeid.toUpperCase().replaceAll("[^A-Z0-9]", "_");
        int room = 64 - INLINE_FORM_KEY_PREFIX.length() - flowkey.length() - 1;
        //fail-fast（既有隐患收口）：room<1 时节点 ID 无处安放——room<0 会 substring 越界崩、
        //room=0 会节点 ID 截成空串导致该流程全部节点共享同一表单 KEY 静默串表；给清晰业务错
        if (room < 1) {
            throw new RuntimeException("流程标识过长（" + flowkey.length()
                    + " 位），无法为节点生成内联表单 KEY（FLOW_+流程标识+_节点ID 上限 64 位），"
                    + "请缩短流程标识:" + flowkey);
        }
        if (cleanNode.length() > room) {
            cleanNode = cleanNode.substring(0, room);
        }
        return INLINE_FORM_KEY_PREFIX + flowkey + "_" + cleanNode;
    }

    // ================= 孤儿回收 =================

    @Override
    public void recycleOrphans(Set<String> oldKeys, Set<String> newKeys) {
        for (String formKey : oldKeys) {
            if (newKeys.contains(formKey)) {
                continue;
            }
            deleteIfUnreferenced(formKey);
        }
    }

    @Override
    public void recycleByPrefix(String keyPrefix) {
        for (FormDefine form : formDefineServiceImpl.findByKeyPrefix(keyPrefix)) {
            deleteIfUnreferenced(form.getFormkey());
        }
    }

    /**
     * 全库无引用才物理删除：getRefs 与 form 侧删除校验【同一口径】，仍被引用直接保留。
     * 不 try-catch 吞 delete 异常——form 侧 delete 是 @Transactional(REQUIRED 加入本事务)，
     * 抛错瞬间事务即被标记 rollback-only，外层捕获后提交必然 UnexpectedRollbackException。
     */
    private void deleteIfUnreferenced(String formKey) {
        FormDefine form = formDefineServiceImpl.getByKey(formKey);
        if (form == null) {
            return;
        }
        if (!formDefineServiceImpl.getRefs(formKey).isEmpty()) {
            //仍被其他版本（发布/历史快照）或其他模块引用 → 保留
            return;
        }
        formDefineServiceImpl.delete(form.getId());
    }

    // ================= 流程复制 =================

    @Transactional
    @Override
    public java.util.Map<String, String> copyInlineForms(org.farm2.flow.domain.FlowDefine sourceDefine,
                                                         org.farm2.flow.domain.FlowDefine newDefine,
                                                         java.util.List<org.farm2.flow.domain.FlowNode> sourceNodes) {
        java.util.Map<String, String> parasOverrides = new java.util.HashMap<>();
        if (sourceNodes == null) {
            return parasOverrides;
        }
        for (org.farm2.flow.domain.FlowNode node : sourceNodes) {
            if (!"START".equals(node.getNodetype()) && !"USER_FORM".equals(node.getNodetype())) {
                continue;
            }
            try {
                JsonNode parasNode = (node.getParas() == null || node.getParas().isEmpty())
                        ? MAPPER.createObjectNode() : MAPPER.readTree(node.getParas());
                JsonNode boundId = parasNode.get("formDefineId");
                if (boundId == null || boundId.isNull() || boundId.asText().isBlank()) {
                    continue;
                }
                FormDefine sourceForm = formDefineServiceImpl.getById(boundId.asText());
                //只复制本流程的内联表单（KEY 与节点对得上）；绑定悬空/指去别处的防御性跳过——
                //副本节点原样保留旧绑定值（不自愈；发布期该校验会报"内联表单不存在"，与源流程同病同显）
                if (sourceForm == null || !buildInlineFormKey(sourceDefine.getFlowkey(), node.getNodeid())
                        .equals(sourceForm.getFormkey())) {
                    continue;
                }
                //节点名=源表单名去掉「<流程名>-」前缀（与 createInlineForm 命名口径互逆）
                String namePrefix = sourceDefine.getName() + "-";
                String nodeName = sourceForm.getName() != null && sourceForm.getName().startsWith(namePrefix)
                        ? sourceForm.getName().substring(namePrefix.length()) : node.getNodeid();
                FormDefine entity = new FormDefine();
                entity.setName(newDefine.getName() + "-" + nodeName);
                entity.setFormkey(buildInlineFormKey(newDefine.getFlowkey(), node.getNodeid()));
                entity.setCategoryid(findOrCreateCategoryPath(newDefine.getName(), nodeName));
                entity.setNote("节点专属表单：流程[" + newDefine.getFlowkey() + "]节点[" + node.getNodeid() + "]");
                formDefineServiceImpl.insert(entity);
                formVersionServiceImpl.copyTreeToDefine(sourceForm.getId(), entity.getId());
                ObjectNode writable = parasNode instanceof ObjectNode ob ? ob : MAPPER.createObjectNode();
                writable.put("formDefineId", entity.getId());
                writable.put("formKey", entity.getFormkey());
                writable.put("formName", entity.getName());
                parasOverrides.put(node.getNodeid(), MAPPER.writeValueAsString(writable));
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException("流程复制内联表单失败:" + node.getNodeid(), e);
            }
        }
        return parasOverrides;
    }

    /**
     * 静默分类路径 流程/<流程名>/<节点名> 逐级 findOrCreate（按名匹配，不存在则插）。
     * KEY 是锚点，分类只是展示路径，改名不同步。
     */
    private String findOrCreateCategoryPath(String flowName, String nodeName) {
        String parentid = findOrCreateCategory("NONE", "流程");
        parentid = findOrCreateCategory(parentid, flowName);
        parentid = findOrCreateCategory(parentid, nodeName);
        return parentid;
    }

    /** 按父+名找有效分类，找不到则新建 */
    private String findOrCreateCategory(String parentid, String name) {
        for (FormCategory child : formCategoryServiceImpl.getChildren(parentid)) {
            if (name.equals(child.getName())) {
                return child.getId();
            }
        }
        FormCategory entity = new FormCategory();
        entity.setName(name);
        entity.setParentid(parentid);
        entity.setNote("流程内联表单自动分类");
        return formCategoryServiceImpl.insert(entity).getId();
    }
}
