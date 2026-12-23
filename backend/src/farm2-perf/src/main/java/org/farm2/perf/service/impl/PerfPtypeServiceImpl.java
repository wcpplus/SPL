package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.service.PerfPtypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 考核项目分类（树形）维护。蓝本=PerfItypeServiceImpl：
 * ①标准树三件套 PARENTID（根=NONE）/TREECODE/SORTCODE；
 * ②删除双保护：有子分类拒绝、其下存在项目拒绝并提示项目数；
 * ③移动禁止移入自身子孙，移动后子孙 TREECODE 重建，落目标层末位；
 * ④排序走位次制统一工具 FarmSortUtils。
 *
 * @author farm2-perf
 */
@Service
public class PerfPtypeServiceImpl implements PerfPtypeServiceInter {

    @Autowired
    private PerfPtypeDao perfPtypeDao;

    @Override
    public DataResult searchPerfPtype(DataQuery query) {
        return perfPtypeDao.queryData(query);
    }

    @Override
    public DataResult getTreeData(DataQuery query) {
        Object parentid = query.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            //根行：虚拟"项目分类"节点（项目总数=全部项目，六表物理删直接计数）
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("NAME", "项目分类");
            node.put("isLeaf", perfPtypeDao.countChildren("NONE") <= 0);
            node.put("PROJECTCOUNT", perfPtypeDao.countAllProjects());
            list.add(node);
            return new DataResult(list, 1);
        }
        Map<String, Integer> projectCounts = perfPtypeDao.countProjectGroup();
        List<PerfPtype> children = perfPtypeDao.findByParentid(parentid.toString());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PerfPtype child : children) {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", child.getId());
            row.put("value", child.getId());
            row.put("NAME", child.getName());
            row.put("NOTE", child.getNote());
            row.put("SORTCODE", child.getSortcode());
            row.put("PARENTID", child.getParentid());
            row.put("isLeaf", perfPtypeDao.countChildren(child.getId()) <= 0);
            //直属项目数：不做后代累计（点分类过滤只看直属项目，累计徽标会误导）
            row.put("PROJECTCOUNT", projectCounts.getOrDefault(child.getId(), 0));
            rows.add(row);
        }
        return new DataResult(rows, rows.size());
    }

    @Override
    public List<PerfPtype> getAllEnabled() {
        return perfPtypeDao.findAllEnabled();
    }

    @Override
    public List<PerfPtype> getPath(String id) {
        PerfPtype node = getPerfPtypeById(id);
        if (node == null || StringUtils.isBlank(node.getTreecode())) {
            return List.of();
        }
        //TREECODE=祖先ID链（每节 32 位），一次 IN 查询取齐祖先行
        Set<String> ids = new HashSet<>(splitByLength(node.getTreecode(), 32));
        if (ids.isEmpty()) {
            return List.of();
        }
        List<PerfPtype> path = perfPtypeDao.queryData(DataQuery.getInstance()
                        .addRule(new WhereInRule("ID", ids))
                        .setCount(false).setPageSizeAll())
                .getData(PerfPtype.class);
        path.sort(Comparator.comparingInt(p -> p.getTreecode().length()));
        return path;
    }

    /** 等长切分字符串（TREECODE 每节 32 位） */
    private List<String> splitByLength(String text, int len) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i + len <= text.length(); i += len) {
            result.add(text.substring(i, i + len));
        }
        return result;
    }

    @Transactional
    @Override
    public PerfPtype insertPerfPtype(PerfPtype entity) {
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        String parentid = StringUtils.isBlank(entity.getParentid()) ? "NONE" : entity.getParentid();
        entity.setParentid(parentid);
        if (!"NONE".equals(parentid) && perfPtypeDao.findById(parentid) == null) {
            throw new RuntimeException("父分类不存在:" + parentid);
        }
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        entity.setState("1");
        entity.setTreecode("");//先占位，插入后按 父TREECODE+自身ID 回填
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        perfPtypeDao.insert(entity);
        initTreeCode(entity.getId());
        if (userSortcode != null) {
            doSort(entity.getId(), entity.getParentid(), userSortcode);
        } else {
            //未指定排序位：追加同级末尾（越界自动收敛，存量断号/重号一并自愈）
            doSort(entity.getId(), entity.getParentid(),
                    perfPtypeDao.findByParentid(entity.getParentid()).size());
        }
        return entity;
    }

    @Transactional
    @Override
    public void editPerfPtype(PerfPtype entity) {
        PerfPtype exist = getPerfPtypeById(entity.getId());
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("项目分类不存在:?", entity.getId()));
        if (StringUtils.isBlank(entity.getName())) {
            throw new RuntimeException("分类名称不能为空");
        }
        //白名单更新：parentid/treecode 由移动接口维护，编辑不可改
        boolean sortChanged = entity.getSortcode() != null
                && !Objects.equals(entity.getSortcode(), exist.getSortcode());
        //通用 update 跳过 null 字段：备注从有值改为 null（API 直调省略字段）需专用语句置 NULL；
        //前端清空提交的是空串 ''，正常落库不受影响
        boolean needClearNote = entity.getNote() == null && exist.getNote() != null;
        exist.setName(entity.getName());
        exist.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfPtypeDao.update(exist);
        if (needClearNote) {
            perfPtypeDao.clearNote(exist.getId());
        }
        if (sortChanged) {
            int target = entity.getSortcode() >= 1 ? entity.getSortcode()
                    : perfPtypeDao.findByParentid(exist.getParentid()).size();
            doSort(exist.getId(), exist.getParentid(), target);
        }
    }

    @Transactional
    @Override
    public void delPerfPtype(String id) {
        PerfPtype exist = getPerfPtypeById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("项目分类不存在:?", id));
        //删除保护①：有子分类拒绝（树形惯例，不级联删子树）
        if (perfPtypeDao.countChildren(id) > 0) {
            throw new RuntimeException("请先删除子分类:" + exist.getName());
        }
        //删除保护②：分类下存在项目拒绝并提示数量
        int projectCount = perfPtypeDao.countProjects(id);
        if (projectCount > 0) {
            throw new RuntimeException("分类下存在 " + projectCount + " 个考核项目，不能删除:" + exist.getName());
        }
        //物理删（双保护已是充分安全网，不留逻辑删死行）
        perfPtypeDao.deleteById(id);
    }

    @Override
    public PerfPtype getPerfPtypeById(String id) {
        PerfPtype entity = perfPtypeDao.findById(id);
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
            PerfPtype node = getPerfPtypeById(sourceId);
            FarmExceptionUtils.throwNullEx(node, I18n.msg("项目分类不存在:?", sourceId));
            if (!"NONE".equals(targetId)) {
                PerfPtype target = getPerfPtypeById(targetId);
                FarmExceptionUtils.throwNullEx(target, I18n.msg("目标分类不存在:?", targetId));
                // 目标treecode包含源treecode，即目标是源的子孙节点（含自身），拒绝移入
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            //落目标层末位：保留原 SORTCODE 会与目标层撞号，ORDER BY 并列时顺序不确定
            int nextSort = perfPtypeDao.findByParentid(targetId).stream()
                    .map(PerfPtype::getSortcode).filter(Objects::nonNull)
                    .mapToInt(Integer::intValue).max().orElse(0) + 1;
            node.setSortcode(nextSort);
            perfPtypeDao.update(node);
            // 子孙 TREECODE 逐个重建（按 treecode 长度升序=按深度，保证父先于子重建）
            List<PerfPtype> list = perfPtypeDao.findSubNodes(sourceId);
            list.sort(Comparator.comparingInt(n -> n.getTreecode().length()));
            for (PerfPtype treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段：根节点=自身ID，子节点=父treecode+自身ID
     */
    private void initTreeCode(String treeNodeId) {
        PerfPtype node = perfPtypeDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(perfPtypeDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        perfPtypeDao.update(node);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            PerfPtype node = getPerfPtypeById(id);
            if (node == null) {
                continue;
            }
            if (sort == 0) {
                sort = node.getSortcode() == null ? 1 : node.getSortcode();
            }
            node.setSortcode(sort++);
            perfPtypeDao.update(node);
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
        List<PerfPtype> siblings = perfPtypeDao.findByParentid(parentId);
        FarmSortUtils.doSort(siblings, id, sort, PerfPtype::getId, PerfPtype::getSortcode,
                PerfPtype::setSortcode, perfPtypeDao::update);
    }
}
