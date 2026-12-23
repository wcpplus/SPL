package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.skc.dao.SkcTagDao;
import org.farm2.skc.dao.SkcTypeDao;
import org.farm2.skc.dao.SkcTypeTagDao;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.domain.SkcTypeTag;
import org.farm2.skc.service.SkcTypeTagServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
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
import java.util.List;

/**
 * 分类标签
 *
 * @author cbtg自动生成  2025-4-1 11:25:35
 */
@Service
@Slf4j
public class SkcTypeTagServiceImpl implements SkcTypeTagServiceInter {

    @Autowired
    private SkcTagDao skcTagDao;
    @Autowired
    private SkcTypeTagDao skcTypeTagDao;
    @Autowired
    private SkcTypeDao skcTypeDao;

    @Transactional
    @Override
    public SkcTypeTag insertSkcTypeTagEntity(SkcTypeTag skcTypeTag) {
        FarmDbFields.initInsertBean(skcTypeTag, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcTypeTag.getType(), "1", skcTypeTag::setType);
        skcTypeTagDao.insert(skcTypeTag);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return skcTypeTag;
    }

    @Transactional
    @Override
    public SkcTypeTag editSkcTypeTagEntity(SkcTypeTag skcTypeTag) {
        SkcTypeTag saveSkcTypeTag = getSkcTypeTagById(skcTypeTag.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTypeTag, I18n.msg("分类标签不存在:?", skcTypeTag.getId()));
        saveSkcTypeTag.setId(skcTypeTag.getId());
        saveSkcTypeTag.setState(skcTypeTag.getState());
        saveSkcTypeTag.setNote(skcTypeTag.getNote());
        saveSkcTypeTag.setTagid(skcTypeTag.getTagid());

        FarmDbFields.initUpdateBean(saveSkcTypeTag, FarmUserContextLoader.getCurrentUser());
        skcTypeTagDao.update(saveSkcTypeTag);
        return saveSkcTypeTag;
    }

    @Transactional
    @Override
    public SkcTypeTag getSkcTypeTagById(String id) {
        return skcTypeTagDao.findById(id);
    }

    @Override
    public List<SkcTypeTag> getSkcTypeTags(DataQuery query) {
        return skcTypeTagDao.queryData(query.setCount(false)).getData(SkcTypeTag.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTypeTag(DataQuery query) {
        DataResult result = skcTypeTagDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTypeTagNum(DataQuery query) {
        return skcTypeTagDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTypeTag(String id) {
        /*[tree：树形结构使用]
        if ( skcTypeTagDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        skcTypeTagDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTypeTagDao.countData(query);
    }

    @Transactional
    @Override
    public void addTag(String typeId, List<String> tagIds) {
        //查询标签信息
        SkcType type = skcTypeDao.findById(typeId);
        if (type == null) {
            throw new RuntimeException("未找到该分类：" + typeId);
        }
        for (String tagId : tagIds) {
            SkcTag tag = skcTagDao.findById(tagId);
            if (tag == null) {
                throw new RuntimeException("未找到该系统标签：" + tagId);
            }
            //删除分类标签
            skcTypeTagDao.delete(DBRuleList.getInstance().add(new DBRule("TYPEID", typeId, "=")).add(new DBRule("TAGID", tagId, "=")).toList());
            //添加标签到分类
            SkcTypeTag ttag = new SkcTypeTag();
            ttag.setTypeid(typeId);
            ttag.setTagid(tagId);
            ttag.setState("1");
            skcTypeTagDao.insert(ttag);
        }
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcTypeTag node = getSkcTypeTagById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcTypeTag target = getSkcTypeTagById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTypeTagDao.update(node);
            // 构造所有树TREECODE
            List<SkcTypeTag> list = skcTypeTagDao.findSubNodes(sourceId);
            for (SkcTypeTag treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SkcTypeTag node = skcTypeTagDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(skcTypeTagDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    skcTypeTagDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTypeTag node =  skcTypeTagDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTypeTagDao.update(node);
        }
    }*/
}
