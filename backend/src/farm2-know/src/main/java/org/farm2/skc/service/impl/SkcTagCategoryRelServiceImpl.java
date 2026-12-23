package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.skc.dao.SkcTagCategoryRelDao;
import org.farm2.skc.domain.SkcTagCategoryRel;
import org.farm2.skc.service.SkcTagCategoryRelServiceInter;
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

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 标签类别多对多
 *
 * @author cbtg自动生成  2025-9-4 19:18:19
 */
@Service
@Slf4j
public class SkcTagCategoryRelServiceImpl implements SkcTagCategoryRelServiceInter {


    @Autowired
    private SkcTagCategoryRelDao skcTagCategoryRelDao;

    @Transactional
    @Override
    public SkcTagCategoryRel insertSkcTagCategoryRelEntity(SkcTagCategoryRel skcTagCategoryRel) {
        skcTagCategoryRelDao.delete(DBRuleList.getInstance()
                .add(new DBRule("TAGID", skcTagCategoryRel.getTagid(), "="))
                .add(new DBRule("CATEGORYID", skcTagCategoryRel.getCategoryid(), "="))
                .toList());

        FarmDbFields.initInsertBean(skcTagCategoryRel, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcTagCategoryRel.getType(), "1", skcTagCategoryRel::setType);
        skcTagCategoryRelDao.insert(skcTagCategoryRel);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        //标签类别关联变更，清空标签分型缓存
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
        return skcTagCategoryRel;
    }

    @Transactional
    @Override
    public SkcTagCategoryRel editSkcTagCategoryRelEntity(SkcTagCategoryRel skcTagCategoryRel) {
        SkcTagCategoryRel saveSkcTagCategoryRel = getSkcTagCategoryRelById(skcTagCategoryRel.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTagCategoryRel, I18n.msg("标签类别多对多不存在:?", skcTagCategoryRel.getId()));
        saveSkcTagCategoryRel.setId(skcTagCategoryRel.getId());
        saveSkcTagCategoryRel.setCtime(skcTagCategoryRel.getCtime());
        saveSkcTagCategoryRel.setCuserkey(skcTagCategoryRel.getCuserkey());
        saveSkcTagCategoryRel.setState(skcTagCategoryRel.getState());
        saveSkcTagCategoryRel.setNote(skcTagCategoryRel.getNote());
        saveSkcTagCategoryRel.setTagid(skcTagCategoryRel.getTagid());
        saveSkcTagCategoryRel.setCategoryid(skcTagCategoryRel.getCategoryid());

        FarmDbFields.initUpdateBean(saveSkcTagCategoryRel, FarmUserContextLoader.getCurrentUser());
        skcTagCategoryRelDao.update(saveSkcTagCategoryRel);
        //标签类别关联变更，清空标签分型缓存
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
        return saveSkcTagCategoryRel;
    }

    @Transactional
    @Override
    public SkcTagCategoryRel getSkcTagCategoryRelById(String id) {
        return skcTagCategoryRelDao.findById(id);
    }

    @Override
    public List<SkcTagCategoryRel> getSkcTagCategoryRels(DataQuery query) {
        return skcTagCategoryRelDao.queryData(query.setCount(false)).getData(SkcTagCategoryRel.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTagCategoryRel(DataQuery query) {
        DataResult result = skcTagCategoryRelDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTagCategoryRelNum(DataQuery query) {
        return skcTagCategoryRelDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTagCategoryRel(String id) {
        /*[tree：树形结构使用]
        if ( skcTagCategoryRelDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        skcTagCategoryRelDao.deleteById(id);
        //标签类别关联变更，清空标签分型缓存
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTagCategoryRelDao.countData(query);
    }

    @Override
    public Set<String> getCategoryTagIds(String categoryId, int size) {
        List<SkcTagCategoryRel> tagCategorys = getSkcTagCategoryRels(DataQuery.getInstance().setPageSize(size).addRule(new DBRule("CATEGORYID", categoryId, "=")));
        return tagCategorys.stream().map(node -> node.getTagid()).collect(Collectors.toSet());
    }

    @Override
    public void bind(String tagid, String categoryid) {
        SkcTagCategoryRel skcTagCategoryRel = new SkcTagCategoryRel();
        skcTagCategoryRel.setTagid(tagid);
        skcTagCategoryRel.setCategoryid(categoryid);
        insertSkcTagCategoryRelEntity(skcTagCategoryRel);
    }

    @Transactional
    @Override
    public void rebindCategories(String tagId, Collection<String> categoryIds) {
        // 先解除该标签的全部类别归属，再逐个重新绑定；bind 内部已先删后插、天然幂等
        skcTagCategoryRelDao.delete(DBRuleList.getInstance().add(new DBRule("TAGID", tagId, "=")).toList());
        FarmCaches.getInstance().clearCache(FarmCacheKeys.TAG_LEVEL);
        if (categoryIds != null) {
            for (String cid : categoryIds) {
                if (StringUtils.isNotBlank(cid)) {
                    bind(tagId, cid.trim());
                }
            }
        }
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcTagCategoryRel node = getSkcTagCategoryRelById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcTagCategoryRel target = getSkcTagCategoryRelById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTagCategoryRelDao.update(node);
            // 构造所有树TREECODE
            List<SkcTagCategoryRel> list = skcTagCategoryRelDao.findSubNodes(sourceId);
            for (SkcTagCategoryRel treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SkcTagCategoryRel node = skcTagCategoryRelDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(skcTagCategoryRelDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    skcTagCategoryRelDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTagCategoryRel node =  skcTagCategoryRelDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTagCategoryRelDao.update(node);
        }
    }*/
}
