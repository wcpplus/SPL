package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.hr.service.HrJobGradeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 职等
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrJobGradeServiceImpl implements HrJobGradeServiceInter {

    @Autowired
    private HrJobGradeDao hrJobGradeDao;
    @Autowired
    private HrJobLevelDao hrJobLevelDao;
    @Autowired
    private HrPositionDao hrPositionDao;

    @Transactional
    @Override
    public HrJobGrade insertGradeEntity(HrJobGrade entity) {
        checkCodeUnique(null, entity.getCode());
        checkLevelnumUnique(null, entity.getLevelnum());
        if (StringUtils.isBlank(entity.getState())) {
            entity.setState("1");
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrJobGradeDao.insert(entity);
        return entity;
    }

    @Transactional
    @Override
    public HrJobGrade editGradeEntity(HrJobGrade entity) {
        HrJobGrade save = getGradeById(entity.getId());
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职等不存在:?", entity.getId()));
        checkCodeUnique(entity.getId(), entity.getCode());
        checkLevelnumUnique(entity.getId(), entity.getLevelnum());
        // 白名单复制
        save.setName(entity.getName());
        save.setCode(entity.getCode());
        save.setLevelnum(entity.getLevelnum());
        save.setState(entity.getState());
        save.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobGradeDao.update(save);
        return save;
    }

    @Transactional
    @Override
    public void delGrade(String id) {
        HrJobGrade save = getGradeById(id);
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职等不存在:?", id));
        // 引用保护（规则 9）：被职级/岗位引用（STATE='1'）禁止删除
        if (hrJobLevelDao.countData(HrJobSeriesServiceImpl.refQuery("GRADEID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该职等已被职级引用，不能删除:?", save.getName()));
        }
        if (hrPositionDao.countData(HrJobSeriesServiceImpl.refQuery("GRADEID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该职等已被岗位引用，不能删除:?", save.getName()));
        }
        // 逻辑删除，不物理删
        save.setState("9");
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobGradeDao.update(save);
    }

    /** CODE 全局唯一（STATE IN ('0','1') 参与校验，STATE='9' 可复用，规则 3.8） */
    private void checkCodeUnique(String excludeId, String code) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrJobGradeDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("职等编码已存在:?", code));
        }
    }

    /** LEVELNUM 全局唯一（应用层，规则同 CODE） */
    private void checkLevelnumUnique(String excludeId, Integer levelnum) {
        if (levelnum == null) {
            return;
        }
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("LEVELNUM", levelnum, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrJobGradeDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("职等数值已存在:?", String.valueOf(levelnum)));
        }
    }

    @Override
    public HrJobGrade getGradeById(String id) {
        return hrJobGradeDao.findById(id);
    }

    @Override
    public List<HrJobGrade> getGradeList(DataQuery query) {
        return hrJobGradeDao.queryData(query.setCount(false)).getData(HrJobGrade.class);
    }

    @Override
    public DataResult searchGrade(DataQuery query) {
        return hrJobGradeDao.queryData(query);
    }

    @Override
    public int getGradeNum(DataQuery query) {
        return hrJobGradeDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrJobGradeDao.countData(query);
    }
}
