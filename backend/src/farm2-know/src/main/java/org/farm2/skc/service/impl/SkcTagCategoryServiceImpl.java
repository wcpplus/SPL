package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.skc.dao.SkcTagCategoryDao;
import org.farm2.skc.dao.SkcTagCategoryRelDao;
import org.farm2.skc.dao.SkcTagDao;
import org.farm2.skc.domain.SkcTagCategory;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.dto.web.WebTagDto;
import org.farm2.skc.enums.FarmTagLevelEnum;
import org.farm2.skc.service.SkcTagCategoryServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 标签类别
 *
 * @author cbtg自动生成  2025-9-4 19:15:40
 */
@Service
@Slf4j
public class SkcTagCategoryServiceImpl implements SkcTagCategoryServiceInter {
    @Autowired
    private SkcTagCategoryRelDao skcTagCategoryRelDao;
    @Autowired
    private SkcTagDao skcTagDao;
    @Autowired
    private SkcTagCategoryDao skcTagCategoryDao;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;

    @Transactional
    @Override
    public SkcTagCategory insertSkcTagCategoryEntity(SkcTagCategory skcTagCategory) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位（null 时 resetSortCodes 追加到末尾）
        Integer userSortcode = skcTagCategory.getSortcode();
        FarmDbFields.initInsertBean(skcTagCategory, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcTagCategory.getType(), "1", skcTagCategory::setType);
        skcTagCategoryDao.insert(skcTagCategory);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        //新类别插入目标排序位，其他类别依次让位，保证排序号不重号
        resetSortCodes(skcTagCategory.getId(), userSortcode);
        return skcTagCategory;
    }

    @Transactional
    @Override
    public SkcTagCategory editSkcTagCategoryEntity(SkcTagCategory skcTagCategory) {
        SkcTagCategory saveSkcTagCategory = getSkcTagCategoryById(skcTagCategory.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTagCategory, I18n.msg("标签类别不存在:?", skcTagCategory.getId()));
        saveSkcTagCategory.setId(skcTagCategory.getId());
        saveSkcTagCategory.setCtime(skcTagCategory.getCtime());
        saveSkcTagCategory.setEtime(skcTagCategory.getEtime());
        saveSkcTagCategory.setAppmodel(skcTagCategory.getAppmodel());
        saveSkcTagCategory.setEuserkey(skcTagCategory.getEuserkey());
        saveSkcTagCategory.setCuserkey(skcTagCategory.getCuserkey());
        saveSkcTagCategory.setState(skcTagCategory.getState());
        saveSkcTagCategory.setNote(skcTagCategory.getNote());
        saveSkcTagCategory.setName(skcTagCategory.getName());
        saveSkcTagCategory.setSortcode(skcTagCategory.getSortcode());
        saveSkcTagCategory.setTaglevel(skcTagCategory.getTaglevel());

        FarmDbFields.initUpdateBean(saveSkcTagCategory, FarmUserContextLoader.getCurrentUser());
        skcTagCategoryDao.update(saveSkcTagCategory);
        //修改排序号时，相同及之后排序号的类别依次让位，保证排序号不重号
        resetSortCodes(skcTagCategory.getId(), skcTagCategory.getSortcode());
        //类别分级可能变更，清空标签分型缓存
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
        return saveSkcTagCategory;
    }

    /**
     * 重排类别排序号：将指定类别放到目标排序位，其余类别按原顺序（排序号、创建时间）依次让位，
     * 全表从1开始重新编号，保证排序号不重号（同时可修复存量重号数据）
     *
     * @param selfId         本次新增/修改的类别id
     * @param targetSortcode 目标排序号（即目标位置，从1开始）；为空或超出范围时放到末尾
     */
    private void resetSortCodes(String selfId, Integer targetSortcode) {
        List<SkcTagCategory> nodes = new ArrayList<>();
        SkcTagCategory self = null;
        for (SkcTagCategory node : skcTagCategoryDao.findAll()) {
            if (node.getId().equals(selfId)) {
                self = node;
            } else {
                nodes.add(node);
            }
        }
        if (self == null) {
            return;
        }
        nodes.sort(Comparator
                .comparing((SkcTagCategory node) -> node.getSortcode() == null ? Integer.MAX_VALUE : node.getSortcode())
                .thenComparing(node -> node.getCtime() == null ? "" : node.getCtime()));
        int index = targetSortcode == null ? nodes.size()
                : Math.min(Math.max(targetSortcode - 1, 0), nodes.size());
        nodes.add(index, self);
        int sort = 1;
        for (SkcTagCategory node : nodes) {
            if (node.getSortcode() == null || node.getSortcode() != sort) {
                node.setSortcode(sort);
                skcTagCategoryDao.update(node);
            }
            sort++;
        }
    }

    @Transactional
    @Override
    public SkcTagCategory getSkcTagCategoryById(String id) {
        return skcTagCategoryDao.findById(id);
    }

    @Override
    public List<SkcTagCategory> getSkcTagCategorys(DataQuery query) {
        return skcTagCategoryDao.queryData(query.setCount(false)).getData(SkcTagCategory.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTagCategory(DataQuery query) {
        DataResult result = skcTagCategoryDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTagCategoryNum(DataQuery query) {
        return skcTagCategoryDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTagCategory(String id) {
        /*[tree：树形结构使用]
        if ( skcTagCategoryDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        skcTagCategoryDao.deleteById(id);
        skcTagCategoryRelDao.delete(DBRuleList.getInstance().add(new DBRule("CATEGORYID", id, "=")).toList());
        //类别删除影响其下标签分型，清空缓存
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTagCategoryDao.countData(query);
    }

    @Override
    public SkcTagCategory findByName(String name) {
        if (StringUtils.isBlank(name)) {
            return null;
        }
        List<SkcTagCategory> list = skcTagCategoryDao.find(
                DBRuleList.getInstance().add(new DBRule("NAME", name.trim(), "=")).toList());
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    public List<WebTagDto> getCategoryTags(String categoryId) {
        DataResult data = skcTagCategoryRelDao.queryData(DataQuery.getInstance().setPageSize(50).addRule(new DBRule("CATEGORYID", categoryId, "=")));
        return data.getData().stream().map(node -> {
            SkcTag tag = skcTagDao.findById((String) node.get("TAGID"));
            WebTagDto dto = new WebTagDto();
            if (tag != null) {
                dto.setType("2");
                dto.setKnowNum(0);
                dto.setName(tag.getName());
                dto.setTagkey(tag.getTagkey());
                //填充标签分级（与标签分级判定同源，带缓存），供前端按分级配色
                FarmTagLevelEnum level = skcTagServiceImpl.resolveTagLevel(tag.getId(), true);
                dto.setTaglevel(level == null ? null : level.name());
            }
            return dto;
        }).toList();
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcTagCategory node = getSkcTagCategoryById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcTagCategory target = getSkcTagCategoryById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTagCategoryDao.update(node);
            // 构造所有树TREECODE
            List<SkcTagCategory> list = skcTagCategoryDao.findSubNodes(sourceId);
            for (SkcTagCategory treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SkcTagCategory node = skcTagCategoryDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(skcTagCategoryDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    skcTagCategoryDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTagCategory node =  skcTagCategoryDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTagCategoryDao.update(node);
        }
    }*/
}
