package org.farm2.luser.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.luser.domain.LocalContacts;

import java.util.List;

/**
 * FARM2_LOCAL_CONTACTS 表 MyBatis Mapper
 *
 * @author SPL
 */
@Mapper
public interface LocalContactsMapper extends SuperMapper<LocalContacts> {

    /** 按登录名查全部有效联系方式：首选在前，同档按创建时间升序 */
    @Select("SELECT * FROM ${tableName} WHERE LOGINNAME = #{loginname} AND STATE = '1' "
            + "ORDER BY ISPRIMARY DESC, CTIME ASC, ID ASC")
    List<LocalContacts> findActiveByLoginname(@Param("tableName") String tableName,
                                              @Param("loginname") String loginname);

    /** 同登录名同类型同值的有效行（excludeId 编辑场景排除自身），应用层去重用 */
    @Select("SELECT * FROM ${tableName} WHERE LOGINNAME = #{loginname} AND MODEL = #{model} "
            + "AND CONTACT = #{contact} AND STATE = '1' AND ID <> #{excludeId} LIMIT 1")
    LocalContacts findDup(@Param("tableName") String tableName,
                          @Param("loginname") String loginname,
                          @Param("model") String model,
                          @Param("contact") String contact,
                          @Param("excludeId") String excludeId);

    /** 同组其他首选行降格（ISPRIMARY 1→0） */
    @Update("UPDATE ${tableName} SET ISPRIMARY = '0' WHERE LOGINNAME = #{loginname} "
            + "AND MODEL = #{model} AND ISPRIMARY = '1' AND ID <> #{excludeId}")
    int demotePrimary(@Param("tableName") String tableName,
                      @Param("loginname") String loginname,
                      @Param("model") String model,
                      @Param("excludeId") String excludeId);

    /** 按来源键查有效行（流程动作幂等锚；同实例可一次写多行） */
    @Select("SELECT * FROM ${tableName} WHERE SRCKEY = #{srckey} AND STATE = '1'")
    List<LocalContacts> findBySrckey(@Param("tableName") String tableName,
                                     @Param("srckey") String srckey);

    /** 账号逻辑删除改名时，联系方式归属跟随改名（含全部状态行），防同名新账号附身、保物理级联可清理 */
    @Update("UPDATE ${tableName} SET LOGINNAME = #{newLoginname} WHERE LOGINNAME = #{oldLoginname}")
    int reassignLoginname(@Param("tableName") String tableName,
                          @Param("oldLoginname") String oldLoginname,
                          @Param("newLoginname") String newLoginname);
}
