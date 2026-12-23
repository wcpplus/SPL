package org.farm2.hr.service;

import org.farm2.hr.domain.HrJobGrade;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

/**
 * 职等
 *
 * @author farm2-hr
 */
public interface HrJobGradeServiceInter {

    public HrJobGrade insertGradeEntity(HrJobGrade entity);

    public HrJobGrade editGradeEntity(HrJobGrade entity);

    /** 逻辑删除（STATE='9'），带引用保护 */
    public void delGrade(String id);

    public HrJobGrade getGradeById(String id);

    public List<HrJobGrade> getGradeList(DataQuery query);

    public DataResult searchGrade(DataQuery query);

    public int getGradeNum(DataQuery query);

    public int getNum(DataQuery query);
}
