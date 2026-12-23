package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowRuntimeVariable;

import java.util.List;

/**
 * FlowRuntimeVariable
 *
 * @author SPL
 */
@Mapper
public interface FlowVariableMapper extends SuperMapper<FlowRuntimeVariable> {

    /**
     * 批量 upsert：按唯一键 (INSTANCEID,VKEY) 存在则覆盖值/类型并复活，否则插入。
     */
    @Insert("<script>"
            + "INSERT INTO ${tableName} "
            + "(ID, CTIME, ETIME, CUSERKEY, EUSERKEY, STATE, NOTE, INSTANCEID, VKEY, VTYPE, VVALUE) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.id}, #{it.ctime}, #{it.etime}, #{it.cuserkey}, #{it.euserkey}, "
            + "#{it.state}, #{it.note}, #{it.instanceid}, #{it.vkey}, #{it.vtype}, #{it.vvalue})"
            + "</foreach>"
            + " ON DUPLICATE KEY UPDATE "
            + "VTYPE=VALUES(VTYPE), VVALUE=VALUES(VVALUE), STATE='1', "
            + "ETIME=VALUES(ETIME), EUSERKEY=VALUES(EUSERKEY)"
            + "</script>")
    int upsertBatch(@Param("tableName") String tableName,
                    @Param("list") List<FlowRuntimeVariable> list);
}
