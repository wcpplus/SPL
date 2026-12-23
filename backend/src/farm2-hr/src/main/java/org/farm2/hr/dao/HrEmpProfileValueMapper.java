package org.farm2.hr.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.hr.domain.HrEmpProfileValue;

import java.util.List;

/**
 * 员工档案值
 *
 * @author SPL
 */
@Mapper
public interface HrEmpProfileValueMapper extends SuperMapper<HrEmpProfileValue> {

    /**
     * 整表保存：用户全部有效值行一次置为失效（STATE='9'）
     */
    @Update("UPDATE ${tableName} SET STATE='9', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE USERKEY=#{userkey} AND STATE='1'")
    int invalidateByUserkey(@Param("tableName") String tableName,
                            @Param("userkey") String userkey,
                            @Param("etime") String etime,
                            @Param("euserkey") String euserkey);

    /**
     * 字段级失效：仅把指定字段的有效值行置 9（merge 写入用；未涉及字段不动）。
     */
    @Update("<script>UPDATE ${tableName} SET STATE='9', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE USERKEY=#{userkey} AND STATE='1' AND FIELDKEY IN "
            + "<foreach collection='fieldkeys' item='fk' open='(' separator=',' close=')'>#{fk}</foreach>"
            + "</script>")
    int invalidateByUserkeyAndFieldkeys(@Param("tableName") String tableName,
                                        @Param("userkey") String userkey,
                                        @Param("fieldkeys") List<String> fieldkeys,
                                        @Param("etime") String etime,
                                        @Param("euserkey") String euserkey);

    /**
     * 员工管理动态列 pivot（v0.14.1）：一批员工 × 一批档案字段的有效值行，走 (USERKEY,STATE) 索引。
     * 行键 USERKEY/FIELDKEY/SEQ/VALUE（大写）。
     */
    @org.apache.ibatis.annotations.Select("<script>"
            + "SELECT USERKEY, FIELDKEY, SEQ, VALUE FROM ${tableName} WHERE STATE='1' "
            + "AND USERKEY IN <foreach collection='userkeys' item='uk' open='(' separator=',' close=')'>#{uk}</foreach> "
            + "AND FIELDKEY IN <foreach collection='fieldkeys' item='fk' open='(' separator=',' close=')'>#{fk}</foreach> "
            + "ORDER BY USERKEY, FIELDKEY, SEQ"
            + "</script>")
    List<java.util.Map<String, Object>> findActiveByUserkeysAndFieldkeys(@Param("tableName") String tableName,
                                                                         @Param("userkeys") List<String> userkeys,
                                                                         @Param("fieldkeys") List<String> fieldkeys);

    /**
     * 档案维度统计（性别/学历分布）：字段全部有效 (USERKEY,VALUE) 行（按 USERKEY,SEQ 排序），
     * 调用方按在职集合过滤并每用户取首行计数。走 (FIELDKEY,STATE) 索引。
     */
    @org.apache.ibatis.annotations.Select("SELECT USERKEY, VALUE FROM ${tableName} "
            + "WHERE STATE='1' AND FIELDKEY=#{fieldkey} ORDER BY USERKEY, SEQ")
    List<java.util.Map<String, Object>> findActiveValuesByFieldkey(@Param("tableName") String tableName,
                                                                   @Param("fieldkey") String fieldkey);

    /**
     * 动态筛选：文本字段模糊命中（CONCAT 参数化绑定，无注入面）的员工集合，走 (FIELDKEY,STATE) 索引。
     */
    @org.apache.ibatis.annotations.Select("SELECT DISTINCT USERKEY FROM ${tableName} "
            + "WHERE STATE='1' AND FIELDKEY=#{fieldkey} AND VALUE LIKE CONCAT('%', #{likeVal}, '%')")
    List<String> findUserKeysByProfileText(@Param("tableName") String tableName,
                                           @Param("fieldkey") String fieldkey,
                                           @Param("likeVal") String likeVal);

    /**
     * 动态筛选：字段值命中给定集合任一（字典/选项多选、机构等值）的员工集合。
     * 多选字段同 FIELDKEY 多行 SEQ，IN 即"任一命中"语义。
     */
    @org.apache.ibatis.annotations.Select("<script>"
            + "SELECT DISTINCT USERKEY FROM ${tableName} WHERE STATE='1' AND FIELDKEY=#{fieldkey} "
            + "AND VALUE IN <foreach collection='values' item='v' open='(' separator=',' close=')'>#{v}</foreach>"
            + "</script>")
    List<String> findUserKeysByProfileValues(@Param("tableName") String tableName,
                                             @Param("fieldkey") String fieldkey,
                                             @Param("values") List<String> values);

    /**
     * 动态筛选：字段值区间（数字/日期 yyyyMMdd 均为字符串比较）的员工集合；
     * from/to 任一端可为空（该端不比较），两端皆空由 Dao 层短路不发 SQL。
     */
    @org.apache.ibatis.annotations.Select("<script>"
            + "SELECT DISTINCT USERKEY FROM ${tableName} WHERE STATE='1' AND FIELDKEY=#{fieldkey} "
            + "<if test='from != null'>AND VALUE &gt;= #{from}</if> "
            + "<if test='to != null'>AND VALUE &lt;= #{to}</if>"
            + "</script>")
    List<String> findUserKeysByProfileRange(@Param("tableName") String tableName,
                                            @Param("fieldkey") String fieldkey,
                                            @Param("from") String from,
                                            @Param("to") String to);
}
