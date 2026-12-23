package org.farm2.flow.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowNodeDto;
import org.farm2.flow.dto.FlowPublishResultDto;
import org.farm2.flow.enums.FlowVersionState;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.flow.service.FlowNodeServiceInter;
import org.farm2.flow.service.FlowVersionServiceInter;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程版本维护（蓝本 farm2-form FormVersionServiceImpl：草稿/发布/历史三态 + 发布整树复制冻结）。
 * 发布动作：结构校验 → 级联发布内联表单 → 落草稿 → 复制新发布版本 → 旧发布置历史。
 *
 * @author SPL
 */
@Service
public class FlowVersionServiceImpl implements FlowVersionServiceInter {

    /** 内联表单 KEY 前缀（FLOW_<流程KEY>_<节点ID>，见设计文档决策补充#2） */
    private static final String INLINE_FORM_KEY_PREFIX = "FLOW_";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private FlowVersionDao flowVersionDao;
    @Autowired
    private FlowNodeServiceInter flowNodeServiceImpl;
    @Autowired
    private FormDefineServiceInter formDefineServiceImpl;
    @Autowired
    private FormVersionServiceInter formVersionServiceImpl;
    @Autowired
    private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Autowired
    private org.farm2.flow.engine.FlowConditionEvaluator conditionEvaluator;
    @Autowired
    private org.farm2.auth.dao.UserRoleDao userRoleDao;
    /** AI 能力 SPI：发布时校验 AI 节点引用应用存在性；缺席跳过存在性检查 */
    @Autowired(required = false)
    private org.farm2.flow.face.AiAppRunFace aiRunFace;
    @Autowired
    private org.farm2.flow.node.FlowBizActionRegistry bizActionRegistry;
    @Autowired
    private org.farm2.flow.node.FlowDynamicFieldRegistry dynamicFieldRegistry;

    /** ROLE 规则候选人数警告阈值：多候选人=逐人建待办+通知，超过即设计期提醒扇出风险 */
    private static final int ROLE_FANOUT_WARN_THRESHOLD = 100;

    @Override
    public FlowDraftDto getDraft(String defineid) {
        FlowVersion draft = getDraftRow(defineid, false);
        if (draft != null) {
            return buildDto(draft);
        }
        //无草稿：从当前发布复制为草稿（图+节点参数一并复制）
        FlowVersion published = getPublishedRow(defineid);
        if (published != null) {
            draft = copyVersionRow(published, FlowVersionState.DRAFT, 0, null);
            flowNodeServiceImpl.copyNodes(published.getId(), draft.getId());
            return buildDto(draft);
        }
        //无任何版本：空图
        return new FlowDraftDto();
    }

    @Transactional
    @Override
    public FlowDraftDto saveDraft(String defineid, FlowDraftDto draftDto) {
        //0. 兜底确保每个 START/USER_FORM 节点 1:1 绑定专属表单（缺则自动创建回写）
        ensureInlineForms(defineid, draftDto);
        FlowVersion draft = getDraftRow(defineid, true);
        persistDraft(draft, draftDto);
        return buildDto(draft);
    }

