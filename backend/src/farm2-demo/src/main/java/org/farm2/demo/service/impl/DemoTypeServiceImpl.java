package org.farm2.demo.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.demo.dao.DemoTypeDao;
import org.farm2.demo.domain.DemoType;
import org.farm2.demo.service.DemoTypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
@Service
public class DemoTypeServiceImpl implements DemoTypeServiceInter {

    @Autowired
    private DemoTypeDao demoTypeDao;

    @Transactional
    @Override
    public DemoType insertDemoTypeEntity(DemoType demoType) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = demoType.getSortcode();
        // 审计字段自动填充，禁止手工赋值
        FarmDbFields.initInsertBean(demoType, FarmUserContextLoader.getCurrentUser());
        // 根节点兜底：parentid 为空一律视为根（'NONE'），否则 initTreeCode 拼父节点 treecode 时 NPE
        if (StringUtils.isBlank(demoType.getParentid())) {
            demoType.setParentid("NONE");
        }
        // 主键由 SuperDao 生成 UUID hex
        demoTypeDao.insert(demoType);
        //[tree：树形结构使用] 插入后必须构造 treecode
        initTreeCode(demoType.getId());
        // initTreeCode 只把 treecode 更新到了 DB，需回写到当前返回对象，否则调用方拿到 treecode=null
        DemoType withTreecode = demoTypeDao.findById(demoType.getId());
        if (withTreecode != null) {
            demoType.setTreecode(withTreecode.getTreecode());
        }
        // 插入后按用户指定的sortcode位置重排，避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(demoType.getId(), demoType.getParentid(), userSortcode);
        } else {
            // 未指定排序位：追加到同级末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(demoType.getId(), demoType.getParentid(), demoTypeDao.findByParentId(demoType.getParentid()).size());
        }
        return demoType;
    }

    @Transactional
    @Override
    public DemoType editDemoTypeEntity(DemoType demoType) {
        DemoType saveDemoType = getDemoTypeById(demoType.getId());
        FarmExceptionUtils.throwNullEx(saveDemoType, I18n.msg("演示分类不存在:?", demoType.getId()));
        // 只复制允许编辑的字段（白名单），不整体覆盖；parentid/treecode 由移动接口维护，编辑不可改
        boolean needResort = !Objects.equals(saveDemoType.getSortcode(), demoType.getSortcode());
        saveDemoType.setName(demoType.getName());
        saveDemoType.setCode(demoType.getCode());
        saveDemoType.setSortcode(demoType.getSortcode());
        saveDemoType.setState(demoType.getState());
        saveDemoType.setNote(demoType.getNote());
        FarmDbFields.initUpdateBean(saveDemoType, FarmUserContextLoader.getCurrentUser());
        demoTypeDao.update(saveDemoType);
        // sortcode 变化时按指定位置重排兄弟节点，避免同级排序重复
        if (needResort && demoType.getSortcode() != null) {
            doSort(demoType.getId(), saveDemoType.getParentid(), demoType.getSortcode());
        }
        return saveDemoType;
    }

    @Transactional
    @Override
    public void delDemoType(String id) {
        /*[tree：树形结构使用] 不级联删子树：有子节点直接拒绝*/
        if (demoTypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        demoTypeDao.deleteById(id);
    }

    @Override
    public DemoType getDemoTypeById(String id) {
        return demoTypeDao.findById(id);
    }

    @Override
    public List<DemoType> getDemoTypes(DataQuery query) {
        return demoTypeDao.queryData(query.setCount(false)).getData(DemoType.class);
    }

    @Transactional
    @Override
    public DataResult searchDemoType(DataQuery query) {
        DataResult result = demoTypeDao.queryData(query);
        return result;
    }

    @Override
    public int getDemoTypeNum(DataQuery query) {
        return demoTypeDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return demoTypeDao.countData(query);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            DemoType node = getDemoTypeById(sourceId);
            FarmExceptionUtils.throwNullEx(node, I18n.msg("演示分类不存在:?", sourceId));
            if (!"NONE".equals(targetId)) {
                DemoType target = getDemoTypeById(targetId);
                FarmExceptionUtils.throwNullEx(target, I18n.msg("目标分类不存在:?", targetId));
                // 目标treecode包含源treecode，即目标是源的子孙节点，拒绝移入
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            demoTypeDao.update(node);
            // 构造所有树TREECODE（子孙逐个重建；按 treecode 长度升序=按深度，保证父先于子重建）
            List<DemoType> list = demoTypeDao.findSubNodes(sourceId);
            list.sort(Comparator.comparingInt(n -> n.getTreecode().length()));
            for (DemoType treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段：根节点=自身ID，子节点=父treecode+自身ID
     *
     * @param treeNodeId
     */
    private void initTreeCode(String treeNodeId) {
        DemoType node = demoTypeDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(demoTypeDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        demoTypeDao.update(node);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            DemoType node = demoTypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            demoTypeDao.update(node);
        }
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void doSort(String id, String parentId, Integer sort) {
        // 参数校验
        if (StringUtils.isBlank(id) || StringUtils.isBlank(parentId) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        //同级子节点为重排作用域，位次制重排走统一工具
        List<DemoType> siblings = demoTypeDao.findByParentId(parentId);
        FarmSortUtils.doSort(siblings, id, sort, DemoType::getId, DemoType::getSortcode,
                DemoType::setSortcode, demoTypeDao::update);
    }
}
