package org.farm2.hr.service;

import org.farm2.hr.domain.HrJobLevel;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 职级
 *
 * @author farm2-hr
 */
public interface HrJobLevelServiceInter {

    public HrJobLevel insertLevelEntity(HrJobLevel entity);

    public HrJobLevel editLevelEntity(HrJobLevel entity);

    /** 逻辑删除（STATE='9'），带引用保护 */
    public void delLevel(String id);

    public HrJobLevel getLevelById(String id);

    public List<HrJobLevel> getLevelList(DataQuery query);

    public DataResult searchLevel(DataQuery query);

    public int getLevelNum(DataQuery query);

    public int getNum(DataQuery query);
}