    @Transactional
    @Override
    public FlowPublishResultDto publish(String defineid, FlowDraftDto draftDto) {
        //0. 兜底确保每个 START/USER_FORM 节点 1:1 绑定专属表单（缺则自动创建回写）
        ensureInlineForms(defineid, draftDto);
        //1. 图结构 + AI/事件触发/业务动作节点参数校验（不合法直接抛错，不落库）
        Map<String, org.farm2.flow.dto.FlowVarLeaf> knownLeaves =
                flowNodeServiceImpl.collectVarLeaves(defineid, draftDto.getNodes()).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                org.farm2.flow.dto.FlowVarLeaf::getKey, leaf -> leaf,
                                (a, b) -> a));
        //一次解析视图：结构校验与下文警告收集复用（flowjson 解析 1 次、Analyzer 1 次）
        FlowPublishReview review = FlowPublishReview.of(draftDto.getFlowjson());
        review.validate(conditionEvaluator, draftDto.getNodes(), aiRunFace,
                bizActionRegistry, dynamicFieldRegistry, knownLeaves, false);
        //2. 级联发布内联表单（失败整体回滚；允许无字段空表单=纯按钮审批节点）
        cascadePublishInlineForms(draftDto);
        //3. 落草稿
        FlowVersion draft = getDraftRow(defineid, true);
        persistDraft(draft, draftDto);
        //4. 新版本号=定义内最大版本+1，复制发布版本（发布即冻结）
        int newVersion = 1;
        for (FlowVersion row : flowVersionDao.findByDefineid(defineid)) {
            if (row.getVersion() != null && row.getVersion() >= newVersion) {
                newVersion = row.getVersion() + 1;
            }
        }
        FlowVersion newPublished = copyVersionRow(draft, FlowVersionState.PUBLISHED,
                newVersion, FarmTimeTool.getTimeDate14());
        flowNodeServiceImpl.copyNodes(draft.getId(), newPublished.getId());
        //5. 旧发布行全部置历史（排除新行）
        for (FlowVersion row : flowVersionDao.findByDefineidAndState(defineid, FlowVersionState.PUBLISHED)) {
            if (!row.getId().equals(newPublished.getId())) {
                row.setState(FlowVersionState.HISTORY);
                FarmDbFields.initUpdateBean(row, FarmUserContextLoader.getCurrentUser());
                flowVersionDao.update(row);
            }
        }
        FlowPublishResultDto result = new FlowPublishResultDto(newPublished.getId(), newVersion);
        List<String> warnings = buildRoleFanoutWarnings(draftDto, review.dataTitleOrIds());
        warnings.addAll(review.warnings(draftDto.getNodes(), bizActionRegistry));
        result.setWarnings(warnings);
        return result;
    }

    /**
     * 发布警告（非阻断）：ROLE 规则候选人数超阈值——运行时逐人建待办+站内通知，
     * 大角色会扇出；提示改用更精确规则（USER 指定人/MANAGER 上级/DUTY_UPORG）。
     *
     * @param titles 节点 id → 展示名（由 FlowPublishReview 提供，免再次解析 flowjson）
     */
    private List<String> buildRoleFanoutWarnings(FlowDraftDto draftDto,
                                                 java.util.Map<String, String> titles) {
        List<String> warnings = new java.util.ArrayList<>();
        if (draftDto.getNodes() == null) {
            return warnings;
        }
        for (FlowNodeDto node : draftDto.getNodes()) {
            if (!"USER_FORM".equals(node.getNodetype()) || node.getParas() == null) {
                continue;
            }
            try {
                JsonNode paras = MAPPER.readTree(node.getParas());
                if (!"ROLE".equals(paras.path("assigneeRule").asText(""))) {
                    continue;
                }
                Set<String> roleIds = new HashSet<>();
                for (JsonNode key : paras.path("assigneeKeys")) {
                    String v = key.asText("");
                    if (!v.isBlank()) {
                        roleIds.add(v);
                    }
                }
                if (roleIds.isEmpty()) {
                    continue;
                }
                int members = userRoleDao.findUserkeysByRoleIds(roleIds).size();
                if (members > ROLE_FANOUT_WARN_THRESHOLD) {
                    warnings.add("节点「" + titles.getOrDefault(node.getNodeid(), node.getNodeid())
                            + "」按角色解析候选人 " + members + " 人，运行时将产生同数待办与站内通知；"
                            + "建议改用更精确的执行人规则（指定人员/上级/上级机构职务）");
                }
            } catch (Exception e) {
                //单节点解析失败跳过（发布校验已保证 paras 合法性）
            }
        }
        return warnings;
    }

    @Override
    public List<FlowVersion> getVersions(String defineid) {
        //排序：草稿恒在最上（比发布更新），其余按版本号倒序（当前发布→历史）
        List<FlowVersion> rows = new java.util.ArrayList<>(flowVersionDao.findByDefineid(defineid));
        rows.sort((a, b) -> {
            boolean aDraft = FlowVersionState.DRAFT.equals(a.getState());
            boolean bDraft = FlowVersionState.DRAFT.equals(b.getState());
            if (aDraft != bDraft) {
                return aDraft ? -1 : 1;
            }
            int av = a.getVersion() == null ? 0 : a.getVersion();
            int bv = b.getVersion() == null ? 0 : b.getVersion();
            return Integer.compare(bv, av);
        });
        return rows;
    }

    @Override
    public FlowDraftDto getVersionDto(String versionid) {
        FlowVersion version = flowVersionDao.findById(versionid);
        if (version == null) {
            return null;
        }
        return buildDto(version);
    }

    @Override
    public FlowVersion getPublishedRow(String defineid) {
        List<FlowVersion> rows = flowVersionDao.findByDefineidAndState(defineid, FlowVersionState.PUBLISHED);
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional
    @Override
    public void resetToPublished(String defineid) {
        //源=当前已发布版本（state=1，即最近一次发布）；无发布则拒绝
        FlowVersion source = getPublishedRow(defineid);
        if (source == null) {
            throw new RuntimeException("流程尚未发布，无已发布版本可重置");
        }
        //1. 流程草稿恢复为当前发布的流程图/条件/绑定
        FlowDraftDto dto = buildDto(source);
        dto.setNote("重置为已发布版本 v" + source.getVersion());
        FlowVersion draft = getDraftRow(defineid, true);
        persistDraft(draft, dto);
        //2. 引用的每个内联表单：草稿重置为其当前发布版本（丢弃表单未发布改动）
        for (String formDefineId : collectInlineFormDefineIds(dto.getNodes())) {
            FormTreeDto publishedTree = formVersionServiceImpl.getPublished(formDefineId);
            if (publishedTree != null) {
                formVersionServiceImpl.saveDraft(formDefineId, publishedTree);
            }
        }
    }

    /** 收集节点参数里引用的内联表单 FormDefineId（去重；仅 FLOW_ 前缀的专属表单） */
    private Set<String> collectInlineFormDefineIds(List<FlowNodeDto> nodes) {
        Set<String> formDefineIds = new HashSet<>();
        for (FlowNodeDto node : nodes == null ? List.<FlowNodeDto>of() : nodes) {
            String formKey = extractJsonField(node.getParas(), "formKey");
            String formDefineId = extractJsonField(node.getParas(), "formDefineId");
            if (formKey != null && formKey.startsWith(INLINE_FORM_KEY_PREFIX)
                    && formDefineId != null && !formDefineId.isBlank()) {
                formDefineIds.add(formDefineId);
            }
        }
        return formDefineIds;
    }

    /** 读取节点 PARAS JSON 中的字符串字段（异常返回 null） */
    private String extractJsonField(String paras, String field) {
        if (paras == null || paras.isEmpty()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(paras).get(field);
            return node == null || node.isNull() ? null : node.asText();
        } catch (Exception e) {
            return null;
        }
    }

    //---------------- 内部实现 ----------------

    /**
     * 级联发布内联表单：扫节点参数里 formKey 以 FLOW_ 开头的引用，
     * 有内容草稿则级联发布；既无发布版又无内容草稿则拒绝发布（防流程发布后启动取不到表单）。
     */
    private void cascadePublishInlineForms(FlowDraftDto draftDto) {
        Set<String> formKeys = new HashSet<>();
        if (draftDto.getNodes() != null) {
            for (FlowNodeDto node : draftDto.getNodes()) {
                String formKey = extractFormKey(node.getParas());
                if (formKey != null && formKey.startsWith(INLINE_FORM_KEY_PREFIX)) {
                    formKeys.add(formKey);
                }
            }
        }
        for (String formKey : formKeys) {
            FormDefine formDefine = formDefineServiceImpl.getByKey(formKey);
            if (formDefine == null) {
                throw new RuntimeException("内联表单不存在:" + formKey + "（可能已被删除，请重新配置节点表单）");
            }
            FormVersion published = formVersionServiceImpl.getPublishedRow(formDefine.getId());
            FormTreeDto draftTree = formVersionServiceImpl.getDraft(formDefine.getId());
            boolean hasDraftContent = draftTree != null && draftTree.getGroups() != null
                    && !draftTree.getGroups().isEmpty();
            //有草稿内容→发布最新草稿；无内容且从未发布→发布一个空版本（纯按钮审批节点），
            //保证运行时 getPublished 非空。已有发布且草稿为空：沿用旧发布，不产空版本号。
            if (hasDraftContent || published == null) {
                formVersionServiceImpl.publish(formDefine.getId(), draftTree);
            }
        }
    }

    /**
     * 兜底确保：每个 START/USER_FORM 节点 1:1 绑定专属表单。节点配置弹窗打开时已先行 ensure，
     * 这里委托内联表单服务再覆盖直接保存/历史数据等任意入口，保证"节点即表单"口径一致。
     */
    private void ensureInlineForms(String defineid, FlowDraftDto draftDto) {
        flowInlineFormServiceImpl.ensureNodeForms(defineid, draftDto.getNodes());
    }

    /** 从节点参数 JSON 提取 formKey（无则 null） */
    private String extractFormKey(String paras) {
        if (paras == null || paras.isEmpty()) {
            return null;
        }
        try {
            JsonNode node = MAPPER.readTree(paras).get("formKey");
            return node == null || node.isNull() ? null : node.asText();
        } catch (Exception e) {
            return null;
        }
    }

    /** 取草稿行；create=true 时不存在则创建（归属 defineid） */
    private FlowVersion getDraftRow(String defineid, boolean create) {
        List<FlowVersion> rows = flowVersionDao.findByDefineidAndState(defineid, FlowVersionState.DRAFT);
        if (!rows.isEmpty()) {
            return rows.get(0);
        }
        if (!create) {
            return null;
        }
        FlowVersion draft = new FlowVersion();
        draft.setDefineid(defineid);
        draft.setVersion(0);
        FarmDbFields.initInsertBean(draft, FarmUserContextLoader.getCurrentUser());
        draft.setState(FlowVersionState.DRAFT);//覆盖默认 STATE='1'
        flowVersionDao.insert(draft);
        return draft;
    }

    /** 草稿落库：FLOWJSON/备注更新 + 节点参数整批重建 + 解除引用的内联表单孤儿回收 */
    private void persistDraft(FlowVersion draft, FlowDraftDto draftDto) {
        Set<String> oldFormKeys = collectInlineFormKeys(draft.getId());
        draft.setFlowjson(draftDto.getFlowjson());
        draft.setNote(draftDto.getNote());
        FarmDbFields.initUpdateBean(draft, FarmUserContextLoader.getCurrentUser());
        flowVersionDao.update(draft);
        flowNodeServiceImpl.saveNodes(draft.getId(), draftDto.getNodes());
        flowInlineFormServiceImpl.recycleOrphans(oldFormKeys, collectInlineFormKeys(draft.getId()));
    }

    /** 收集版本节点参数里引用的内联表单 KEY（FLOW_ 前缀；孤儿回收差集用） */
    private Set<String> collectInlineFormKeys(String versionid) {
        Set<String> keys = new HashSet<>();
        for (FlowNodeDto node : flowNodeServiceImpl.loadNodes(versionid)) {
            String formKey = extractFormKey(node.getParas());
            if (formKey != null && formKey.startsWith(INLINE_FORM_KEY_PREFIX)) {
                keys.add(formKey);
            }
        }
        return keys;
    }

    /** 复制版本行（DEFINEID 延续；节点参数另行复制） */
    private FlowVersion copyVersionRow(FlowVersion source, String state, int version, String publishTime) {
        FlowVersion target = new FlowVersion();
        target.setDefineid(source.getDefineid());
        target.setVersion(version);
        target.setFlowjson(source.getFlowjson());
        target.setPublishtime(publishTime);
        target.setNote(source.getNote());
        FarmDbFields.initInsertBean(target, FarmUserContextLoader.getCurrentUser());
        target.setState(state);
        flowVersionDao.insert(target);
        return target;
    }

    /** 组装版本图响应（版本行 + 节点参数） */
    private FlowDraftDto buildDto(FlowVersion version) {
        FlowDraftDto dto = new FlowDraftDto();
        dto.setId(version.getId());
        dto.setVersion(version.getVersion());
        dto.setFlowjson(version.getFlowjson());
        dto.setNote(version.getNote());
        dto.setNodes(flowNodeServiceImpl.loadNodes(version.getId()));
        return dto;
    }
}
