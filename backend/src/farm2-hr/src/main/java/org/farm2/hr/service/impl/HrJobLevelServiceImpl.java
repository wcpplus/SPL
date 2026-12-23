package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrJobSeriesDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrJobLevel;
import org.farm2.hr.service.HrJobLevelServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 职级
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrJobLevelServiceImpl implements HrJobLevelServiceInter {

    @Autowired
    private HrJobLevelDao hrJobLevelDao;
    @Autowired
    private HrJobSeriesDao hrJobSeriesDao;
    @Autowired
    private HrJobGradeDao hrJobGradeDao;
    @Autowired
    private HrPositionDao hrPositionDao;

    @Transactional
    @Override
    public HrJobLevel insertLevelEntity(HrJobLevel entity) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode();
        checkCodeUnique(null, entity.getCode());
        checkRefs(entity);
        if (StringUtils.isBlank(entity.getState())) {
            entity.setState("1");
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrJobLevelDao.insert(entity);
        // 同序列内按指定位插入/追加末尾并全员连续重排，避免 SORTCODE 重号（断号/重号顺带自愈）
        int sort = (userSortcode != null && userSortcode >= 1)
                ? userSortcode : hrJobLevelDao.findBySeriesId(entity.getSeriesid()).size();
        entity.setSortcode(doSort(entity.getId(), entity.getSeriesid(), sort));
        return entity;
    }

    @Transactional
    @Override
    public HrJobLevel editLevelEntity(HrJobLevel entity) {
        HrJobLevel save = getLevelById(entity.getId());
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职级不存在:?", entity.getId()));
        // 排序变化/序列变化需在白名单复制前记录（决定更新后是否重排及旧序列是否收编）
        String oldSeriesid = save.getSeriesid();
        boolean needResort = !Objects.equals(save.getSortcode(), entity.getSortcode());
        boolean seriesChanged = !Objects.equals(oldSeriesid, entity.getSeriesid());
        checkCodeUnique(entity.getId(), entity.getCode());
        checkRefs(entity);
        // 白名单复制
        save.setName(entity.getName());
        save.setCode(entity.getCode());
        save.setSeriesid(entity.getSeriesid());
        save.setGradeid(entity.getGradeid());
        save.setSortcode(entity.getSortcode());
        save.setState(entity.getState());
        save.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobLevelDao.update(save);
        if (seriesChanged) {
            // 调出旧序列：旧序列剩余职级收编断号；新序列按指定位插入（未指定则追加末尾）
            renumberGroup(oldSeriesid);
            Integer targetSort = entity.getSortcode();
            int sort = (targetSort != null && targetSort >= 1)
                    ? targetSort : hrJobLevelDao.findBySeriesId(save.getSeriesid()).size();
            save.setSortcode(doSort(save.getId(), save.getSeriesid(), sort));
        } else if (needResort && entity.getSortcode() != null) {
            // 同序列排序位变化：同组重排，避免 SORTCODE 重号
            save.setSortcode(doSort(save.getId(), oldSeriesid, entity.getSortcode()));
        }
        return save;
    }

    @Transactional
    @Override
    public void delLevel(String id) {
        HrJobLevel save = getLevelById(id);
        FarmExceptionUtils.throwNullEx(save, I18n.msg("职级不存在:?", id));
        // 引用保护（规则 9）：被岗位引用（STATE='1'）禁止删除
        if (hrPositionDao.countData(HrJobSeriesServiceImpl.refQuery("LEVELID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该职级已被岗位引用，不能删除:?", save.getName()));
        }
        // 逻辑删除，不物理删
        save.setState("9");
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobLevelDao.update(save);
    }

    /** 校验序列/职等引用存在（NONE 放行） */
    private void checkRefs(HrJobLevel entity) {
        if (!"NONE".equals(entity.getSeriesid())) {
            FarmExceptionUtils.throwNullEx(hrJobSeriesDao.findById(entity.getSeriesid()),
                    I18n.msg("所属岗位序列不存在:?", entity.getSeriesid()));
        }
        if (!"NONE".equals(entity.getGradeid())) {
            FarmExceptionUtils.throwNullEx(hrJobGradeDao.findById(entity.getGradeid()),
                    I18n.msg("对应职等不存在:?", entity.getGradeid()));
        }
    }

    /** CODE 全局唯一（STATE IN ('0','1') 参与校验，STATE='9' 可复用，规则 3.8） */
    private void checkCodeUnique(String excludeId, String code) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrJobLevelDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("职级编码已存在:?", code));
        }
    }

    /**
     * 排序作用域内重排：把目标职级移到 sort 指定位置（1 起），同序列 SORTCODE 从 1 连续重编号。
     * 重排走统一工具 FarmSortUtils，作用域=SERIESID 同序列。
     *
     * @return 目标职级重排后的 SORTCODE
     */
    private int doSort(String id, String seriesId, Integer sort) {
        if (StringUtils.isBlank(id) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        String groupId = StringUtils.isBlank(seriesId) ? "NONE" : seriesId;
        List<HrJobLevel> siblings = hrJobLevelDao.findBySeriesId(groupId);
        if (siblings.stream().noneMatch(node -> id.equals(node.getId()))) {
            throw new RuntimeException(I18n.msg("职级不存在:?", id));
        }
        return FarmSortUtils.doSort(siblings, id, sort, HrJobLevel::getId, HrJobLevel::getSortcode,
                HrJobLevel::setSortcode, hrJobLevelDao::update);
    }

    /**
     * 同序列职级按当前顺序从 1 连续重编号（职级调出序列后收编断号用）
     */
    private void renumberGroup(String seriesId) {
        String groupId = StringUtils.isBlank(seriesId) ? "NONE" : seriesId;
        FarmSortUtils.renumber(hrJobLevelDao.findBySeriesId(groupId), HrJobLevel::getSortcode,
                HrJobLevel::setSortcode, hrJobLevelDao::update);
    }

    @Override
    public HrJobLevel getLevelById(String id) {
        return hrJobLevelDao.findById(id);
    }

    @Override
    public List<HrJobLevel> getLevelList(DataQuery query) {
        return hrJobLevelDao.queryData(query.setCount(false)).getData(HrJobLevel.class);
    }

    @Override
    public DataResult searchLevel(DataQuery query) {
        return hrJobLevelDao.queryData(query);
    }

    @Override
    public int getLevelNum(DataQuery query) {
        return hrJobLevelDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrJobLevelDao.countData(query);
    }
}
