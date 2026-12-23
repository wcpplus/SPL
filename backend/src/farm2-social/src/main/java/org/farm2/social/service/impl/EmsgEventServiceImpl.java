package org.farm2.social.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.social.dao.EmsgEventDao;
import org.farm2.social.domain.EmsgEvent;
import org.farm2.social.service.EmsgEventServiceInter;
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

/**事件消息规则 
 * @author cbtg自动生成  2026-5-12 21:35:52 
 */
@Service
@Slf4j
public class EmsgEventServiceImpl implements EmsgEventServiceInter {


    @Autowired
    private EmsgEventDao emsgEventDao;

    @Transactional
    @Override
    public EmsgEvent insertEmsgEventEntity(EmsgEvent emsgEvent) {
        FarmDbFields.initInsertBean(emsgEvent, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(emsgEvent.getType(), "1", emsgEvent::setType);
        emsgEventDao.insert(emsgEvent);
       //[tree：树形结构使用]
       //initTreeCode(actions.getId());
        return emsgEvent;
    }

    @Transactional
    @Override
    public EmsgEvent editEmsgEventEntity(EmsgEvent emsgEvent) {
        EmsgEvent saveEmsgEvent = getEmsgEventById(emsgEvent.getId());
        FarmExceptionUtils.throwNullEx(saveEmsgEvent, I18n.msg("事件消息规则不存在:?", emsgEvent.getId()));
        saveEmsgEvent.setId(emsgEvent.getId());
        saveEmsgEvent.setState(emsgEvent.getState());
        saveEmsgEvent.setNote(emsgEvent.getNote());
        saveEmsgEvent.setName(emsgEvent.getName());
        saveEmsgEvent.setObjecttype(emsgEvent.getObjecttype());
        saveEmsgEvent.setActiontype(emsgEvent.getActiontype());
        saveEmsgEvent.setMsgtitle(emsgEvent.getMsgtitle());
        saveEmsgEvent.setMsgcontent(emsgEvent.getMsgcontent());
         
        FarmDbFields.initUpdateBean(saveEmsgEvent, FarmUserContextLoader.getCurrentUser());
        emsgEventDao.update(saveEmsgEvent);
        return saveEmsgEvent;
    }

    @Transactional
    @Override
    public EmsgEvent getEmsgEventById(String id) {
        return emsgEventDao.findById(id);
    }

    @Override
    public List<EmsgEvent> getEmsgEvents(DataQuery query) {
        return emsgEventDao.queryData(query.setCount(false)).getData(EmsgEvent.class);
    }



    @Transactional
    @Override
    public DataResult searchEmsgEvent(DataQuery query) {
        DataResult result = emsgEventDao.queryData(query);
        return result;
    }

    @Override
    public int getEmsgEventNum(DataQuery query) {
        return emsgEventDao.countData(query);
    }


    @Transactional
    @Override
    public void delEmsgEvent(String id) {
        /*[tree：树形结构使用]
        if ( emsgEventDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        emsgEventDao.deleteById(id);
    }
    
    @Override
    public int getNum(DataQuery query) {
        return  emsgEventDao.countData(query);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            EmsgEvent node = getEmsgEventById(sourceId);
            if (!"NONE".equals(targetId)) {
                EmsgEvent target = getEmsgEventById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            emsgEventDao.update(node);
            // 构造所有树TREECODE
            List<EmsgEvent> list = emsgEventDao.findSubNodes(sourceId);
            for (EmsgEvent treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/
    
     /**[tree：树形结构使用]
      * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
        EmsgEvent node = emsgEventDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(emsgEventDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        emsgEventDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            EmsgEvent node =  emsgEventDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            emsgEventDao.update(node);
        }
    }*/
}
