package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.dao.DicTypeDao;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.DicEntityDao;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 数据字典
 *
 * @author cbtg自动生成  2025-1-7 13:49:27
 */
@Service
@Slf4j
public class DicEntityServiceImpl implements DicEntityServiceInter {
    @Autowired
    private DicTypeDao dicTypeDao;

    @Autowired
    private DicEntityDao dicEntityDao;

    @Transactional
    @Override
    public DicEntity insertDicEntityEntity(DicEntity dicEntity) {
        validateKeyUnique(dicEntity);
        FarmDbFields.initInsertBean(dicEntity, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(dicEntity.getType(), "1", dicEntity::setType);
        dicEntityDao.insert(dicEntity);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return dicEntity;
    }

    @Transactional
    @Override
    public DicEntity editDicEntityEntity(DicEntity dicEntity) {
        DicEntity saveDicEntity = getDicEntityById(dicEntity.getId());
        FarmExceptionUtils.throwNullEx(saveDicEntity, I18n.msg("数据字典不存在:?", dicEntity.getId()));
        validateKeyUnique(dicEntity);
        saveDicEntity.setId(dicEntity.getId());
        saveDicEntity.setCtime(dicEntity.getCtime());
        saveDicEntity.setEtime(dicEntity.getEtime());
        saveDicEntity.setEuserkey(dicEntity.getEuserkey());
        saveDicEntity.setCuserkey(dicEntity.getCuserkey());
        saveDicEntity.setState(dicEntity.getState());
        saveDicEntity.setNote(dicEntity.getNote());
        saveDicEntity.setName(dicEntity.getName());
        saveDicEntity.setKeyid(dicEntity.getKeyid());
        saveDicEntity.setType(dicEntity.getType());

        FarmDbFields.initUpdateBean(saveDicEntity, FarmUserContextLoader.getCurrentUser());
        dicEntityDao.update(saveDicEntity);
        return saveDicEntity;
    }

    @Transactional
    @Override
    public DicEntity getDicEntityById(String id) {
        return dicEntityDao.findById(id);
    }

    @Override
    public List<DicEntity> getDicEntitys(DataQuery query) {
        return dicEntityDao.queryData(query.setCount(false)).getData(DicEntity.class);
    }


    @Transactional
    @Override
    public DataResult searchDicEntity(DataQuery query) {
        DataResult result = dicEntityDao.queryData(query);
        return result;
    }

    @Override
    public int getDicEntityNum(DataQuery query) {
        return dicEntityDao.countData(query);
    }


    @Transactional
    @Override
    public void delDicEntity(String id) {
        //删除字典选项
        dicTypeDao.delete(DBRule.getInstance("ENTITYID", id, "=").getRules());
        dicEntityDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return dicEntityDao.countData(query);
    }

    @Override
    public DicEntity getDicEntityByKeyId(String keyid) {
        return dicEntityDao.queryOne(DBRule.getInstance("KEYID", keyid, "=").getRules());
    }

    /**
     * 校验字典标识：非空、去首尾空格、全局唯一（id 对应行除外）。
     * getDicEntityByKeyId 按 KEYID queryOne 取值，隐含 KEYID 唯一假设，须在此强制；
     * 数据库另有 UNIQUE(KEYID) 索引兜底并发。
     */
    private void validateKeyUnique(DicEntity dicEntity) {
        String keyid = dicEntity.getKeyid() == null ? "" : dicEntity.getKeyid().trim();
        if (keyid.isEmpty()) {
            throw new RuntimeException("字典标识不能为空");
        }
        dicEntity.setKeyid(keyid);
        if (dicEntityDao.isExist(dicEntity.getId(), "KEYID", keyid)) {
            throw new RuntimeException("字典标识已存在:" + keyid);
        }
    }
}
