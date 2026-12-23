package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.EventLog;

/**事件日志
 * @author cbtg自动生成  2025-1-8 22:28:50
 */
@Mapper
public interface EventLogMapper extends SuperMapper<EventLog> {

    /**
     * 分片删除：按 CTIME 索引顺序删一批，避免大表单语句删除造成长事务
     *
     * @param tableName 表名（仅内部常量传入）
     * @param ctime     删除上界 yyyyMMddHHmmss
     * @param limit     每批行数
     * @return 本批删除行数
     */
    @Delete("DELETE FROM ${tableName} WHERE CTIME < #{ctime} ORDER BY CTIME LIMIT #{limit}")
    int deleteBatch(@Param("tableName") String tableName, @Param("ctime") String ctime,
                    @Param("limit") int limit);
}