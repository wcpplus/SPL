package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.hr.service.HrDutyServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 职务
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrDutyServiceImpl implements HrDutyServiceInter {

    @Autowired
    private HrDutyDao hrDutyDao;
    @Autowired
    private HrPositionDao hrPositionDao;
    @Autowired
    private HrJobGradeDao hrJobGradeDao;

    @Transactional
    @Override
    public HrDuty insertDutyEntity(HrDuty entity) {
        checkCodeUnique(null, entity.getCode());
        normalizeGrade(entity);
        if (StringUtils.isBlank(entity.getState())) {
            entity.setState("1");
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrDutyDao.insert(entity);
        return entity;
    }

    @Transactional
    @Override
    public HrDuty editDutyEntity(HrDuty entity) {
        HrDuty save = getDutyById(entity.getId());
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职务不存在:?", entity.getId()));
        checkCodeUnique(entity.getId(), entity.getCode());
        normalizeGrade(entity);
        // 白名单复制
        save.setName(entity.getName());
        save.setCode(entity.getCode());
        save.setGradeid(entity.getGradeid());
        save.setState(entity.getState());
        save.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrDutyDao.update(save);
        return save;
    }

    @Transactional
    @Override
    public void delDuty(String id) {
        HrDuty save = getDutyById(id);
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职务不存在:?", id));
        // 引用保护（规则 9）：被岗位引用（STATE='1'）禁止删除
        if (hrPositionDao.countData(HrJobSeriesServiceImpl.refQuery("DUTYID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该职务已被岗位引用，不能删除:?", save.getName()));
        }
        // 逻辑删除，不物理删
        save.setState("9");
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrDutyDao.update(save);
    }

    /** 归一管理职等：空白=未指定（NONE）；非空须为存在的职等 */
    private void normalizeGrade(HrDuty entity) {
        String gradeid = StringUtils.trimToNull(entity.getGradeid());
        if (gradeid == null || "NONE".equals(gradeid)) {
            entity.setGradeid("NONE");
            return;
        }
        HrJobGrade grade = hrJobGradeDao.findById(gradeid);
        if (grade == null || "9".equals(grade.getState())) {
            throw new RuntimeException(I18n.msg("职务绑定的职等不存在:?", gradeid));
        }
        entity.setGradeid(gradeid);
    }

    /** CODE 全局唯一（STATE IN ('0','1') 参与校验，STATE='9' 可复用，规则 3.8） */
    private void checkCodeUnique(String excludeId, String code) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrDutyDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("职务编码已存在:?", code));
        }
    }

    @Override
    public HrDuty getDutyById(String id) {
        return hrDutyDao.findById(id);
    }

    /** 批量职务装配为 ID→实体 Map（缺失/已删 ID 自然缺席）；空入参短路不查库 */
    @Override
    public java.util.Map<String, HrDuty> findDutiesByIds(java.util.Collection<String> ids) {
        java.util.Map<String, HrDuty> map = new java.util.HashMap<>();
        if (ids == null || ids.isEmpty()) {
            return map;
        }
        for (HrDuty d : hrDutyDao.findByIds(ids)) {
            map.put(d.getId(), d);
        }
        return map;
    }

    @Override
    public List<HrDuty> getDutyList(DataQuery query) {
        return hrDutyDao.queryData(query.setCount(false)).getData(HrDuty.class);
    }

    @Override
    public DataResult searchDuty(DataQuery query) {
        //列表带出职等名称并按职等高低排序（见 HrDutyDao.searchList）
        return hrDutyDao.searchList(query);
    }

    @Override
    public int getDutyNum(DataQuery query) {
        return hrDutyDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrDutyDao.countData(query);
    }
}
