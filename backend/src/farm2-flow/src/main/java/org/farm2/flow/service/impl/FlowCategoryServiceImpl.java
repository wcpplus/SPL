package org.farm2.flow.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.dao.FlowCategoryDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.domain.FlowCategory;
import org.farm2.flow.service.FlowCategoryServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 流程分类（树形）维护
 *
 * @author SPL
 */
@Service
public class FlowCategoryServiceImpl implements FlowCategoryServiceInter {

    @Autowired
    private FlowCategoryDao flowCategoryDao;
    @Autowired
    private FlowDefineDao flowDefineDao;

    @Override
    public DataResult getTreeData(DataQuery query) {
        Object parentid = query.getRuleValue("PARENTID");
        Map<String, Integer> defineCounts = getDefineCounts();
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //根行：虚拟"流程分类"节点
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("NAME", "流程分类");
            node.put("isLeaf", flowCategoryDao.countChildren("NONE") <= 0);
            //根节点显示全部非删除定义总数（与点根节点右侧列表条数一致；不能用累计 map 求和：后代数已在祖先行重复计入）
            node.put("DEFINECOUNT", flowDefineDao.countData(DataQuery.getInstance()
                    .addRule(new DBRule("STATE", "9", "<>"))));
            list.add(node);
            return new DataResult(list, 1);
        }
        List<FlowCategory> children = flowCategoryDao.findByParentid(parentid.toString());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (FlowCategory child : children) {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", child.getId());
            row.put("value", child.getId());
            row.put("NAME", child.getName());
            row.put("NOTE", child.getNote());
            row.put("SORTCODE", child.getSortcode());
            row.put("PARENTID", child.getParentid());//排序设置 doSort 需回传所在父分类
            row.put("isLeaf", flowCategoryDao.countChildren(child.getId()) <= 0);
            row.put("DEFINECOUNT", defineCounts.getOrDefault(child.getId(), 0));
            rows.add(row);
        }
        return new DataResult(rows, rows.size());
    }

    @Override
    public FlowCategory insert(FlowCategory entity) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        String parentid = StringUtils.isBlank(entity.getParentid()) ? "NONE" : entity.getParentid();
        entity.setParentid(parentid);
        if (!"NONE".equals(parentid) && flowCategoryDao.findById(parentid) == null) {
            throw new RuntimeException("父分类不存在:" + parentid);
        }
        entity.setState("1");
        entity.setTreecode("");//先占位，插入后按 父TREECODE+自身ID 回填
        if (entity.getSortcode() == null) {
            entity.setSortcode(1);
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        flowCategoryDao.insert(entity);
        //回填 TREECODE：父链 + 自身 ID（顶级即自身 ID）
        String parentTreecode = "NONE".equals(parentid) ? "" : flowCategoryDao.findById(parentid).getTreecode();
        entity.setTreecode(parentTreecode + entity.getId());
        flowCategoryDao.update(entity);
        return entity;
    }

    @Override
    public FlowCategory update(FlowCategory entity) {
        FlowCategory exist = flowCategoryDao.findById(entity.getId());
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("分类不存在:" + entity.getId());
        }
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        exist.setName(entity.getName());
        exist.setNote(entity.getNote());
        if (entity.getSortcode() != null) {
            exist.setSortcode(entity.getSortcode());
        }
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        flowCategoryDao.update(exist);
        return exist;
    }

    @Override
    public void delete(String id) {
        FlowCategory exist = flowCategoryDao.findById(id);
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("分类不存在:" + id);
        }
        if (flowCategoryDao.countChildren(id) > 0) {
            throw new RuntimeException("请先删除子分类:" + exist.getName());
        }
        if (flowDefineDao.countByCategoryid(id) > 0) {
            throw new RuntimeException("分类下存在流程定义，不能删除:" + exist.getName());
        }
        //物理删（删除保护已是充分安全网，不留逻辑删死行）
        flowCategoryDao.deleteById(id);
    }

    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        if (sourceIds == null || sourceIds.isEmpty() || StringUtils.isBlank(targetId)) {
            throw new RuntimeException("参数不能为空");
        }
        for (String sourceId : sourceIds) {
            FlowCategory node = flowCategoryDao.findById(sourceId);
            if (node == null || !"1".equals(node.getState())) {
                throw new RuntimeException("分类不存在:" + sourceId);
            }
            if (!"NONE".equals(targetId)) {
                FlowCategory target = flowCategoryDao.findById(targetId);
                if (target == null || !"1".equals(target.getState())) {
                    throw new RuntimeException("目标分类不存在:" + targetId);
                }
                // 目标treecode包含源treecode，即目标是源的子孙节点（含自身），拒绝移入
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            //落目标层末位（同级 max+1）：保留原 SORTCODE 会与目标层撞号，ORDER BY 并列时显示顺序不确定
            int nextSort = flowCategoryDao.findByParentid(targetId).stream()
                    .map(FlowCategory::getSortcode).filter(java.util.Objects::nonNull)
                    .mapToInt(Integer::intValue).max().orElse(0) + 1;
            node.setSortcode(nextSort);
            flowCategoryDao.update(node);
            // 子孙 TREECODE 逐个重建（按 treecode 长度升序=按深度，保证父先于子重建）
            List<FlowCategory> list = flowCategoryDao.findSubNodes(sourceId);
            list.sort(Comparator.comparingInt(n -> n.getTreecode().length()));
            for (FlowCategory treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /** 重建单个节点 TREECODE：顶级=自身ID，子节点=父TREECODE+自身ID */
    private void initTreeCode(String treeNodeId) {
        FlowCategory node = flowCategoryDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(flowCategoryDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        flowCategoryDao.update(node);
    }

    @Transactional
    @Override
    public void doSort(String id, String parentId, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        //同级有效子分类为重排作用域，位次制重排走统一工具
        List<FlowCategory> siblings = flowCategoryDao.findByParentid(parentId);
        FarmSortUtils.doSort(siblings, id, sort, FlowCategory::getId, FlowCategory::getSortcode,
                FlowCategory::setSortcode, flowCategoryDao::update);
    }

    @Override
    public List<FlowCategory> getChildren(String parentid) {
        return flowCategoryDao.findByParentid(parentid);
    }

    @Override
    public List<FlowCategory> getAll() {
        return flowCategoryDao.findAllEnabled();
    }

    @Override
    public List<FlowCategory> getPath(String id) {
        FlowCategory node = flowCategoryDao.findById(id);
        if (node == null || StringUtils.isBlank(node.getTreecode())) {
            return List.of();
        }
        Set<String> ids = new HashSet<>(FarmStringUtils.splitStringByLength(node.getTreecode(), 32));
        return flowCategoryDao.queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("ID", ids))
                        .setCount(false).setPageSizeAll())
                .getData(FlowCategory.class);
    }

    @Override
    public Map<String, Integer> getDefineCounts() {
        //直属数：按 CATEGORYID 精确匹配（口径=非删除定义，与点节点时右侧列表的过滤口径一致；
        //不做后代累计——列表只显示直属，徽标累计会误导）
        Map<String, Integer> direct = new HashMap<>();
        for (Map<String, Object> row : flowDefineDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "9", "<>"))
                        .setCount(false).setPageSizeAll())
                .getData()) {
            String categoryid = String.valueOf(row.get("CATEGORYID"));
            direct.merge(categoryid, 1, Integer::sum);
        }
        return direct;
    }
}
