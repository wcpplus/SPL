package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrJobSeriesDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrJobSeries;
import org.farm2.hr.service.HrJobSeriesServiceInter;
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
 * 岗位序列
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrJobSeriesServiceImpl implements HrJobSeriesServiceInter {

    @Autowired
    private HrJobSeriesDao hrJobSeriesDao;
    @Autowired
    private HrJobLevelDao hrJobLevelDao;
    @Autowired
    private HrPositionDao hrPositionDao;

    @Transactional
    @Override
    public HrJobSeries insertSeriesEntity(HrJobSeries entity) {
        // initInsertBean 会把空 sortcode 兜底为1，需提前记录用户是否真正指定了排序位
        Integer userSortcode = entity.getSortcode();
        checkCodeUnique(null, entity.getCode());
        if (StringUtils.isBlank(entity.getState())) {
            entity.setState("1");
        }
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrJobSeriesDao.insert(entity);
        // 全局作用域按指定位插入/追加末尾并全员连续重排，避免 SORTCODE 重号（断号/重号顺带自愈）
        int sort = (userSortcode != null && userSortcode >= 1)
                ? userSortcode : hrJobSeriesDao.findActive().size();
        entity.setSortcode(doSort(entity.getId(), sort));
        return entity;
    }

    @Transactional
    @Override
    public HrJobSeries editSeriesEntity(HrJobSeries entity) {
        HrJobSeries save = getSeriesById(entity.getId());
        FarmExceptionUtils.throwNullEx(save, I18n.msg("岗位序列不存在:?", entity.getId()));
        // 排序变化需在白名单复制前记录（决定更新后是否重排）
        boolean needResort = !Objects.equals(save.getSortcode(), entity.getSortcode());
        checkCodeUnique(entity.getId(), entity.getCode());
        // 白名单复制
        save.setName(entity.getName());
        save.setCode(entity.getCode());
        save.setSortcode(entity.getSortcode());
        save.setState(entity.getState());
        save.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobSeriesDao.update(save);
        // 全局作用域排序位变化：全员重排，避免 SORTCODE 重号
        if (needResort && entity.getSortcode() != null) {
            save.setSortcode(doSort(save.getId(), entity.getSortcode()));
        }
        return save;
    }

    @Transactional
    @Override
    public void delSeries(String id) {
        HrJobSeries save = getSeriesById(id);
        FarmExceptionUtils.throwNullEx(save, I18n.msg("岗位序列不存在:?", id));
        // 引用保护（规则 9）：被职级/岗位引用（STATE='1'）禁止删除
        if (hrJobLevelDao.countData(refQuery("SERIESID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该序列已被职级引用，不能删除:?", save.getName()));
        }
        if (hrPositionDao.countData(refQuery("SERIESID", id)) > 0) {
            throw new RuntimeException(I18n.msg("该序列已被岗位引用，不能删除:?", save.getName()));
        }
        // 逻辑删除，不物理删
        save.setState("9");
        FarmDbFields.initUpdateBean(save, FarmUserContextLoader.getCurrentUser());
        hrJobSeriesDao.update(save);
    }

    /** 构造"有效记录引用某字段值"的查询 */
    static DataQuery refQuery(String field, String value) {
        return DataQuery.getInstance()
                .addRule(new DBRule(field, value, "="))
                .addRule(new DBRule("STATE", "1", "="));
    }

    /** CODE 全局唯一（STATE IN ('0','1') 参与校验，STATE='9' 可复用，规则 3.8） */
    private void checkCodeUnique(String excludeId, String code) {
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("CODE", code, "="))
                .addRule(new DBRule("STATE", "9", "<>"));
        if (StringUtils.isNotBlank(excludeId)) {
            query.addRule(new DBRule("ID", excludeId, "<>"));
        }
        if (hrJobSeriesDao.countData(query) > 0) {
            throw new RuntimeException(I18n.msg("序列编码已存在:?", code));
        }
    }

    /**
     * 全局作用域重排：把目标序列移到 sort 指定位置（1 起），全部 SORTCODE 从 1 连续重编号。
     * 重排走统一工具 FarmSortUtils，序列无分组，作用域为全表。
     *
     * @return 目标序列重排后的 SORTCODE
     */
    private int doSort(String id, Integer sort) {
        if (StringUtils.isBlank(id) || sort == null) {
            throw new RuntimeException("参数不能为空");
        }
        List<HrJobSeries> nodes = hrJobSeriesDao.findActive();
        if (nodes.stream().noneMatch(node -> id.equals(node.getId()))) {
            throw new RuntimeException(I18n.msg("岗位序列不存在:?", id));
        }
        return FarmSortUtils.doSort(nodes, id, sort, HrJobSeries::getId, HrJobSeries::getSortcode,
                HrJobSeries::setSortcode, hrJobSeriesDao::update);
    }

    @Override
    public HrJobSeries getSeriesById(String id) {
        return hrJobSeriesDao.findById(id);
    }

    @Override
    public List<HrJobSeries> getSeriesList(DataQuery query) {
        return hrJobSeriesDao.queryData(query.setCount(false)).getData(HrJobSeries.class);
    }

    @Override
    public DataResult searchSeries(DataQuery query) {
        return hrJobSeriesDao.queryData(query);
    }

    @Override
    public int getSeriesNum(DataQuery query) {
        return hrJobSeriesDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrJobSeriesDao.countData(query);
    }
}
