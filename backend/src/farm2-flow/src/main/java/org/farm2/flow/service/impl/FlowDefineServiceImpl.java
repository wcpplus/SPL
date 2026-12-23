package org.farm2.flow.service.impl;

import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.flow.dao.FlowCategoryDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.domain.FlowVersion;
import org.farm2.flow.service.FlowDefineServiceInter;
import org.farm2.flow.service.FlowInlineFormServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 流程定义维护（蓝本 farm2-form FormDefineServiceImpl：KEY 全局唯一不可改、删除保护、锚点清单）
 *
 * @author SPL
 */
@Service
public class FlowDefineServiceImpl implements FlowDefineServiceInter {

    @Autowired
    private FlowDefineDao flowDefineDao;
    @Autowired
    private FlowVersionDao flowVersionDao;
    @Autowired
    private FlowNodeDao flowNodeDao;
    @Autowired
    private FlowCategoryDao flowCategoryDao;
    @Autowired
    private org.farm2.flow.service.FlowBiztypeServiceInter flowBiztypeService;
    @Autowired
    private FlowInstanceDao flowInstanceDao;
    @Autowired
    @org.springframework.context.annotation.Lazy
    private FlowInlineFormServiceInter flowInlineFormServiceImpl;
    @Autowired
    @org.springframework.context.annotation.Lazy
    private org.farm2.flow.service.FlowInstanceServiceInter flowInstanceService;
    @Autowired
    @org.springframework.context.annotation.Lazy
    private org.farm2.flow.service.FlowNodeServiceInter flowNodeServiceImpl;

    @Override
    public DataResult search(DataQuery query) {
        //管理列表默认排序：排序号升序（位次制；有 SORTCODE 的实体一律给默认排序）
        query.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        DataResult result = flowDefineDao.queryData(query);
        //批量补"当前发布版本号"列 PUBVERSION（一次查询，避免逐行 N+1）
        java.util.Set<String> defineIds = new java.util.HashSet<>();
        for (java.util.Map<String, Object> row : result.getData()) {
            Object id = row.get("ID");
            if (id != null) defineIds.add(id.toString());
        }
        if (!defineIds.isEmpty()) {
            java.util.Map<String, Integer> published = new java.util.HashMap<>();
            for (FlowVersion v : flowVersionDao.findPublishedByDefineids(defineIds)) {
                published.put(v.getDefineid(), v.getVersion());
            }
            for (java.util.Map<String, Object> row : result.getData()) {
                Object id = row.get("ID");
                Integer version = id == null ? null : published.get(id.toString());
                if (version != null) {
                    row.put("PUBVERSION", version);
                }
            }
        }
        return result;
    }

    @Transactional
    @Override
    public FlowDefine insert(FlowDefine entity) {
        validateKey(entity.getFlowkey());
        if (flowDefineDao.findByKey(entity.getFlowkey()) != null) {
            throw new RuntimeException("流程标识已被占用:" + entity.getFlowkey());
        }
        if (entity.getScopetype() == null || entity.getScopetype().isEmpty()) {
            entity.setScopetype("0");
        }
        if (entity.getCategoryid() == null || entity.getCategoryid().isEmpty()) {
            entity.setCategoryid("NONE");
        }
        //STARTINTRO 列 NOT NULL：缺省补 0（不展示），防非弹窗调用方 insert 显式 NULL 报错
        if (entity.getStartintro() == null || entity.getStartintro().isEmpty()) {
            entity.setStartintro("0");
        }
        //位次制排序号：先记下用户指定位次（≥1 有效），落库占位 0，插入后统一由 doSort 定最终位次
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        entity.setSortcode(0);
        entity.setIcon(normalizeIcon(entity.getIcon()));
        entity.setPortalTypes(normalizePortalTypes(entity.getPortalTypes()));
        entity.setEmpstatus(normalizeEmpStatus(entity.getEmpstatus()));
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        flowDefineDao.insert(entity);
        //指定位次插入 or 追加同分类末尾；同时自愈整组断号/重号
        List<FlowDefine> siblings = findByCategoryid(entity.getCategoryid());
        if (userSortcode != null) {
            FarmSortUtils.doSort(siblings, entity.getId(), userSortcode, FlowDefine::getId,
                    FlowDefine::getSortcode, FlowDefine::setSortcode, flowDefineDao::update);
        } else {
            FarmSortUtils.doSortToEnd(siblings, entity.getId(), FlowDefine::getId,
                    FlowDefine::getSortcode, FlowDefine::setSortcode, flowDefineDao::update);
        }
        return entity;
    }

