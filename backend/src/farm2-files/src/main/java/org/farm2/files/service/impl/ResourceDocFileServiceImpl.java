package org.farm2.files.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.files.dao.ResourceDocFileDao;
import org.farm2.files.domain.ResourceDocFile;
import org.farm2.files.service.ResourceDocFileServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**富文档附件 
 * @author cbtg自动生成  2026-1-23 15:12:29 
 */
@Service
@Slf4j
public class ResourceDocFileServiceImpl implements ResourceDocFileServiceInter {


    @Autowired
    private ResourceDocFileDao resourceDocFileDao;

    @Transactional
    @Override
    public ResourceDocFile insertResourceDocFileEntity(ResourceDocFile resourceDocFile) {
        FarmDbFields.initInsertBean(resourceDocFile, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(resourceDocFile.getType(), "1", resourceDocFile::setType);
        resourceDocFileDao.insert(resourceDocFile);
       //[tree：树形结构使用]
       //initTreeCode(actions.getId());
        return resourceDocFile;
    }

    @Transactional
    @Override
    public ResourceDocFile editResourceDocFileEntity(ResourceDocFile resourceDocFile) {
        ResourceDocFile saveResourceDocFile = getResourceDocFileById(resourceDocFile.getId());
        FarmExceptionUtils.throwNullEx(saveResourceDocFile, I18n.msg("富文档附件不存在:?", resourceDocFile.getId()));
        saveResourceDocFile.setId(resourceDocFile.getId());
        saveResourceDocFile.setFileid(resourceDocFile.getFileid());
        saveResourceDocFile.setType(resourceDocFile.getType());
        saveResourceDocFile.setExname(resourceDocFile.getExname());
        saveResourceDocFile.setMark(resourceDocFile.getMark());
        saveResourceDocFile.setDocid(resourceDocFile.getDocid());
        saveResourceDocFile.setNote(resourceDocFile.getNote());
        saveResourceDocFile.setName(resourceDocFile.getName());
         
        FarmDbFields.initUpdateBean(saveResourceDocFile, FarmUserContextLoader.getCurrentUser());
        resourceDocFileDao.update(saveResourceDocFile);
        return saveResourceDocFile;
    }

    @Transactional
    @Override
    public ResourceDocFile getResourceDocFileById(String id) {
        return resourceDocFileDao.findById(id);
    }

    @Override
    public List<ResourceDocFile> getResourceDocFiles(DataQuery query) {
        return resourceDocFileDao.queryData(query.setCount(false)).getData(ResourceDocFile.class);
    }



    @Transactional
    @Override
    public DataResult searchResourceDocFile(DataQuery query) {
        DataResult result = resourceDocFileDao.queryData(query);
        return result;
    }

    @Override
    public int getResourceDocFileNum(DataQuery query) {
        return resourceDocFileDao.countData(query);
    }


    @Transactional
    @Override
    public void delResourceDocFile(String id) {
        /*[tree：树形结构使用]
        if ( resourceDocFileDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        resourceDocFileDao.deleteById(id);
    }
    
    @Override
    public int getNum(DataQuery query) {
        return  resourceDocFileDao.countData(query);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            ResourceDocFile node = getResourceDocFileById(sourceId);
            if (!"NONE".equals(targetId)) {
                ResourceDocFile target = getResourceDocFileById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            resourceDocFileDao.update(node);
            // 构造所有树TREECODE
            List<ResourceDocFile> list = resourceDocFileDao.findSubNodes(sourceId);
            for (ResourceDocFile treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/
    
     /**[tree：树形结构使用]
      * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
        ResourceDocFile node = resourceDocFileDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(resourceDocFileDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        resourceDocFileDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            ResourceDocFile node =  resourceDocFileDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            resourceDocFileDao.update(node);
        }
    }*/
}
