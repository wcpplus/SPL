package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.skc.dao.SkcKnowDao;
import org.farm2.skc.dao.SkcTypeDao;
import org.farm2.skc.dao.SkcKnowTypeDao;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.domain.SkcKnowType;
import org.farm2.skc.service.SkcKnowTypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 知识分类
 *
 * @author cbtg自动生成  2025-4-1 16:11:08
 */
@Service
@Slf4j
public class SkcKnowTypeServiceImpl implements SkcKnowTypeServiceInter {

    @Autowired
    private SkcTypeDao skcTypeDao;
    @Autowired
    private SkcKnowTypeDao skcTypeKnowDao;
    @Autowired
    private SkcKnowDao skcKnowDao;

    @Transactional
    @Override
    public SkcKnowType insertSkcTypeKnowEntity(SkcKnowType skcTypeKnow) {
        FarmDbFields.initInsertBean(skcTypeKnow, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcTypeKnow.getType(), "1", skcTypeKnow::setType);
        skcTypeKnowDao.insert(skcTypeKnow);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return skcTypeKnow;
    }

    @Transactional
    @Override
    public SkcKnowType editSkcTypeKnowEntity(SkcKnowType skcTypeKnow) {
        SkcKnowType saveSkcTypeKnow = getSkcTypeKnowById(skcTypeKnow.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTypeKnow, I18n.msg("知识分类不存在:?", skcTypeKnow.getId()));
        saveSkcTypeKnow.setId(skcTypeKnow.getId());
        saveSkcTypeKnow.setState(skcTypeKnow.getState());
        saveSkcTypeKnow.setNote(skcTypeKnow.getNote());
        saveSkcTypeKnow.setKnowid(skcTypeKnow.getKnowid());
        saveSkcTypeKnow.setTypeid(skcTypeKnow.getTypeid());

        FarmDbFields.initUpdateBean(saveSkcTypeKnow, FarmUserContextLoader.getCurrentUser());
        skcTypeKnowDao.update(saveSkcTypeKnow);
        return saveSkcTypeKnow;
    }

    @Transactional
    @Override
    public SkcKnowType getSkcTypeKnowById(String id) {
        return skcTypeKnowDao.findById(id);
    }

    @Override
    public List<SkcKnowType> getSkcTypeKnows(DataQuery query) {
        return skcTypeKnowDao.queryData(query.setCount(false)).getData(SkcKnowType.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTypeKnow(DataQuery query) {
        DataResult result = skcTypeKnowDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTypeKnowNum(DataQuery query) {
        return skcTypeKnowDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTypeKnow(String id) {
        /*[tree：树形结构使用]
        if ( skcTypeKnowDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        //先取出关系记录（删除后拿不到knowid）：解绑分类会影响分块策略选举，需触发知识更新事件重建切片
        SkcKnowType relation = skcTypeKnowDao.findById(id);
        skcTypeKnowDao.deleteById(id);
        if (relation != null) {
            Farm2Events.builder(F2EObjectT.KNOW, relation.getKnowid(), F2EActionT.UPDATE).emit();
        }
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTypeKnowDao.countData(query);
    }

    private void addKnowType(String knowId, String typeId) {
        SkcType type = skcTypeDao.findById(typeId);
        if (type == null) {
            throw new RuntimeException("知识分类不存在:" + typeId);
        }
        SkcKnow know = skcKnowDao.findById(knowId);
        if (know == null) {
            throw new RuntimeException("知识不存在:" + knowId);
        }
        skcTypeKnowDao.delete(DBRuleList.getInstance().add(new DBRule("TYPEID", typeId.trim(), "=")).add(new DBRule("KNOWID", knowId.trim(), "=")).toList());
        SkcKnowType typeknow = new SkcKnowType();
        typeknow.setState("1");
        typeknow.setTypeid(typeId);
        typeknow.setKnowid(knowId);
        skcTypeKnowDao.insert(typeknow);
    }

    @Transactional
    @Override
    public void delKnowType(String knowId) {
        skcTypeKnowDao.delete(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId.trim(), "=")).toList());
    }

    @Transactional
    @Override
    public void bindKnowTypes(String knowId, List<String> typeids) {
        delKnowType(knowId);
        List<SkcType> types = new ArrayList<>();
        for (String typeId : typeids) {
            SkcType type = skcTypeDao.findById(typeId);
            types.add(type);
        }
        types.sort(new Comparator<SkcType>() {
            @Override
            public int compare(SkcType o1, SkcType o2) {
                return o2.getTreecode().length() - o1.getTreecode().length();
            }
        });
        Set<String> ids = new HashSet<>();
        for (SkcType type : types) {
            if (!ids.contains(type.getId())) {
                String treecode = type.getTreecode();
                ids.addAll(FarmStringUtils.splitStringByLength(treecode, 32));
                addKnowType(knowId, type.getId());
            }
        }
    }

    @Override
    public List<String> getKnowTypeIds(String knowId) {
        List<SkcKnowType> list = skcTypeKnowDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId.trim(), "=")).toList());
        if (list.size() == 0) {
            return new ArrayList<>();
        } else {
            return list.stream().map((node) -> node.getTypeid()).toList();
        }
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcTypeKnow node = getSkcTypeKnowById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcTypeKnow target = getSkcTypeKnowById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTypeKnowDao.update(node);
            // 构造所有树TREECODE
            List<SkcTypeKnow> list = skcTypeKnowDao.findSubNodes(sourceId);
            for (SkcTypeKnow treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    SkcTypeKnow node = skcTypeKnowDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(skcTypeKnowDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    skcTypeKnowDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTypeKnow node =  skcTypeKnowDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTypeKnowDao.update(node);
        }
    }*/
}
