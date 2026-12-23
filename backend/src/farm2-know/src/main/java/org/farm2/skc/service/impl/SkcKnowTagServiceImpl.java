package org.farm2.skc.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.skc.dao.SkcKnowTagDao;
import org.farm2.skc.dao.SkcTagTypeDao;
import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.skc.domain.SkcTagType;
import org.farm2.skc.service.SkcKnowTagServiceInter;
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
import java.util.Comparator;
import java.util.List;

/**知识标签 
 * @author cbtg自动生成  2025-2-11 15:16:30 
 */
@Service
@Slf4j
public class SkcKnowTagServiceImpl implements SkcKnowTagServiceInter {

    @Autowired
    private SkcTagTypeDao skcTagTypeDao;
    @Autowired
    private SkcKnowTagDao skcKnowTagDao;

    @Transactional
    @Override
    public SkcKnowTag insertSkcKnowTagEntity(SkcKnowTag skcKnowTag) {
        FarmDbFields.initInsertBean(skcKnowTag, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(skcKnowTag.getType(), "1", skcKnowTag::setType);
        skcKnowTagDao.insert(skcKnowTag);
       //[tree：树形结构使用]
       //initTreeCode(actions.getId());
        return skcKnowTag;
    }

    @Transactional
    @Override
    public SkcKnowTag editSkcKnowTagEntity(SkcKnowTag skcKnowTag) {
        SkcKnowTag saveSkcKnowTag = getSkcKnowTagById(skcKnowTag.getId());
        FarmExceptionUtils.throwNullEx(saveSkcKnowTag, I18n.msg("知识标签不存在:?", skcKnowTag.getId()));
        saveSkcKnowTag.setId(skcKnowTag.getId());
        saveSkcKnowTag.setCtime(skcKnowTag.getCtime());
        saveSkcKnowTag.setCuserkey(skcKnowTag.getCuserkey());
        saveSkcKnowTag.setState(skcKnowTag.getState());
        saveSkcKnowTag.setNote(skcKnowTag.getNote());
        saveSkcKnowTag.setTagkey(skcKnowTag.getTagkey());
        saveSkcKnowTag.setType(skcKnowTag.getType());
        saveSkcKnowTag.setTitle(skcKnowTag.getTitle());
        saveSkcKnowTag.setKnowid(skcKnowTag.getKnowid());
         
        FarmDbFields.initUpdateBean(saveSkcKnowTag, FarmUserContextLoader.getCurrentUser());
        skcKnowTagDao.update(saveSkcKnowTag);
        return saveSkcKnowTag;
    }

    @Transactional
    @Override
    public SkcKnowTag getSkcKnowTagById(String id) {
        return skcKnowTagDao.findById(id);
    }

    @Override
    public List<SkcKnowTag> getSkcKnowTags(DataQuery query) {
        query.addRule(new DBRule("B.STATE", "1", "="));
        return skcKnowTagDao.queryData(query.setCount(false)).getData(SkcKnowTag.class);
    }



    @Transactional
    @Override
    public DataResult searchSkcKnowTag(DataQuery query) {
        DataResult result = skcKnowTagDao.queryData(query);
        return result;
    }

    @Override
    public int getSkcKnowTagNum(DataQuery query) {
        return skcKnowTagDao.countData(query);
    }


    @Transactional
    @Override
    public void delSkcKnowTag(String id) {
        /*[tree：树形结构使用]
        if ( skcKnowTagDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        skcKnowTagDao.deleteById(id);
    }
    
    @Override
    public int getNum(DataQuery query) {
        return  skcKnowTagDao.countData(query);
    }

    @Override
    public List<SkcKnowTag> getSkcKnowTagByKnowId(String knowId) {
        return skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowId, "=")).toList());
    }

    @Override
    @Transactional
    public void bindKnowType(String knowid, String typeid, String tagkey) {
        //先判断知识是否有tagkey
        if (skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("KNOWID", knowid, "="))
                .add(new DBRule("TAGKEY", tagkey, "=")).toList()).size() <= 0) {
            throw new RuntimeException("该知识无此标签");
        }
        //判断tag是否有这个分类
        if (!typeid.equals("NONE") && skcTagTypeDao.find(DBRuleList.getInstance().add(new DBRule("ID", typeid, "="))
                .add(new DBRule("TAGKEY", tagkey, "=")).toList()).size() <= 0) {
            throw new RuntimeException("该标签无此分类");
        }
        List<SkcKnowTag> knows = skcKnowTagDao.find(DBRuleList.getInstance().add(new DBRule("TAGKEY", tagkey, "=")).add(new DBRule("KNOWID", knowid, "=")).toList());
        if (knows.size() <= 0) {
            throw new RuntimeException("当前知识不存在：" + tagkey + "|" + knowid);
        }
        for (SkcKnowTag knowTag : knows) {
            knowTag.setTagtypeid(typeid);
            knowTag.setTagtypesort(999);
            skcKnowTagDao.update(knowTag);
        }
    }

    @Override
    @Transactional
    public void sortKnow(String knowid, Boolean isUpSort, String tagKey) {
        List<SkcKnowTag> knowTags = skcKnowTagDao.find(DBRuleList.getInstance()//
                .add(new DBRule("TAGKEY", tagKey, "="))//
                .add(new DBRule("KNOWID", knowid, "=")).toList());
        if (knowTags.size() <= 0) {
            throw new RuntimeException("当前标签知识不存在:" + tagKey + "|" + knowid);
        }
        String typeid = knowTags.get(0).getTagtypeid();
        if (StringUtils.isBlank(typeid)) {
            throw new RuntimeException("当前标签知识在标签分类下，无法排序");
        }
        List<SkcKnowTag> sortknows = skcKnowTagDao.find(DBRuleList.getInstance()//
                .add(new DBRule("TAGKEY", tagKey, "="))//
                .add(new DBRule("TAGTYPEID", typeid, "=")).toList());
        // tagtypesort 可能为 null（历史数据），拆箱比较会 NPE，按最大值兜底排到末尾
        sortknows.sort(Comparator.comparingInt(n -> n.getTagtypesort() != null ? n.getTagtypesort() : Integer.MAX_VALUE));
        // 获取指定 typeid 的节点索引
        int targetIndex = -1;
        for (int i = 0; i < sortknows.size(); i++) {
            if (knowid.equals(sortknows.get(i).getKnowid())) {
                targetIndex = i;
                break;
            }
        }
        if (isUpSort) {
            // 如果找到目标节点且不是第一个节点，则将其向上移动一格
            if (targetIndex > 0) {
                // 与前一个节点交换位置
                SkcKnowTag temp = sortknows.get(targetIndex - 1);
                sortknows.set(targetIndex - 1, sortknows.get(targetIndex));
                sortknows.set(targetIndex, temp);
            }
        } else {
            // 如果找到目标节点且不是最后一个节点，则将其向下移动一格
            if (targetIndex >= 0 && targetIndex < sortknows.size() - 1) {
                // 与下一个节点交换位置
                SkcKnowTag temp = sortknows.get(targetIndex + 1);
                sortknows.set(targetIndex + 1, sortknows.get(targetIndex));
                sortknows.set(targetIndex, temp);
            }
        }
        int n = 0;
        for (SkcKnowTag saveKnow : sortknows) {
            n++;
            saveKnow.setTagtypesort(n);
            skcKnowTagDao.update(saveKnow);
        }
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            SkcKnowTag node = getSkcKnowTagById(sourceId);
            if (!"NONE".equals(targetId)) {
                SkcKnowTag target = getSkcKnowTagById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            skcKnowTagDao.update(node);
            // 构造所有树TREECODE
            List<SkcKnowTag> list = skcKnowTagDao.findSubNodes(sourceId);
            for (SkcKnowTag treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/
    
     /**[tree：树形结构使用]
      * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
        SkcKnowTag node = skcKnowTagDao.findById(treeNodeId);
        if (node.getParentid().equals("NONE")) {
            node.setTreecode(node.getId());
        } else {
            node.setTreecode(skcKnowTagDao.findById(node.getParentid()).getTreecode() + node.getId());
        }
        skcKnowTagDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            SkcKnowTag node =  skcKnowTagDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            skcKnowTagDao.update(node);
        }
    }*/
}
