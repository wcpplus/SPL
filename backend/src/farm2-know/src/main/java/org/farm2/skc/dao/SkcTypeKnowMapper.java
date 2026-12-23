package org.farm2.skc.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.base.db.SuperMapper;
import org.farm2.skc.domain.SkcKnowType;

import java.util.List;
import java.util.Map;

/**知识分类
 * @author cbtg自动生成  2025-4-1 16:11:08
 */
@Mapper
public interface SkcTypeKnowMapper extends SuperMapper<SkcKnowType> {

    @Select("SELECT B.ID FROM SKC_KNOW_TYPE A LEFT JOIN SKC_KNOW B ON A.KNOWID=B.ID  WHERE B.STATE='1' AND A.TYPEID = #{typeid} ")
    public List<String> getKnowidsByType(String typeid);

    /**
     * 统计分类下知识"实际使用"的标签（标签云数据源）。
     * <p>
     * 与分类绑定标签（SKC_TYPE_TAG）无关：这里聚合的是 SKC_KNOW_TAG 中该分类知识真实挂着的标签。
     * 口径与 {@link #getKnowidsByType} 一致——仅当前分类直接知识（KT.TYPEID 精确匹配）、
     * 仅有效知识（B.STATE='1'），不含子分类。
     * <p>
     * 全部使用 ANSI SQL 标准语法（JOIN ON / GROUP BY / COUNT(DISTINCT) / 聚合函数包裹非分组列），
     * 不含任何数据库方言，迁移 PostgreSQL/Oracle/达梦/金仓均可直接执行；
     * Top-N 截断放在 Java 侧，SQL 不写 LIMIT。
     * <p>
     * 注意：返回 Map 的 key 大小写随数据库而不同（MySQL 按别名原样、Oracle/达梦大写、PostgreSQL 小写），
     * 消费端需大小写不敏感读取。
     *
     * @param typeid 分类id
     * @return 每行含 TAGKEY/TITLE/TYPE/NUM（标签key、显示名、标签类型、该标签下知识数），按数量降序
     */
    @Select("SELECT T.TAGKEY AS TAGKEY, " +
            "       MAX(T.TITLE) AS TITLE, " +
            "       MAX(T.TYPE)  AS TYPE, " +
            "       COUNT(DISTINCT T.KNOWID) AS NUM " +
            "FROM SKC_KNOW_TAG T " +
            "INNER JOIN SKC_KNOW_TYPE KT ON KT.KNOWID = T.KNOWID AND KT.TYPEID = #{typeid} " +
            "INNER JOIN SKC_KNOW B ON B.ID = T.KNOWID AND B.STATE = '1' " +
            "GROUP BY T.TAGKEY " +
            "ORDER BY NUM DESC")
    List<Map<String, Object>> getKnowTagsByType(@Param("typeid") String typeid);
}