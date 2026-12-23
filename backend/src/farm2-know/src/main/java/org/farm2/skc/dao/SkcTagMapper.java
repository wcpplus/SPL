package org.farm2.skc.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.skc.domain.SkcTag;

/**系统标签 
 * @author cbtg自动生成  2025-2-11 15:32:01 
 */
@Mapper
public interface SkcTagMapper extends SuperMapper<SkcTag> {
    @Select("SELECT * FROM ${tableName} WHERE TAGKEY = #{tagkey}")
    SkcTag findByKey(@Param("tableName") String tableName, @Param("tagkey") String tagkey);
}