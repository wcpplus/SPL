package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrEmpManager;

import java.util.List;

/**
 * 员工汇报关系
 *
 * @author farm2-hr
 */
@Mapper
public interface HrEmpManagerMapper extends SuperMapper<HrEmpManager> {

    /**
     * 下链单跳（P6-1 人才盘点圈人，TR-35）：查某主管的现行直接下属登录名。
     * 有效线条件 STATE='1' AND ENDDATE='NONE'；RELTYPE 不过滤——自动线(1)/手工线(2)都纳入。
     * 索引 idx_hr_emp_manager_managerkey(MANAGERKEY,STATE) 支撑；全层级由服务层 Java BFS 逐层展开。
     */
    @Select("SELECT USERKEY FROM HR_EMP_MANAGER "
            + "WHERE MANAGERKEY = #{managerKey} AND STATE = '1' AND ENDDATE = 'NONE'")
    List<String> findDirectSubordinateKeys(@Param("managerKey") String managerKey);
}