    @Transactional
    @Override
    public FlowDefine update(FlowDefine entity) {
        FlowDefine saveEntity = getById(entity.getId());
        FarmExceptionUtils.throwNullEx(saveEntity, I18n.msg("流程定义不存在:?", entity.getId()));
        if (!saveEntity.getFlowkey().equals(entity.getFlowkey())) {
            throw new RuntimeException("流程标识不允许修改（业务按标识发起，改动会导致绑定失效）");
        }
        //位次制排序号：变化时由 doSort 重排同分类组（0/未传=不重排；分类同改时按新分类作用域），不在白名单直改
        boolean categoryChanged = entity.getCategoryid() != null && !entity.getCategoryid().isEmpty()
                && !entity.getCategoryid().equals(saveEntity.getCategoryid());
        boolean sortChanged = entity.getSortcode() != null && !entity.getSortcode().equals(saveEntity.getSortcode());
        //只复制允许编辑的字段（白名单）
        saveEntity.setName(entity.getName());
        saveEntity.setScopetype(entity.getScopetype());
        saveEntity.setScopekeys(entity.getScopekeys());
        //空串=不限制：通用 update 跳过 null 但写空串，故取消勾选能正常清空（无需专用 clear 语句）
        saveEntity.setEmpstatus(normalizeEmpStatus(entity.getEmpstatus()));
        saveEntity.setTitletpl(entity.getTitletpl());
        if (entity.getCategoryid() != null && !entity.getCategoryid().isEmpty()) {
            saveEntity.setCategoryid(entity.getCategoryid());
        }
        String normalizedIcon = normalizeIcon(entity.getIcon());
        //通用 update 跳过 null 字段：从有图标改为清除时，需专用语句置 NULL
        boolean needClearIcon = normalizedIcon == null && saveEntity.getIcon() != null;
        saveEntity.setIcon(normalizedIcon);
        String normalizedPortalTypes = normalizePortalTypes(entity.getPortalTypes());
        //门户类型清除同理：null 不进通用 update，需专用语句置 NULL
        boolean needClearPortalTypes = normalizedPortalTypes == null && saveEntity.getPortalTypes() != null;
        saveEntity.setPortalTypes(normalizedPortalTypes);
        saveEntity.setState(entity.getState());
        saveEntity.setNote(entity.getNote());
        //发起介绍开关：未传（其他调用方）保持原值——saveEntity 已载库值，置 null 会被通用 update 跳过
        if (entity.getStartintro() != null && !entity.getStartintro().isEmpty()) {
            saveEntity.setStartintro(entity.getStartintro());
        }
        FarmDbFields.initUpdateBean(saveEntity, FarmUserContextLoader.getCurrentUser());
        flowDefineDao.update(saveEntity);
        if (needClearIcon) {
            flowDefineDao.clearIcon(entity.getId());
        }
        if (needClearPortalTypes) {
            flowDefineDao.clearPortalTypes(entity.getId());
        }
        //位次重排：≥1=插入目标位次（同分类其余自动让位）；0/未给位次但分类变了=落新分类末尾
        if (categoryChanged || sortChanged) {
            List<FlowDefine> siblings = findByCategoryid(saveEntity.getCategoryid());
            Integer target = sortChanged && entity.getSortcode() >= 1 ? entity.getSortcode() : null;
            if (target != null) {
                FarmSortUtils.doSort(siblings, saveEntity.getId(), target, FlowDefine::getId,
                        FlowDefine::getSortcode, FlowDefine::setSortcode, flowDefineDao::update);
            } else {
                FarmSortUtils.doSortToEnd(siblings, saveEntity.getId(), FlowDefine::getId,
                        FlowDefine::getSortcode, FlowDefine::setSortcode, flowDefineDao::update);
            }
        }
        return saveEntity;
    }

