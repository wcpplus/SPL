package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.service.PerfItypeServiceInter;
import org.farm2.perf.utils.PerfItypeConstants;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 指标分类（树形）维护
 * <p>
 * 核心规则（P1-详设 §3.4/§3.5）：
 * ①标准树三件套 PARENTID（根=NONE）/TREECODE/SORTCODE；
 * ②删除双保护：有子分类拒绝、被 perf_itype_rel 引用拒绝并提示指标数；
 * ③移动禁止移入自身子孙，移动后子孙 TREECODE 重建，落目标层末位；
 * ④排序走位次制统一工具 FarmSortUtils（1=同级最前，越界收敛首/末）。
 *
 * @author farm2-perf
 */
@Service
public class PerfItypeServiceImpl implements PerfItypeServiceInter {

    @Autowired
    private PerfItypeDao perfItypeDao;

    @Override
    public DataResult searchPerfItype(DataQuery query) {
        return perfItypeDao.queryData(query);
    }

    @Override
    public DataResult getTreeData(DataQuery query) {
        Object parentid = query.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //根行：虚拟"指标分类"节点（指标总数=全部未删除指标，与 F6 点根节点展示口径一致）
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("NAME", "指标分类");
            node.put("isLeaf", perfItypeDao.countChildren("NONE") <= 0);
            node.put("INDICATORCOUNT", perfItypeDao.countAllIndicators());
            list.add(node);
            return new DataResult(list, 1);
        }
        Map<String, Integer> indicatorCounts = perfItypeDao.countIndicatorRefGroup();
        List<PerfItype> children = perfItypeDao.findByParentid(parentid.toString());
        List<Map<String, Object>> rows = new ArrayList<>();
        //虚拟根的直接子层首位固定「未分类」虚拟节点（不落地 perf_itype；isLeaf=true 无子层请求；
        //ID=UNCATEGORIZED 由指标列表 TYPEID 规则识别为 NOT EXISTS 过滤，徽标与列表同源）
        if ("NONE".equals(parentid.toString())) {
            Map<String, Object> uncategorized = new HashMap<>();
            uncategorized.put("ID", PerfItypeConstants.UNCATEGORIZED_ID);
            uncategorized.put("value", PerfItypeConstants.UNCATEGORIZED_ID);
            uncategorized.put("NAME", "未分类");
            uncategorized.put("isLeaf", true);
            uncategorized.put("INDICATORCOUNT", perfItypeDao.countUncategorizedIndicators());
            rows.add(uncategorized);
        }
        for (PerfItype child : children) {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", child.getId());
            row.put("value", child.getId());
            row.put("NAME", child.getName());
            row.put("NOTE", child.getNote());
            row.put("SORTCODE", child.getSortcode());
            row.put("PARENTID", child.getParentid());
            row.put("isLeaf", perfItypeDao.countChildren(child.getId()) <= 0);
            //直属指标数：不做后代累计（点分类过滤只看直属归属，累计徽标会误导）
            row.put("INDICATORCOUNT", indicatorCounts.getOrDefault(child.getId(), 0));
            rows.add(row);
        }
        return new DataResult(rows, rows.size());
    }

    @Override
    public List<PerfItype> getAllEnabled() {
        return perfItypeDao.findAllEnabled();
    }

    @Transactional
    @Override
    public PerfItype insertPerfItype(PerfItype entity) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        String parentid = StringUtils.isBlank(entity.getParentid()) ? "NONE" : entity.getParentid();
        entity.setParentid(parentid);
        if (!"NONE".equals(parentid) && perfItypeDao.findById(parentid) == null) {
            throw new RuntimeException("父分类不存在:" + parentid);
        }
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        entity.setState("1");
        entity.setTreecode("");//先占位，插入后按 父TREECODE+自身ID 回填
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        perfItypeDao.insert(entity);
        initTreeCode(entity.getId());
        if (userSortcode != null) {
            doSort(entity.getId(), entity.getParentid(), userSortcode);
        } else {
            //未指定排序位：追加同级末尾（越界自动收敛，存量断号/重号一并自愈）
            doSort(entity.getId(), entity.getParentid(),
                    perfItypeDao.findByParentid(entity.getParentid()).size());
        }
        return entity;
    }

    @Transactional
    @Override
    public void editPerfItype(PerfItype entity) {
        PerfItype exist = getPerfItypeById(entity.getId());
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("指标分类不存在:?", entity.getId()));
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        //白名单更新：parentid/treecode 由移动接口维护，编辑不可改
        boolean sortChanged = entity.getSortcode() != null
                && !Objects.equals(entity.getSortcode(), exist.getSortcode());
        //通用 update 跳过 null 字段：备注从有值改为 null（API 直调省略字段）需专用语句置 NULL；
        //前端清空提交的是空串 ''，正常落库不受影响（PerfTtagServiceImpl 同口径）
        boolean needClearNote = entity.getNote() == null && exist.getNote() != null;
        exist.setName(entity.getName());
        exist.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfItypeDao.update(exist);
        if (needClearNote) {
            perfItypeDao.clearNote(exist.getId());
        }
        if (sortChanged) {
            int target = entity.getSortcode() >= 1 ? entity.getSortcode()
                    : perfItypeDao.findByParentid(exist.getParentid()).size();
            doSort(exist.getId(), exist.getParentid(), target);
        }
    }

    @Transactional
    @Override
    public void delPerfItype(String id) {
        PerfItype exist = getPerfItypeById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("指标分类不存在:?", id));
        //删除保护①：有子分类拒绝（树形惯例，不级联删子树）
        if (perfItypeDao.countChildren(id) > 0) {
            throw new RuntimeException("请先删除子分类:" + exist.getName());
        }
        //删除保护②：被指标归属引用拒绝并提示指标数（多对多 rel，F6 指标表单维护归属）
        int refCount = perfItypeDao.countIndicatorRefs(id);
        if (refCount > 0) {
            throw new RuntimeException("分类下存在 " + refCount + " 个归属指标，不能删除:" + exist.getName());
        }
        //物理删（双保护已是充分安全网，不留逻辑删死行）
        perfItypeDao.deleteById(id);
    }

    @Override
    public PerfItype getPerfItypeById(String id) {
        PerfItype entity = perfItypeDao.findById(id);
        if (entity != null && "9".equals(entity.getState())) {
            return null;
        }
        return entity;
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        if (sourceIds == null || sourceIds.isEmpty() || StringUtils.isBlank(targetId)) {
            throw new RuntimeException("参数不能为空");
        }
        for (String sourceId : sourceIds) {
            PerfItype node = getPerfItypeById(sourceId);
            FarmExceptionUtils.throwNullEx(node, I18n.msg("指标分类不存在:?", sourceId));
            if (!"NONE".equals(targetId)) {
                PerfItype target = getPerfItypeById(targetId);
                FarmExceptionUtils.throwNullEx(target, I18n.msg("目标分类不存在:?", targetId));
                // 目标treecode包含源treecode，即目标是源的子孙节点（含自身），拒绝移入
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            //落目标层末位：保留原 SORTCODE 会与目标层撞号，ORDER BY 并列时顺序不确定
            //（此时节点 DB 中仍在源父层，目标层查询不含自己；与 parentid 同一次 update 落库）
            int nextSort = perfItypeDao.findByParentid(targetId).stream()
                    .map(PerfItype::getSortcode).filter(Objects::nonNull)
                    .mapToInt(Integer::intValue).max().orElse(0) + 1;
            node.setSortcode(nextSort);
            perfItypeDao.update(node);
            // 子孙 TREECODE 逐个重建（按 treecode 长度升序=按深度，保证父先于子重建）
            List<PerfItype> list = perfItypeDao.findSubNodes(sourceId);
            list.sort(Comparator.comparingInt(n -> n.getTreecode().length()));
            for (PerfItype treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段：根节点=自身ID，子节点=父treecode+自身ID
     */
    private void initTreeCode(String treeNodeId) {
        PerfItype node = perfItypeDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(perfItypeDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        perfItypeDao.update(node);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            PerfItype node = getPerfItypeById(id);
            if (node == null) {
                continue;
            }
            if (sort == 0) {
                sort = node.getSortcode() == null ? 1 : node.getSortcode();
            }
            node.setSortcode(sort++);
            perfItypeDao.update(node);
        }
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void doSort(String id, String parentId, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("排序参数不能为空");
        }
        //同级有效子分类为重排作用域，位次制重排走统一工具
        List<PerfItype> siblings = perfItypeDao.findByParentid(parentId);
        FarmSortUtils.doSort(siblings, id, sort, PerfItype::getId, PerfItype::getSortcode,
                PerfItype::setSortcode, perfItypeDao::update);
    }
}
