package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrJobGrade;

/**
 * 职等
 *
 * @author farm2-hr
 */
@Mapper
public interface HrJobGradeMapper extends SuperMapper<HrJobGrade> {}
