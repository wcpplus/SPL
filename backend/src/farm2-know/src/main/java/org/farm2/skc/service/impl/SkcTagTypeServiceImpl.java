package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.skc.dao.SkcTagDao;
import org.farm2.skc.dao.SkcTagTypeDao;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.domain.SkcTagType;
import org.farm2.skc.service.SkcTagTypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 系统标签分类
 *
 * @author cbtg自动生成  2025-4-15 11:36:41
 */
@Service
@Slf4j
public class SkcTagTypeServiceImpl implements SkcTagTypeServiceInter {


    @Autowired
    private SkcTagTypeDao skcTagTypeDao;
    @Autowired
    private SkcTagDao skcTagDao;
    @Transactional
    @Override
    public SkcTagType editSkcTagTypeEntity(SkcTagType skcTagType) {
        SkcTagType saveSkcTagType = getSkcTagTypeById(skcTagType.getId());
        FarmExceptionUtils.throwNullEx(saveSkcTagType, I18n.msg("系统标签分类不存在:?", skcTagType.getId()));
        // sortcode 是否变化（决定更新后是否需要重排）
        boolean needResort = !Objects.equals(saveSkcTagType.getSortcode(), skcTagType.getSortcode());
        saveSkcTagType.setId(skcTagType.getId());
        saveSkcTagType.setCtime(skcTagType.getCtime());
        saveSkcTagType.setEuserkey(skcTagType.getEuserkey());
        saveSkcTagType.setState(skcTagType.getState());
        saveSkcTagType.setNote(skcTagType.getNote());
        saveSkcTagType.setName(skcTagType.getName());
        saveSkcTagType.setSortcode(skcTagType.getSortcode());
        saveSkcTagType.setParentid(skcTagType.getParentid());
        saveSkcTagType.setTreecode(skcTagType.getTreecode());
        saveSkcTagType.setTagkey(skcTagType.getTagkey());

        FarmDbFields.initUpdateBean(saveSkcTagType, FarmUserContextLoader.getCurrentUser());
        skcTagTypeDao.update(saveSkcTagType);
        // sortcode 变化时按指定位置重排同标签同级的兄弟节点，避免排序重复
        if (needResort && skcTagType.getSortcode() != null) {
            doSort(skcTagType.getId(), saveSkcTagType.getTagkey(), saveSkcTagType.getParentid(), skcTagType.getSortcode());
        }
        return saveSkcTagType;
    }

    /**
     * 将指定节点插入到同标签（tagkey）同级（parentid）的目标排序位（sort 从1开始），
     * 其余兄弟节点依次让位并重新编号，保证排序号不重号（sortcode 为 null 的历史数据按 0 参与排序并被重写）
     */
    private void doSort(String id, String tagkey, String parentid, Integer sort) {
        if (StringUtils.isBlank(id) || StringUtils.isBlank(tagkey) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        List<SkcTagType> siblings = skcTagTypeDao.find(DBRuleList.getInstance()
                .add(new DBRule("TAGKEY", tagkey, "="))
                .add(new DBRule("PARENTID", parentid, "=")).toList());
        FarmSortUtils.doSort(siblings, id, sort, SkcTagType::getId, SkcTagType::getSortcode,
                SkcTagType::setSortcode, skcTagTypeDao::update);
    }

    @Transactional
    @Override
    public SkcTagType getSkcTagTypeById(String id) {
        return skcTagTypeDao.findById(id);
    }

    @Override
    public List<SkcTagType> getSkcTagTypes(DataQuery query) {
        return skcTagTypeDao.queryData(query.setCount(false)).getData(SkcTagType.class);
    }


    @Transactional
    @Override
    public DataResult searchSkcTagType(DataQuery query) {
        DataResult result = skcTagTypeDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcTagTypeNum(DataQuery query) {
        return skcTagTypeDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcTagType(String id) {
        /*[tree：树形结构使用]
        if ( skcTagTypeDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        skcTagTypeDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return skcTagTypeDao.countData(query);
    }

    /*[tree：树形结构使用]*/
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcTagType node = getSkcTagTypeById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcTagType target = getSkcTagTypeById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcTagTypeDao.update(node);
            // 构造所有树TREECODE
            List<SkcTagType> list = skcTagTypeDao.findSubNodes(sourceId);
            for (SkcTagType treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }

    /**
     * [tree：树形结构使用]
     * 构造treecode字段
     *
     * @param treeNodeId
     */
    private void initTreeCode(String treeNodeId) {
        SkcTagType node = skcTagTypeDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(skcTagTypeDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        skcTagTypeDao.update(node);
    }

    /* [tree：树形结构使用]*/
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcTagType node = skcTagTypeDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcTagTypeDao.update(node);
        }
    }

    @Override
    @Transactional
    public void insertType(String parentid, String name, String tagkey) {
        SkcTag tag = skcTagDao.findByKey(tagkey);
        if (tag == null) {
            throw new RuntimeException("当前标签key不存在:" + tagkey);
        }
        SkcTagType type = new SkcTagType();
        type.setParentid(parentid);
        type.setName(name);
        type.setTagkey(tag.getTagkey());
        FarmDbFields.initInsertBean(type, FarmUserContextLoader.getCurrentUser());
        // 新增分类自动追加到同标签同级末尾，避免 sortcode 为 null（sortType 排序时对 null 拆箱会 NPE）
        int siblingNum = skcTagTypeDao.find(DBRuleList.getInstance()
                .add(new DBRule("TAGKEY", tag.getTagkey(), "="))
                .add(new DBRule("PARENTID", parentid, "=")).toList()).size();
        type.setSortcode(siblingNum + 1);
        skcTagTypeDao.insert(type);
        initTreeCode(type.getId());
    }

    @Override
    @Transactional
    public List<SkcTagType> getTypesByTagKey(String tagkey) {
        return skcTagTypeDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagkey, "=")).toList());
    }

