package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.DicTypeDao;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 字典类型
 *
 * @author cbtg自动生成  2025-1-7 15:27:42
 */
@Service
@Slf4j
public class DicTypeServiceImpl implements DicTypeServiceInter {


    @Autowired
    private DicTypeDao dicTypeDao;

    @Transactional
    @Override
    public DicType insertDicTypeEntity(DicType dicType) {
        validateKeyUnique(dicType, dicType.getEntityid());
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = dicType.getSortcode();
        FarmDbFields.initInsertBean(dicType, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(dicType.getType(), "1", dicType::setType);
        dicTypeDao.insert(dicType);
        // 插入后按用户指定的sortcode位置重排（作用域：同一字典实体ENTITYID下），避免sort重复；未指定时自动追加末尾
        if (userSortcode != null && userSortcode >= 1) {
            doSort(dicType.getId(), userSortcode);
        } else {
            // 未指定排序位：追加到同实体内末尾（doSort 越界自动收敛到末尾，同时把存量乱序/重号一并重排修复）
            doSort(dicType.getId(), findByEntityId(dicType.getEntityid()).size());
        }
        return dicType;
    }

    @Transactional
    @Override
    public DicType editDicTypeEntity(DicType dicType) {
        DicType saveDicType = getDicTypeById(dicType.getId());
        FarmExceptionUtils.throwNullEx(saveDicType, I18n.msg("字典类型不存在:?", dicType.getId()));
        //归属实体不可改：唯一性范围以库中原 ENTITYID 为准
        validateKeyUnique(dicType, saveDicType.getEntityid());
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveDicType.getSortcode(), dicType.getSortcode());
        saveDicType.setState(dicType.getState());
        saveDicType.setNote(dicType.getNote());
        saveDicType.setName(dicType.getName());
        saveDicType.setKeyid(dicType.getKeyid());
        saveDicType.setSortcode(dicType.getSortcode());
        FarmDbFields.initUpdateBean(saveDicType, FarmUserContextLoader.getCurrentUser());
        dicTypeDao.update(saveDicType);
        // sortcode 变化时按指定位置重排，避免排序重复
        if (needResort && dicType.getSortcode() != null) {
            doSort(dicType.getId(), dicType.getSortcode());
        }
        return saveDicType;
    }

    /**
     * 按字典实体查询其下所有字典类型（排序作用域为同一 ENTITYID；DicTypeDao 无 find 方法，
     * 字典类型数据量小，findAll 后内存过滤）
     */
    private List<DicType> findByEntityId(String entityid) {
        List<DicType> nodes = new ArrayList<>();
        for (DicType node : dicTypeDao.findAll()) {
            if (Objects.equals(node.getEntityid(), entityid)) {
                nodes.add(node);
            }
        }
        return nodes;
    }

    /**
     * 将指定记录插入到同字典实体（ENTITYID）内的目标排序位（sort 从1开始），
     * 其余记录依次让位并从1开始重新编号，保证同实体内排序号不重号
     */
    private void doSort(String id, Integer sort) {
        DicType self = dicTypeDao.findById(id);
        if (self == null) {
            throw new RuntimeException("节点不存在: " + id);
        }
        List<DicType> nodes = findByEntityId(self.getEntityid());
        FarmSortUtils.doSort(nodes, id, sort, DicType::getId, DicType::getSortcode,
                DicType::setSortcode, dicTypeDao::update);
    }

    @Transactional
    @Override
    public DicType getDicTypeById(String id) {
        return dicTypeDao.findById(id);
    }

    /**
     * 校验字典项标识：非空、去首尾空格、同一字典实体（ENTITYID）下唯一（id 对应行除外）。
     * 不同字典实体允许使用相同 KEYID（如各自都有 TYPE_01），故唯一性范围是 ENTITYID+KEYID；
     * 数据库另有 UNIQUE(ENTITYID, KEYID) 复合索引兜底并发。
     */
    private void validateKeyUnique(DicType dicType, String entityid) {
        String keyid = dicType.getKeyid() == null ? "" : dicType.getKeyid().trim();
        if (keyid.isEmpty()) {
            throw new RuntimeException("字典项标识不能为空");
        }
        if (entityid == null || entityid.isBlank()) {
            throw new RuntimeException("字典项必须归属字典实体");
        }
        dicType.setKeyid(keyid);
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("ENTITYID", entityid, "="))
                .addRule(new DBRule("KEYID", keyid, "="));
        if (dicType.getId() != null && !dicType.getId().isBlank()) {
            query.addRule(new DBRule("ID", dicType.getId(), "<>"));
        }
        if (dicTypeDao.countData(query) > 0) {
            throw new RuntimeException("同一字典下已存在相同标识的字典项:" + keyid);
        }
    }

    @Override
    public List<DicType> getDicTypes(DataQuery query) {
        return dicTypeDao.queryData(query.setCount(false)).getData(DicType.class);
    }


    @Transactional
    @Override
    public DataResult searchDicType(DataQuery query) {
        DataResult result = dicTypeDao.queryData(query);
        return result;
    }

    @Override
    public int getDicTypeNum(DataQuery query) {
        return dicTypeDao.countData(query);
    }


    @Transactional
    @Override
    public void delDicType(String id) {
        /*[tree：树形结构使用]
        if ( dicTypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        dicTypeDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return dicTypeDao.countData(query);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            DicType node = getDicTypeById(sourceId);
            if (!"NONE".equals(targetId)) {
                DicType target = getDicTypeById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            dicTypeDao.update(node);
            // 构造所有树TREECODE
            List<DicType> list = dicTypeDao.findSubNodes(sourceId);
            for (DicType treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    DicType node = dicTypeDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(dicTypeDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    dicTypeDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            DicType node =  dicTypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            dicTypeDao.update(node);
        }
    }*/
}
