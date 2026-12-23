package org.farm2.skc.dao;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.SuperDao;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@Repository
public class SkcKnowDao extends SuperDao {
    @Autowired
    private SkcKnowMapper skcKnowMapper;
    private static String TABLE_NAME = "SKC_KNOW";
    private static String PRIMARY_KEY = "ID";


    public SkcKnow findById(String id) {
        return skcKnowMapper.findById(TABLE_NAME, id);
    }

    public List<SkcKnow> findAll() {
        return skcKnowMapper.findAll(TABLE_NAME);
    }

    public void insert(SkcKnow skcKnow) {
        insert(skcKnowMapper, skcKnow, TABLE_NAME, PRIMARY_KEY);
    }

    public void update(SkcKnow skcKnow) {
        update(skcKnowMapper, skcKnow, TABLE_NAME, PRIMARY_KEY);
    }


    public void deleteById(String id) {
        skcKnowMapper.deleteById(TABLE_NAME, id);
    }

    public void delete(List<QueryRule> rules) {
        skcKnowMapper.delete(TABLE_NAME, rules);
    }

    public DataResult queryData(DataQuery query) {
        return queryData(skcKnowMapper, query, generateSelectFields(SkcKnow.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A") + " LEFT JOIN SKC_KNOW_TYPE B on a.id=b.knowid");
    }

    public SkcKnow queryOne(List<QueryRule> rules) {
        return queryOne(skcKnowMapper, DataQuery.getInstance().addRules(rules), generateSelectFields(SkcKnow.class, "A").ignore("PASSWORD").getTitles(), addAlias(TABLE_NAME, "A"), SkcKnow.class);
    }

    /**
     * 批量更新知识归属人。
     * <p>
     * 包装 {@link SkcKnowMapper#updateOwnerBatch}，自动注入当前时间到 ETIME。
     * 调用方需保证业务校验已完成（LOGINNAME 存在、参数非空等）。
     *
     * @param ids           知识 id 集合
     * @param cuserkey      新 CUSERKEY（LOGINNAME）
     * @param cusername     新 CUSERNAME（已按 LOGINNAME 反查）
     * @param author        新 AUTHOR（changeAuthor=true 时必传；false 时传 null 也不会生效，因 SQL 层有 if 保护）
     * @param changeAuthor  是否同步改 AUTHOR
     * @return 影响行数
     */
    public int updateOwnerBatch(List<String> ids, String cuserkey, String cusername,
                                String author, boolean changeAuthor) {
        return skcKnowMapper.updateOwnerBatch(
                cuserkey, cusername, author, changeAuthor,
                FarmTimeTool.getTimeDate14(), ids);
    }

    public int countData(DataQuery query) {
        return countData(skcKnowMapper, query, addAlias(TABLE_NAME, "A"));
    }

    public int countData(List<QueryRule> rules) {
        DataQuery query = DataQuery.getInstance().addRules(rules);
        query.setSql(generateSelectFields(SkcKnow.class, "A").getTitles(), addAlias(TABLE_NAME, "A"));
        return countData(skcKnowMapper, query, addAlias(TABLE_NAME, "A"));
    }

    /**
     * 字段field上是否存在值value，id为id的记录除外（可以判断数据库中某个key是否存在的业务）
     *
     * @param excludeId 排除的id
     * @param fieldName
     * @param value
     * @return
     */
    public boolean isExist(String excludeId, String fieldName, String value) {
        if (StringUtils.isBlank(excludeId)) {
            excludeId = FarmUUID.getUUID32();
        }
        int n = skcKnowMapper.isExist(TABLE_NAME, excludeId, fieldName, value);
        return n > 0;
    }


    public List<SkcKnow> find(List<QueryRule> rules) {
        return skcKnowMapper.find(TABLE_NAME, rules);
    }

    public List<String> getNewKnowids(int num) {
        return skcKnowMapper.getNewKnowIds(num);
    }

    public Integer getMaxIntValue(String field) {
        return super.getMaxIntValue(skcKnowMapper, field, TABLE_NAME);
    }

    public Map<String, Integer> getUsersKnowCount(Set<String> loginnames, String startTime, String endTime) {
        // 1. 处理空值
        if (loginnames == null || loginnames.isEmpty()) {
            return new HashMap<>();
        }
        // 2. 过滤无效 ID (防止空字符串进入 SQL)
        Set<String> validIds = loginnames.stream()
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toSet());

        if (validIds.isEmpty()) {
            return new HashMap<>();
        }
        // 3. 调用 Mapper 执行统计 SQL
        List<Map<String, Object>> resultList = skcKnowMapper.getUsersKnowCount(validIds,  startTime,  endTime);
        // 4. 转换结果为 Map<String, Integer>
        Map<String, Integer> resultMap = new HashMap<>();
        for (Map<String, Object> row : resultList) {
            String userKey = (String) row.get("CUSERKEY");
            Object countObj = row.get("cnt");
            if (StringUtils.isNotBlank(userKey) && countObj != null) {
                // 数据库返回的 count 可能是 Long 或 BigDecimal，统一转为 int
                int count = ((Number) countObj).intValue();
                resultMap.put(userKey, count);
            }
        }
        return resultMap;
    }


    /**[tree：树形结构使用]
     public List<SkcKnow> findSubNodes(String id) {
     return skcKnowMapper.findSubNodes(TABLE_NAME, findById(id).getTreecode() + "%");
     }
     */
    /**[tree：树形结构使用]
     public List<SkcKnow> findByParentId(String parentId) {
     return skcKnowMapper.findByParentId(TABLE_NAME, parentId);
     }
     */
}