    /** 整链级联删除（单事务）：实例存在性校验 → 节点参数行 → 内联表单（face 引用校验兜底）→ 版本行 → 定义行。 */
    @Transactional
    @Override
    public void delete(String id) {
        FlowDefine define = flowDefineDao.findById(id);
        FarmExceptionUtils.throwNullEx(define, I18n.msg("流程定义不存在:?", id));
        //存在运行中(STATE=1)/异常(STATE=5)正式实例时拒删：实例锚定本流程版本快照，删定义后实例无法解析。
        //DEBUG 试运行实例不拦截（实例管理列表同口径排除）：属测试数据，随本删除级联物理回收
        int activeInstances = flowInstanceDao.countByFlowkeyAndStates(define.getFlowkey(),
                java.util.Set.of(org.farm2.flow.enums.FlowInstanceState.RUNNING,
                        org.farm2.flow.enums.FlowInstanceState.ERROR));
        if (activeInstances > 0) {
            throw new RuntimeException("流程存在运行中/异常的实例（" + activeInstances
                    + " 个），请等待办结后再删除:" + define.getName());
        }
        //级联回收该流程全部试运行实例（未点"结束并清理"的遗留孤儿在此收口）
        flowInstanceService.clearDebugInstances(define.getFlowkey());
        for (FlowVersion version : flowVersionDao.findByDefineid(id)) {
            flowNodeDao.deleteByVersionid(version.getId());
        }
        //内联表单随流程回收（KEY 前缀 FLOW_<流程KEY>_；无引用才删，被意外引用保留，不阻断删除）
        flowInlineFormServiceImpl.recycleByPrefix("FLOW_" + define.getFlowkey() + "_");
        flowVersionDao.deleteByDefineid(id);
        flowDefineDao.deleteById(id);
    }