    @Override
    @Transactional
    public void editType(String typeid, String name) {
        SkcTagType type = skcTagTypeDao.findById(typeid);
        if (type == null) {
            throw new RuntimeException("当前标签分类不存在:" + typeid);
        }
        type.setName(name);
        skcTagTypeDao.update(type);
    }

    @Override
    @Transactional
    public void delType(String typeid) {
        SkcTagType type = skcTagTypeDao.findById(typeid);
        if (type == null) {
            throw new RuntimeException("当前标签分类不存在:" + typeid);
        }
        List<SkcTagType> types = skcTagTypeDao.find(DBRuleList.getInstance().add(new DBRule("TREECODE", type.getId(), "like")).toList());
        for (SkcTagType deltype : types) {
            skcTagTypeDao.deleteById(deltype.getId());
        }
    }

    @Override
    @Transactional
    public void sortType(String typeid, Boolean isUpSort, String tagKey) {
        SkcTagType type = skcTagTypeDao.findById(typeid);
        if (type == null) {
            throw new RuntimeException("当前标签分类不存在:" + typeid);
        }
        List<SkcTagType> types = skcTagTypeDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagKey, "=")).add(new DBRule("PARENTID", type.getParentid(), "=")).toList());
        // sortcode 可能为 null（历史数据），拆箱比较会 NPE，按 0 兜底
        types.sort(Comparator.comparingInt(n -> n.getSortcode() != null ? n.getSortcode() : 0));
        // 获取指定 typeid 的节点索引
        int targetIndex = -1;
        for (int i = 0; i < types.size(); i++) {
            if (typeid.equals(types.get(i).getId())) {
                targetIndex = i;
                break;
            }
        }
        if (isUpSort) {
            // 如果找到目标节点且不是第一个节点，则将其向上移动一格
            if (targetIndex > 0) {
                // 与前一个节点交换位置
                SkcTagType temp = types.get(targetIndex - 1);
                types.set(targetIndex - 1, types.get(targetIndex));
                types.set(targetIndex, temp);
            }
        } else {
            // 如果找到目标节点且不是最后一个节点，则将其向下移动一格
            if (targetIndex >= 0 && targetIndex < types.size() - 1) {
                // 与下一个节点交换位置
                SkcTagType temp = types.get(targetIndex + 1);
                types.set(targetIndex + 1, types.get(targetIndex));
                types.set(targetIndex, temp);
            }
        }
        int n = 0;
        for (SkcTagType savetype : types) {
            n++;
            savetype.setSortcode(n);
            skcTagTypeDao.update(savetype);
        }
    }
}
