package org.farm2.skc.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.skc.domain.SkcKnow;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**知识 
 * @author cbtg自动生成  2025-2-4 12:13:51 
 */
@Mapper
public interface SkcKnowMapper extends SuperMapper<SkcKnow> {
    @Select("SELECT ID FROM SKC_KNOW WHERE STATE='1' ORDER BY ETIME DESC LIMIT #{num}")
    List<String> getNewKnowIds(@Param("num") int num);


    /**
     * 统计指定用户集合的知识数量
     * 返回结果：List<Map>, 每个 Map 包含 "CUSERKEY" 和 "cnt"
     *
     * @param userIds 用户ID集合 (对应 CUSERKEY)
     * @return 统计结果列表
     */
    @Select("<script>" +
            "SELECT CUSERKEY, COUNT(1) AS cnt " +
            "FROM SKC_KNOW " +
            "WHERE STATE IN ('1', '3') " + // 只统计开放和归档
            "<if test='userIds != null and userIds.size() > 0'>" +
            "  AND CUSERKEY IN " +
            "  <foreach item='uid' collection='userIds' open='(' separator=',' close=')'>" +
            "    #{uid}" +
            "  </foreach>" +
            "</if>" +
            "<if test='startTime != null'>" +
            "  AND CTIME &gt;= #{startTime}" +
            "</if>" +
            "<if test='endTime != null'>" +
            "  AND CTIME &lt; #{endTime}" +
            "</if>" +
            "GROUP BY CUSERKEY" +
            "</script>")
    List<Map<String, Object>> getUsersKnowCount(@Param("userIds") Set<String> userIds,
                                                @Param("startTime") String startTime,
                                                @Param("endTime") String endTime);

    /**
     * 批量更新知识归属人。
     * <p>
     * 仅更新 CUSERKEY/CUSERNAME（必）+ ETIME；AUTHOR 仅在 {@code changeAuthor=true} 时改。
     * EUSERKEY/EUSERNAME/CTIME 等其他字段不变——保留"最后修改人"审计链。
     * <p>
     * 风格说明：参照本类 {@link #getUsersKnowCount} 的 {@code <script><foreach>} 模式，
     * 用注解式 SQL 不引入 XML mapper。{@code <if test='changeAuthor == true'>} 双重保护：
     * 业务层已强制 AUTHOR 仅在 changeAuthor=true 时传入非 null，但 SQL 层再做一次条件判断，
     * 避免误传导致 AUTHOR 被清空。
     * <p>
     * <b>过滤 STATE='9'（逻辑删除）</b>：批量改归属是行政操作，不应影响已逻辑删除的记录——
     * 一来这些知识可能很快被物理删除，二来列表 UI 通常用 STATE 过滤选不到它们，
     * 但 API 调用方可能错传。SQL 层直接排除是兜底。
     *
     * @param cuserkey     新 CUSERKEY（LOGINNAME）
     * @param cusername    新 CUSERNAME（按 LOGINNAME 反查 LocalUser.name 得到）
     * @param author       新 AUTHOR（changeAuthor=true 时生效；false 时此参数被忽略）
     * @param changeAuthor 是否同步改 AUTHOR
     * @param etime        当前时间（yyyyMMddHHmmss），更新到 ETIME 列
     * @param ids          知识 id 集合
     * @return 影响行数
     */
    @Update("<script>" +
            "UPDATE SKC_KNOW " +
            "SET CUSERKEY = #{cuserkey}, " +
            "    CUSERNAME = #{cusername}, " +
            "    ETIME = #{etime} " +
            "<if test='changeAuthor == true'>" +
            "    , AUTHOR = #{author} " +
            "</if>" +
            "WHERE ID IN " +
            "  <foreach collection='ids' item='id' open='(' separator=',' close=')'>" +
            "    #{id}" +
            "  </foreach>" +
            "  AND STATE != '9' " +
            "</script>")
    int updateOwnerBatch(@Param("cuserkey") String cuserkey,
                         @Param("cusername") String cusername,
                         @Param("author") String author,
                         @Param("changeAuthor") boolean changeAuthor,
                         @Param("etime") String etime,
                         @Param("ids") List<String> ids);
}