package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowDefine;

/**
 * 流程定义
 *
 * @author SPL
 */
@Mapper
public interface FlowDefineMapper extends SuperMapper<FlowDefine> {

    /** 显式清空图标：通用 update 跳过 null 字段，无法把列置为 NULL */
    @Update("UPDATE ${tableName} SET ICON = NULL WHERE ID = #{id}")
    int clearIcon(@Param("tableName") String tableName, @Param("id") String id);

    /** 显式清空门户系统流程类型（同 ICON，清除需专用语句） */
    @Update("UPDATE ${tableName} SET PORTALTYPES = NULL WHERE ID = #{id}")
    int clearPortalTypes(@Param("tableName") String tableName, @Param("id") String id);

    /**
     * 引用了指定业务分组（PORTALTYPES 逗号串 FIND_IN_SET 命中）的定义数——业务分组删除保护用；
     * 必须 FIND_IN_SET：LIKE 子串会误配（onboard vs onboard2）。停用定义也算引用（标签仍在）。
     */
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM ${tableName} "
            + "WHERE FIND_IN_SET(#{typekey}, IFNULL(PORTALTYPES,''))")
    int countByPortaltypeKey(@Param("tableName") String tableName, @Param("typekey") String typekey);

    /** 同 countByPortaltypeKey，追加定义状态过滤（模板包安装检测=启用定义口径） */
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM ${tableName} "
            + "WHERE STATE=#{state} AND FIND_IN_SET(#{typekey}, IFNULL(PORTALTYPES,''))")
    int countByPortaltypeKeyAndState(@Param("tableName") String tableName,
                                     @Param("typekey") String typekey, @Param("state") String state);
}
