package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.impl.WebUserStatsService;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wuserstats")
@Slf4j
public class WebUserStatsController {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private WebUserStatsService webUserStatsService;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        String stateRuleVal = (String) dataQuery.getRuleValue("A.STATE");
        String startTime = (String) dataQuery.getRuleValue("A.START_TIME");
        String endTime = (String) dataQuery.getRuleValue("A.END_TIME");
        dataQuery.removeRule("A.START_TIME");
        dataQuery.removeRule("A.END_TIME");
        if (StringUtils.isBlank(stateRuleVal)) {
            dataQuery.addRule(new DBRule("A.STATE", "9", "!="));
        }
        if ("NONE".equals(dataQuery.getRuleValue("ORGID")) || dataQuery.getRuleValue("ORGID") == null) {
            dataQuery.removeRule("ORGID");
        } else {
            LocalOrg org = localOrgServiceImpl.getLocalOrgById((String) dataQuery.getRuleValue("ORGID"));
            dataQuery.removeRule("ORGID");
            dataQuery.addRule(new SqlRule(" and (TREECODE like ?)", org.getTreecode() + "%"));
        }
        dataQuery.addDefaultSort(new DBSort("LOGINNAME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", " and (A.NAME like ?  or LOGINNAME like ?)", FarmDbLikeModel.ALL);
        // 统计列（KNOWCOUNT 等）不是 SQL 列——是分页后 Java 侧聚合出来的。
        // 按统计列排序时：全量查出 → 全量聚合 → 内存排序 → 手动分页（排名场景行为与数据库排序等价）；
        // 数据库字段列（NAME/ORGNAME/LOGINTIME）仍走 SQL ORDER BY。
        List<DBSort> statsSorts = dataQuery.getSorts().stream()
                .filter(s -> s.getField() != null && STATS_SORT_FIELDS.contains(s.getField().toUpperCase()))
                .toList();
        boolean sortByStats = !statsSorts.isEmpty();
        int reqPage = dataQuery.getPage();
        int reqPageSize = dataQuery.getPageSize();
        if (sortByStats) {
            // 从 SQL 排序中移除统计列（否则 ORDER BY 引用不存在的列会报 SQL 错误）
            dataQuery.getSorts().removeIf(s -> s.getField() != null && STATS_SORT_FIELDS.contains(s.getField().toUpperCase()));
            dataQuery.setPageSizeAll();
        }
        DataResult result = localUserServiceImpl.searchLocalUser(dataQuery);
        Map<String, Integer> knowCount = webUserStatsService
                .getUsersKnowCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> questionCount = webUserStatsService
                .getUsersQuestionCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> answerCount = webUserStatsService
                .getUsersAnswerCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> courseCount = webUserStatsService
                .getUsersCompleteCourseCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> cardCount = webUserStatsService
                .getUsersCardCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> course_pubs = webUserStatsService
                .getUsersCreatCourseCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);
        Map<String, Integer> paper_pubs = webUserStatsService
                .getUsersCreatPaperCount(result.getData().stream().map(row -> (String) row.get("LOGINNAME"))
                        .collect(Collectors.toSet()), startTime, endTime);


        result.runDataHandle(node -> {
            if (knowCount.get(node.get("LOGINNAME")) == null) {
                node.put("KNOWCOUNT", 0);
            } else {
                node.put("KNOWCOUNT", knowCount.get(node.get("LOGINNAME")));
            }
            if (questionCount.get(node.get("LOGINNAME")) == null) {
                node.put("QUESTIONCOUNT", 0);
            } else {
                node.put("QUESTIONCOUNT", questionCount.get(node.get("LOGINNAME")));
            }
            if (answerCount.get(node.get("LOGINNAME")) == null) {
                node.put("ANSWERCOUNT", 0);
            } else {
                node.put("ANSWERCOUNT", answerCount.get(node.get("LOGINNAME")));
            }
            if (courseCount.get(node.get("LOGINNAME")) == null) {
                node.put("COURSECOUNT", 0);
            } else {
                node.put("COURSECOUNT", courseCount.get(node.get("LOGINNAME")));
            }
            if (cardCount.get(node.get("LOGINNAME")) == null) {
                node.put("CARDCOUNT", 0);
            } else {
                node.put("CARDCOUNT", cardCount.get(node.get("LOGINNAME")));
            }
            if (course_pubs.get(node.get("LOGINNAME")) == null) {
                node.put("COURSE_PUBS", 0);
            } else {
                node.put("COURSE_PUBS", course_pubs.get(node.get("LOGINNAME")));
            }
            if (paper_pubs.get(node.get("LOGINNAME")) == null) {
                node.put("PAPER_PUBS", 0);
            } else {
                node.put("PAPER_PUBS", paper_pubs.get(node.get("LOGINNAME")));
            }
        });
        // 统计列排序：全量结果已聚合完毕，内存排序后手动分页
        if (sortByStats) {
            result = sortAndPageByStats(result.getData(), statsSorts, reqPage, reqPageSize);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 统计列（KNOWCOUNT 等）集合——前端列 prop 与结果行 key 一致
     */
    private static final Set<String> STATS_SORT_FIELDS = Set.of(
            "KNOWCOUNT", "QUESTIONCOUNT", "ANSWERCOUNT", "COURSE_PUBS", "COURSECOUNT", "CARDCOUNT", "PAPER_PUBS");

    /**
     * 按统计列对全量结果排序并手动分页
     *
     * @param allRows    已填充统计值的全量用户行
     * @param statsSorts 命中的统计列排序（按请求顺序，多键时前面的键优先）
     * @param page       请求的页码
     * @param pageSize   请求的页大小
     */
    private DataResult sortAndPageByStats(List<Map<String, Object>> allRows, List<DBSort> statsSorts, int page, int pageSize) {
        Comparator<Map<String, Object>> comparator = null;
        for (DBSort sort : statsSorts) {
            String field = sort.getField().toUpperCase();
            Comparator<Map<String, Object>> c = Comparator.comparingInt(
                    row -> row.get(field) instanceof Number num ? num.intValue() : 0);
            if (sort.getSort_type() == DBSort.SORT_TYPE.DESC) {
                c = c.reversed();
            }
            comparator = comparator == null ? c : comparator.thenComparing(c);
        }
        if (comparator != null) {
            allRows.sort(comparator);
        }
        int total = allRows.size();
        int from = Math.min((page - 1) * pageSize, total);
        int to = Math.min(from + pageSize, total);
        return new DataResult(allRows.subList(from, to), page, pageSize, total);
    }
}