    /** 复制（整链单事务）：新定义 → 底本版本（草稿优先/无草稿取当前发布）→ 内联表单复制重映射 → 节点参数复制 */
    @Transactional
    @Override
    public FlowDefine copyDefine(String sourceId, String newName, String newFlowkey, String categoryid) {
        FlowDefine source = flowDefineDao.findById(sourceId);
        FarmExceptionUtils.throwNullEx(source, I18n.msg("流程定义不存在:?", sourceId));
        if (newName == null || newName.isBlank()) {
            throw new RuntimeException("请填写新流程名称");
        }
        //目标分类：非空归入指定分类（与批量设置分类同口径校验），空=继承源流程分类
        String targetCtg = source.getCategoryid();
        if (categoryid != null && !categoryid.isBlank()) {
            targetCtg = categoryid.trim();
            if (!"NONE".equals(targetCtg) && flowCategoryDao.findById(targetCtg) == null) {
                throw new RuntimeException("目标分类不存在:" + targetCtg);
            }
        }
        //变量引用前缀重映射：上下文变量 key=表单KEY.字段KEY，内联表单 KEY 随新流程标识改前缀
        //（FLOW_<源KEY>_ → FLOW_<新KEY>_），连线条件/标题模板/VAR_SET/动作映射中的旧引用须一并替换，
        //否则副本静默引用不存在的变量（发布校验对 FLOW_ 前缀 key 不做存在性硬拦）。
        //注意节点 PARAS 必须先替换、后由 copyInlineForms 写新绑定——新标识若为源标识+"_"后缀
        //（如 SRC→SRC_2），先写新绑定再替换会把新 KEY 二次替换坏。
        String oldPrefix = "FLOW_" + source.getFlowkey() + "_";
        String newPrefix = "FLOW_" + (newFlowkey == null ? null : newFlowkey.trim()) + "_";
        FlowDefine target = new FlowDefine();
        target.setName(newName.trim());
        target.setFlowkey(newFlowkey == null ? null : newFlowkey.trim());
        target.setScopetype(source.getScopetype());
        target.setScopekeys(source.getScopekeys());
        target.setEmpstatus(source.getEmpstatus());
        target.setTitletpl(replaceVarPrefix(source.getTitletpl(), oldPrefix, newPrefix));
        target.setCategoryid(targetCtg);
        target.setNote(source.getNote());
        target.setIcon(source.getIcon());
        target.setPortalTypes(source.getPortalTypes());
        target.setStartintro(source.getStartintro());
        //与新建一致默认启用；未发布不会出现在发起中心/门户，无提前曝光风险
        target.setState("1");
        insert(target);//KEY 格式+唯一校验、排序号追加同分类末尾
        //底本=草稿优先、无草稿取当前发布；源无任何版本=空流程（仅继承定义属性）
        FlowVersion base = firstRow(flowVersionDao.findByDefineidAndState(sourceId,
                org.farm2.flow.enums.FlowVersionState.DRAFT));
        if (base == null) {
            base = firstRow(flowVersionDao.findByDefineidAndState(sourceId,
                    org.farm2.flow.enums.FlowVersionState.PUBLISHED));
        }
        if (base != null) {
            FlowVersion draft = new FlowVersion();
            draft.setDefineid(target.getId());
            draft.setState(org.farm2.flow.enums.FlowVersionState.DRAFT);
            draft.setVersion(0);
            draft.setFlowjson(replaceVarPrefix(base.getFlowjson(), oldPrefix, newPrefix));
            draft.setNote(base.getNote());
            FarmDbFields.initInsertBean(draft, FarmUserContextLoader.getCurrentUser());
            draft.setState(org.farm2.flow.enums.FlowVersionState.DRAFT);//覆盖默认 STATE='1'
            flowVersionDao.insert(draft);
            List<org.farm2.flow.domain.FlowNode> sourceNodes = flowNodeDao.findByVersionid(base.getId());
            List<org.farm2.flow.domain.FlowNode> replacedNodes = new java.util.ArrayList<>();
            for (org.farm2.flow.domain.FlowNode node : sourceNodes) {
                org.farm2.flow.domain.FlowNode replaced = new org.farm2.flow.domain.FlowNode();
                replaced.setNodeid(node.getNodeid());
                replaced.setNodetype(node.getNodetype());
                replaced.setParas(replaceVarPrefix(node.getParas(), oldPrefix, newPrefix));
                replacedNodes.add(replaced);
            }
            java.util.Map<String, String> parasOverrides = new java.util.HashMap<>(
                    flowInlineFormServiceImpl.copyInlineForms(source, target, replacedNodes));
            //未被内联表单重映射覆盖、但 PARAS 含旧前缀的节点（VAR_SET/动作映射/事件模板等）一并进覆盖表
            for (int i = 0; i < sourceNodes.size(); i++) {
                String nodeid = sourceNodes.get(i).getNodeid();
                String replacedParas = replacedNodes.get(i).getParas();
                if (!parasOverrides.containsKey(nodeid)
                        && !java.util.Objects.equals(sourceNodes.get(i).getParas(), replacedParas)) {
                    parasOverrides.put(nodeid, replacedParas);
                }
            }
            flowNodeServiceImpl.copyNodes(base.getId(), draft.getId(), parasOverrides);
        }
        return target;
    }

    /** 变量引用前缀整体替换（null 安全；前缀为大写标识符 FLOW_<KEY>_，误伤面限于用户手写的同名字面量） */
    private String replaceVarPrefix(String text, String oldPrefix, String newPrefix) {
        if (text == null || text.isEmpty() || oldPrefix.equals(newPrefix)) {
            return text;
        }
        return text.replace(oldPrefix, newPrefix);
    }

