package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfTalignDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfTargetServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 战略目标
 * <p>
 * 核心规则（P1-详设 §3.2）：
 * ①层级×绑定联动校验；②业务字段变更=VERSION+1+perf_audit 留痕（变更原因必填），
 * STATE 禁用/恢复与删除也写 audit（不触版本）；③实质字段变更发 TARGET.UPDATE 事件
 * 提醒下游复核（受影响面=子孙目标+绑定指标，top-50+总数；对齐目标 P1-F3 补上）；
 * ④删除保护=子节点/指标绑定拒绝、对齐关系级联删留痕。
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfTargetServiceImpl implements PerfTargetServiceInter {

    @Autowired
    private PerfTargetDao perfTargetDao;
    @Autowired
    private PerfTtagDao perfTtagDao;
    @Autowired
    private PerfTalignDao perfTalignDao;
    @Autowired
    private PerfAuditServiceInter perfAuditService;

    /** 触版本字段集（任一变更=VERSION+1+audit+变更原因必填） */
    private static final Set<String> VERSION_FIELDS = Set.of(
            "NAME", "TGTLEVEL", "ORGID", "POSTID", "OWNERKEY",
            "CYCLETYPE", "BEGINDATE", "ENDDATE", "VISRANGE", "TAGS", "CONTENT");
    /** 实质字段集（变更时发 TARGET.UPDATE 事件提醒下游复核；TAGS/VISRANGE/CYCLETYPE 只+版本不发事件防轰炸） */
    private static final Set<String> SUBSTANTIVE_FIELDS = Set.of(
            "NAME", "TGTLEVEL", "ORGID", "POSTID", "OWNERKEY",
            "BEGINDATE", "ENDDATE", "CONTENT");
    /** 事件载荷受影响面截断条数（top-N+总数） */
    private static final int AFFECTED_TOP_N = 50;

    @Transactional
    @Override
    public PerfTarget insertPerfTargetEntity(PerfTarget entity) {
        validateAndNormalize(entity);
        entity.setVersion(1);
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        // 根节点兜底：parentid 为空一律视为根（'NONE'），否则 initTreeCode 拼父节点 treecode 时 NPE
        if (StringUtils.isBlank(entity.getParentid())) {
            entity.setParentid("NONE");
        }
        // 审计字段自动填充，禁止手工赋值
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        perfTargetDao.insert(entity);
        //[tree：树形结构使用] 插入后必须构造 treecode
        initTreeCode(entity.getId());
        // initTreeCode 只把 treecode 更新到了 DB，需回写到当前返回对象
        PerfTarget withTreecode = perfTargetDao.findById(entity.getId());
        if (withTreecode != null) {
            entity.setTreecode(withTreecode.getTreecode());
        }
        if (userSortcode != null) {
            doSort(entity.getId(), entity.getParentid(), userSortcode);
        } else {
            //未指定排序位：追加同级末尾（越界自动收敛，存量断号/重号一并自愈）
            doSort(entity.getId(), entity.getParentid(),
                    perfTargetDao.findByParentId(entity.getParentid()).size());
        }
        return entity;
    }

    @Transactional
    @Override
    public PerfTarget editPerfTargetEntity(PerfTarget entity, String reason) {
        PerfTarget saveEntity = getPerfTargetById(entity.getId());
        FarmExceptionUtils.throwNullEx(saveEntity, I18n.msg("目标不存在:?", entity.getId()));
        //编辑不可改树位置（parentid/treecode 由移动接口维护）；sortcode 变化触发同级重排
        boolean sortChanged = entity.getSortcode() != null && !entity.getSortcode().equals(saveEntity.getSortcode());
        //层级×绑定归一（层级变更时不再适用的绑定字段重置 NONE）后再做变更检测
        entity.setId(saveEntity.getId());
        validateAndNormalize(entity);
        //变更检测（触版本字段集）
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        collectChange(before, after, "NAME", saveEntity.getName(), entity.getName());
        collectChange(before, after, "TGTLEVEL", saveEntity.getTgtlevel(), entity.getTgtlevel());
        collectChange(before, after, "ORGID", saveEntity.getOrgid(), entity.getOrgid());
        collectChange(before, after, "POSTID", saveEntity.getPostid(), entity.getPostid());
        collectChange(before, after, "OWNERKEY", saveEntity.getOwnerkey(), entity.getOwnerkey());
        collectChange(before, after, "CYCLETYPE", saveEntity.getCycletype(), entity.getCycletype());
        collectChange(before, after, "BEGINDATE", saveEntity.getBegindate(), entity.getBegindate());
        collectChange(before, after, "ENDDATE", saveEntity.getEnddate(), entity.getEnddate());
        collectChange(before, after, "VISRANGE", saveEntity.getVisrange(), entity.getVisrange());
        collectChange(before, after, "TAGS", saveEntity.getTags(), entity.getTags());
        collectChange(before, after, "CONTENT", saveEntity.getContent(), entity.getContent());
        boolean substantiveChanged = before.keySet().stream().anyMatch(SUBSTANTIVE_FIELDS::contains);
        //STATE 变更单独留痕（DISABLE/ENABLE，不触版本）
        String oldState = saveEntity.getState();
        boolean stateChanged = entity.getState() != null && !entity.getState().isBlank()
                && !entity.getState().equals(oldState);
        if (!before.isEmpty()) {
            if (StringUtils.isBlank(reason)) {
                throw new RuntimeException("目标业务字段发生变更，请填写变更原因（版本管理与变更留痕要求）");
            }
            saveEntity.setVersion((saveEntity.getVersion() == null ? 1 : saveEntity.getVersion()) + 1);
            saveEntity.setName(entity.getName());
            saveEntity.setTgtlevel(entity.getTgtlevel());
            saveEntity.setOrgid(entity.getOrgid());
            saveEntity.setPostid(entity.getPostid());
            saveEntity.setOwnerkey(entity.getOwnerkey());
            saveEntity.setCycletype(entity.getCycletype());
            saveEntity.setBegindate(entity.getBegindate());
            saveEntity.setEnddate(entity.getEnddate());
            saveEntity.setVisrange(entity.getVisrange());
            saveEntity.setTags(entity.getTags());
            saveEntity.setContent(entity.getContent());
            perfAuditService.append("TARGET", saveEntity.getId(), "EDIT", before, after, reason);
        }
        if (stateChanged) {
            saveEntity.setState(entity.getState());
            perfAuditService.append("TARGET", saveEntity.getId(),
                    "1".equals(entity.getState()) ? "ENABLE" : "DISABLE",
                    Map.of("STATE", oldState), Map.of("STATE", entity.getState()), reason);
        }
        //NOTE 随时可改不触版本不留痕
        saveEntity.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(saveEntity, FarmUserContextLoader.getCurrentUser());
        perfTargetDao.update(saveEntity);
        if (sortChanged) {
            doSort(saveEntity.getId(), saveEntity.getParentid(),
                    entity.getSortcode() >= 1 ? entity.getSortcode()
                            : perfTargetDao.findByParentId(saveEntity.getParentid()).size());
        }
        //实质字段变更：发事件提醒下游复核（受影响面为空=无人可提醒，跳过防噪音）
        if (substantiveChanged) {
            emitTargetChanged(saveEntity, reason);
        }
        return saveEntity;
    }

    @Transactional
    @Override
    public void delPerfTarget(String id) {
        PerfTarget entity = getPerfTargetById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("目标不存在:?", id));
        //删除保护①：有子节点拒绝（树形惯例，不级联删子树）
        if (!perfTargetDao.findByParentId(id).isEmpty()) {
            throw new RuntimeException("不能删除该目标，请先删除其子目标:" + entity.getName());
        }
        //删除保护②：被指标绑定拒绝并提示指标数
        int indicatorRefs = perfTargetDao.countIndicatorRefs(id);
        if (indicatorRefs > 0) {
            throw new RuntimeException("目标已被 " + indicatorRefs + " 个指标绑定，请先解除绑定后再删除:" + entity.getName());
        }
        //对齐关系级联删除并写 audit（对齐关系离开目标无意义）
        int alignRefs = perfTargetDao.countAlignsByTarget(id);
        if (alignRefs > 0) {
            perfTargetDao.deleteAlignsByTarget(id);
            perfAuditService.append("TARGET", id, "ALIGN_DEL",
                    Map.of("aligns", alignRefs), null, "目标删除级联清理对齐关系");
        }
        //删除写 audit（不触版本；留存主要字段快照）
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("NAME", entity.getName());
        before.put("TGTLEVEL", entity.getTgtlevel());
        before.put("VERSION", entity.getVersion());
        perfAuditService.append("TARGET", id, "DELETE", before, null, null);
        perfTargetDao.deleteById(id);
    }

    @Override
    public PerfTarget getPerfTargetById(String id) {
        return perfTargetDao.findById(id);
    }

    @Override
    public List<PerfTarget> getPerfTargets(DataQuery query) {
        return perfTargetDao.queryData(query.setCount(false)).getData(PerfTarget.class);
    }

    @Override
    public DataResult searchPerfTarget(DataQuery query) {
        return perfTargetDao.queryData(query);
    }

    @Override
    public int getPerfTargetNum(DataQuery query) {
        return perfTargetDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return perfTargetDao.countData(query);
    }

    @Override
    public List<PerfTarget> getMapTargets() {
        return perfTargetDao.findAllForMap();
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            PerfTarget node = getPerfTargetById(sourceId);
            FarmExceptionUtils.throwNullEx(node, I18n.msg("目标不存在:?", sourceId));
            if (!"NONE".equals(targetId)) {
                PerfTarget target = getPerfTargetById(targetId);
                FarmExceptionUtils.throwNullEx(target, I18n.msg("目标父节点不存在:?", targetId));
                // 目标treecode包含源treecode，即目标是源的子孙节点，拒绝移入
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            perfTargetDao.update(node);
            // 子孙逐个重建 treecode（按 treecode 长度升序=按深度，保证父先于子重建）
            List<PerfTarget> list = perfTargetDao.findSubNodes(sourceId);
            list.sort(Comparator.comparingInt(n -> n.getTreecode().length()));
            for (PerfTarget treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段：根节点=自身ID，子节点=父treecode+自身ID
     */
    private void initTreeCode(String treeNodeId) {
        PerfTarget node = perfTargetDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(perfTargetDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        perfTargetDao.update(node);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            PerfTarget node = getPerfTargetById(id);
            if (node == null) {
                continue;
            }
            if (sort == 0) {
                sort = node.getSortcode() == null ? 1 : node.getSortcode();
            }
            node.setSortcode(sort++);
            perfTargetDao.update(node);
        }
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void doSort(String id, String parentId, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("排序参数不能为空");
        }
        //同级子节点为重排作用域，位次制重排走统一工具
        List<PerfTarget> siblings = perfTargetDao.findByParentId(parentId);
        FarmSortUtils.doSort(siblings, id, sort, PerfTarget::getId, PerfTarget::getSortcode,
                PerfTarget::setSortcode, perfTargetDao::update);
    }

    /**
     * 校验并归一（枚举值/层级×绑定联动/有效期/标签key）：
     * 层级变更时不再适用的绑定字段自动重置 'NONE'
     */
    private void validateAndNormalize(PerfTarget entity) {
        //层级
        if (!Set.of("1", "2", "3", "4").contains(entity.getTgtlevel())) {
            throw new RuntimeException("非法的目标层级(须为1企业/2部门/3岗位/4个人):" + entity.getTgtlevel());
        }
        //层级×绑定联动：部门级=机构、岗位级=HR岗位、个人级=人，其余绑定字段强制 NONE
        switch (entity.getTgtlevel()) {
            case "1" -> {
                entity.setOrgid("NONE");
                entity.setPostid("NONE");
                entity.setOwnerkey("NONE");
            }
            case "2" -> {
                if (StringUtils.isBlank(entity.getOrgid()) || "NONE".equals(entity.getOrgid())) {
                    throw new RuntimeException("部门级目标必须绑定机构");
                }
                entity.setPostid("NONE");
                entity.setOwnerkey("NONE");
            }
            case "3" -> {
                if (StringUtils.isBlank(entity.getPostid()) || "NONE".equals(entity.getPostid())) {
                    throw new RuntimeException("岗位级目标必须绑定HR岗位");
                }
                entity.setOrgid("NONE");
                entity.setOwnerkey("NONE");
            }
            case "4" -> {
                if (StringUtils.isBlank(entity.getOwnerkey()) || "NONE".equals(entity.getOwnerkey())) {
                    throw new RuntimeException("个人级目标必须绑定人员");
                }
                entity.setOrgid("NONE");
                entity.setPostid("NONE");
            }
            default -> throw new RuntimeException("非法的目标层级:" + entity.getTgtlevel());
        }
        //枚举归一（缺省值）
        if (StringUtils.isBlank(entity.getCycletype())) {
            entity.setCycletype("2");
        }
        if (!Set.of("1", "2", "3", "4", "5").contains(entity.getCycletype())) {
            throw new RuntimeException("非法的考核节奏(须为1月/2季/3半年/4年/5不限):" + entity.getCycletype());
        }
        if (StringUtils.isBlank(entity.getVisrange())) {
            entity.setVisrange("2");
        }
        if (!Set.of("1", "2").contains(entity.getVisrange())) {
            throw new RuntimeException("非法的可见范围(须为1全员公开/2按数据权限):" + entity.getVisrange());
        }
        //有效期：8 位数字且起≤止
        if (StringUtils.isBlank(entity.getBegindate())) {
            entity.setBegindate(null);
        } else if (!entity.getBegindate().matches("\\d{8}")) {
            throw new RuntimeException("目标有效期起须为8位日期(yyyyMMdd):" + entity.getBegindate());
        }
        if (StringUtils.isBlank(entity.getEnddate())) {
            entity.setEnddate(null);
        } else if (!entity.getEnddate().matches("\\d{8}")) {
            throw new RuntimeException("目标有效期止须为8位日期(yyyyMMdd):" + entity.getEnddate());
        }
        if (entity.getBegindate() != null && entity.getEnddate() != null
                && entity.getBegindate().compareTo(entity.getEnddate()) > 0) {
            throw new RuntimeException("目标有效期起不能晚于有效期止");
        }
        //标签归一：key 必须已登记（含禁用——存量标签不因禁用报错），按标签位次排序
        entity.setTags(normalizeTags(entity.getTags()));
    }

    /** 标签逗号串归一（校验+按标签位次排序；空→null） */
    private String normalizeTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Set<String> given = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String key = part.trim();
            if (!key.isEmpty()) {
                given.add(key);
            }
        }
        if (given.isEmpty()) {
            return null;
        }
        List<String> ordered = new ArrayList<>();
        for (PerfTtag tag : perfTtagDao.findAll()) {
            if (given.remove(tag.getTagkey())) {
                ordered.add(tag.getTagkey());
            }
        }
        if (!given.isEmpty()) {
            throw new RuntimeException("非法的目标标签(未登记):" + String.join(",", given));
        }
        return String.join(",", ordered);
    }

    /** 变更字段收集（null 与 'NONE'/空串不混淆：直接等值比较） */
    private void collectChange(Map<String, Object> before, Map<String, Object> after,
                               String field, Object oldVal, Object newVal) {
        if (!Objects.equals(oldVal, newVal)) {
            before.put(field, oldVal);
            after.put(field, newVal);
        }
    }

    /**
     * 实质变更发 TARGET.UPDATE 事件（提醒下游复核，R10 轻量档/R11 可落地口径）：
     * 载荷=受影响面（子孙目标+对齐目标+绑定指标，top-50+总数截断）；
     * 受影响面为空=无人可提醒，跳过防噪音；接收人走事件消息规则配置（对象作者/指定角色）
     */
    private void emitTargetChanged(PerfTarget entity, String reason) {
        List<PerfTarget> children = perfTargetDao.findSubNodes(entity.getId());
        List<Map<String, Object>> indicators = perfTargetDao.findIndicatorsByTarget(entity.getId());
        //对齐目标（talign 双向任一命中，取对端去重）
        List<String> alignNames = new java.util.ArrayList<>();
        for (org.farm2.perf.domain.PerfTalign row : perfTalignDao.findRowsByTarget(entity.getId())) {
            String peerId = row.getSrcid().equals(entity.getId()) ? row.getDstid() : row.getSrcid();
            PerfTarget peer = perfTargetDao.findById(peerId);
            if (peer != null && !alignNames.contains(peer.getName())) {
                alignNames.add(peer.getName());
            }
        }
        if (children.isEmpty() && indicators.isEmpty() && alignNames.isEmpty()) {
            return;
        }
        String childrenTop = children.stream().limit(AFFECTED_TOP_N).map(PerfTarget::getName)
                .reduce((a, b) -> a + "、" + b).orElse("");
        String indicatorTop = indicators.stream().limit(AFFECTED_TOP_N)
                .map(m -> String.valueOf(m.get("NAME"))).reduce((a, b) -> a + "、" + b).orElse("");
        String alignTop = alignNames.stream().limit(AFFECTED_TOP_N).reduce((a, b) -> a + "、" + b).orElse("");
        //content 落事件日志 NOTE（varchar(256)）：摘要有界，超长截断
        String content = I18n.msg("目标「?」已变更（v?），可能影响：子孙目标?个/对齐目标?个/绑定指标?个，请相关责任人复核",
                entity.getName(), String.valueOf(entity.getVersion()),
                String.valueOf(children.size()), String.valueOf(alignNames.size()),
                String.valueOf(indicators.size()));
        if (content.length() > 250) {
            content = content.substring(0, 250);
        }
        Farm2Events.builder(F2EObjectT.TARGET, entity.getId(), F2EActionT.UPDATE)
                .content(content)
                .text("target_name", entity.getName())
                .text("version", String.valueOf(entity.getVersion()))
                .text("reason", reason == null ? "" : reason)
                .number("children_num", children.size())
                .text("children_top", childrenTop)
                .number("align_num", alignNames.size())
                .text("align_top", alignTop)
                .number("indicator_num", indicators.size())
                .text("indicator_top", indicatorTop)
                .emit();
    }
}
