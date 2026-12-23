package org.farm2.hr.service;

import org.farm2.hr.domain.HrJobSeries;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 岗位序列
 *
 * @author farm2-hr
 */
public interface HrJobSeriesServiceInter {

    public HrJobSeries insertSeriesEntity(HrJobSeries entity);

    public HrJobSeries editSeriesEntity(HrJobSeries entity);

    /** 逻辑删除（STATE='9'），带引用保护 */
    public void delSeries(String id);

    public HrJobSeries getSeriesById(String id);

    public List<HrJobSeries> getSeriesList(DataQuery query);

    public DataResult searchSeries(DataQuery query);

    public int getSeriesNum(DataQuery query);

    public int getNum(DataQuery query);
}
