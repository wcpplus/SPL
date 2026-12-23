package org.farm2.luser.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.luser.domain.LocalOuter;

import java.util.List;

/**
 * FARM2_LOCAL_OUTER 表 MyBatis Mapper
 * <p>
 * v0.0.6 归位：由 {@code org.farm2.external.dao} 迁至 {@code org.farm2.luser.dao}。
 *
 * @author wecom-integration 2026-08-29
 */
@Mapper
public interface LocalOuterMapper extends SuperMapper<LocalOuter> {

    /**
     * 按 (渠道, 外部用户ID) 查唯一记录
     * <p>
     * 同步时用于判断"该外部账号是否已同步到 SKC"，避免重复插入。
     * 应用层应在调用前保证 {@code source} / {@code exuserid} 非空。
     */
    @Select("SELECT * FROM ${tableName} WHERE SOURCE = #{source} AND EXUSERID = #{exuserid}")
    LocalOuter findBySourceAndExuserid(@Param("tableName") String tableName, @Param("source") String source, @Param("exuserid") String exuserid);

    /**
     * 按本地登录名查该账号绑定的所有外部映射
     * <p>
     * 用于"我的已绑渠道"列表查询（v0.4.1 N-3 外部用户菜单）。
     */
    @Select("SELECT * FROM ${tableName} WHERE LOGINNAME = #{loginname}")
    List<LocalOuter> findByLoginname(@Param("tableName") String tableName, @Param("loginname") String loginname);

    /**
     * v0.4.3：查某渠道下所有 STATE='1'（正常）的记录
     * <p>
     * 批量同步结束后的"失效标记"用：与本次拉到的活跃 exuserid 集合做差集，差集置 STATE='9'。
     */
    @Select("SELECT * FROM ${tableName} WHERE SOURCE = #{source} AND STATE = '1'")
    List<LocalOuter> findActiveBySource(@Param("tableName") String tableName, @Param("source") String source);

    /**
     * v0.4.3：解绑——把 LOGINNAME 置 NULL
     * <p>
     * 必须专用 SQL：平台通用 update（{@code DataSQLBuilder#getUpdateSql}）跳过 null 字段，
     * {@code outer.setLoginname(null) + update} 清不掉绑定关系。
     */
    @Update("UPDATE ${tableName} SET LOGINNAME = NULL, ETIME = #{etime}, EUSERKEY = #{euserkey} WHERE ID = #{id}")
    int clearLoginname(@Param("tableName") String tableName, @Param("id") String id,
                       @Param("etime") String etime, @Param("euserkey") String euserkey);

    /**
     * v0.0.6：查某渠道下所有记录（不限状态）
     * <p>
     * 全量比对用：远端已无的账号要软删，必须把历史状态一并纳入差集。
     *
     * @param tableName 表名
     * @param source    渠道
     * @return 记录列表
     */
    @Select("SELECT * FROM ${tableName} WHERE SOURCE = #{source}")
    List<LocalOuter> findBySource(@Param("tableName") String tableName, @Param("source") String source);

    /**
     * v0.0.6：批量软删（离职/远端已无）——把 STATE 置 '0'
     * <p>
     * 全量比对场景下"本地有、远端无"要批量软删，逐条 update 成本高，故走批量 SQL。
     *
     * @param tableName 表名
     * @param ids       待软删主键集合
     * @param etime     更新时间（yyyyMMddHHmmss）
     * @param euserkey  操作人 loginname（审计）
     * @return 影响行数
     */
    @Update("<script>UPDATE ${tableName} SET STATE = '0', ETIME = #{etime}, EUSERKEY = #{euserkey} "
            + "WHERE ID IN <foreach item='id' collection='ids' open='(' separator=',' close=')'>#{id}</foreach></script>")
    int disableByIds(@Param("tableName") String tableName,
                     @Param("ids") List<String> ids, @Param("etime") String etime,
                     @Param("euserkey") String euserkey);
}