    private FlowVersion firstRow(List<FlowVersion> rows) {
        return rows == null || rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional
    @Override
    public void batchSetCategory(List<String> ids, String categoryid) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请选择要移动的流程定义");
        }
        String ctg = (categoryid == null || categoryid.isEmpty()) ? "NONE" : categoryid;
        if (!"NONE".equals(ctg) && flowCategoryDao.findById(ctg) == null) {
            throw new RuntimeException("目标分类不存在:" + ctg);
        }
        for (String id : ids) {
            FlowDefine exist = flowDefineDao.findById(id);
            FarmExceptionUtils.throwNullEx(exist, I18n.msg("流程定义不存在:?", id));
            exist.setCategoryid(ctg);
            FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
            flowDefineDao.update(exist);
            //位次制：落目标分类末尾（沿用分类 move 先例；同时自愈目标组断号/重号）
            FarmSortUtils.doSortToEnd(findByCategoryid(ctg), id, FlowDefine::getId,
                    FlowDefine::getSortcode, FlowDefine::setSortcode, flowDefineDao::update);
        }
    }

    /** 同分类全部定义（排序重排作用域；定义为物理删除，无需过滤状态） */
    private List<FlowDefine> findByCategoryid(String categoryid) {
        return flowDefineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("CATEGORYID", categoryid, "="))
                        .setCount(false).setPageSizeAll())
                .getData(FlowDefine.class);
    }

    @Transactional
    @Override
    public void batchSetState(List<String> ids, String state) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("请选择要操作的流程定义");
        }
        if (!"1".equals(state) && !"0".equals(state)) {
            throw new RuntimeException("非法的目标状态:" + state);
        }
        for (String id : ids) {
            FlowDefine exist = flowDefineDao.findById(id);
            FarmExceptionUtils.throwNullEx(exist, I18n.msg("流程定义不存在:?", id));
            exist.setState(state);
            FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
            flowDefineDao.update(exist);
        }
    }

    @Override
    public FlowDefine getById(String id) {
        return flowDefineDao.findById(id);
    }

    @Override
    public FlowDefine getByKey(String flowkey) {
        return flowDefineDao.findByKey(flowkey);
    }

    /** 图标名规范化：空白→null（走前端启发式）；仅允许字母开头的字母/数字组件名（≤64，PascalCase），非法抛错 */
    private String normalizeIcon(String icon) {
        if (icon == null || icon.isBlank()) {
            return null;
        }
        String value = icon.trim();
        if (!value.matches("^[A-Za-z][A-Za-z0-9]{0,63}$")) {
            throw new RuntimeException("流程图标名称非法（仅允许字母开头的字母/数字组合，最长64）:" + value);
        }
        return value;
    }

    /**
     * 业务类型规范化：去空/去重/按分组表排序号排列/不存在的 key 拒绝；空串→null（普通流程）。
     * 校验含禁用分组（存量标签不因禁用报错），动态口径见 FlowBiztypeServiceInter。
     */
    private String normalizePortalTypes(String portalTypes) {
        return flowBiztypeService.normalizePortalTypes(portalTypes);
    }

    /**
     * 任职状态规范化：去空白/去重/过滤 0~4 之外的非法码（DTO 正则之外的防御层），保序逗号拼接；
     * 空白→空串（语义=不限制；落空串而非 null，使"清空全部勾选"能经通用 update 写库）。
     */
    private String normalizeEmpStatus(String empstatus) {
        if (empstatus == null || empstatus.isBlank()) {
            return "";
        }
        java.util.LinkedHashSet<String> codes = new java.util.LinkedHashSet<>();
        for (String c : empstatus.split(",")) {
            String t = c.trim();
            if (!t.isEmpty() && t.matches("^[0-4]$")) {
                codes.add(t);
            }
        }
        return String.join(",", codes);
    }

    /** KEY 格式：大写字母开头的字母/数字/下划线 2~64 位 */
    private void validateKey(String flowkey) {
        if (flowkey == null || !flowkey.matches("^[A-Z][A-Z0-9_]{1,63}$")) {
            throw new RuntimeException("流程标识须为大写字母开头的字母/数字/下划线(2~64位):" + flowkey);
        }
    }
}
