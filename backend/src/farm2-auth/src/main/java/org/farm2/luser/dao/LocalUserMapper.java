package org.farm2.luser.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.luser.domain.LocalUser;

import java.util.List;
import java.util.Map;

@Mapper
public interface LocalUserMapper extends SuperMapper<LocalUser> {
    @Select("SELECT * FROM ${tableName} WHERE loginname = #{loginname}")
    LocalUser findByLoginname(@Param("tableName") String tableName, @Param("loginname") String loginname);

    /** 按登录名取行锁（FOR UPDATE；档案多写者并发串行化点） */
    @Select("SELECT * FROM ${tableName} WHERE loginname = #{loginname} FOR UPDATE")
    LocalUser lockByLoginname(@Param("tableName") String tableName, @Param("loginname") String loginname);

    /**
     * 按机构分组统计可用用户数（仅 STATE=1；停用/禁用/删除均不计入机构人数）
     *
     * @return 行含 ORGID、CNT 两列
     */
    @Select("SELECT ORGID, COUNT(*) AS CNT FROM ${tableName} WHERE STATE = '1' GROUP BY ORGID")
    List<Map<String, Object>> countUsersGroupByOrg(@Param("tableName") String tableName);

    /**
     * 员工名册全集登录名：排除逻辑删除（STATE='9'）与接口账号（TYPE='9'）。
     * HR 员工管理"未入职"分类的差集全集使用，不做分页（结果集为登录名字符串，千人级内存无压力）。
     */
    @Select("SELECT LOGINNAME FROM ${tableName} WHERE STATE != '9' AND TYPE != '9'")
    List<String> findActiveLoginnames(@Param("tableName") String tableName);

    /**
     * 管理员账号登录名集合（TYPE='3'，排除逻辑删除 STATE='9'）。
     * HR 门户"未入职"节点差集使用：管理员不纳入员工生命周期计数；不排 STATE='0'/'8'，
     * 与 {@link #findActiveLoginnames} 的全集口径对称，保证差集不漏不重。
     */
    @Select("SELECT LOGINNAME FROM ${tableName} WHERE STATE != '9' AND TYPE = '3'")
    List<String> findAdminLoginnames(@Param("tableName") String tableName);

    /**
     * 全部登录名（含已删除/接口账号）——员工导入预检专用：
     * 与写入查重 isExist 同口径（后者 SQL 匹配全部行且 utf8_general_ci 不区分大小写），
     * 防止"已删除用户占用登录名"在预检被判新建、写入时才失败。
     */
    @Select("SELECT LOGINNAME FROM ${tableName}")
    List<String> findAllLoginnames(@Param("tableName") String tableName);
}