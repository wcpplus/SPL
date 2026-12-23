package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrPositionRole;

/**
 * 岗位默认角色映射
 *
 * @author farm2-hr
 */
@Mapper
public interface HrPositionRoleMapper extends SuperMapper<HrPositionRole> {}
