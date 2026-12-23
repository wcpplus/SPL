package org.farm2.perf.archive;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在原始数据离盘前生成在线轻量摘要；只保留数值、分类、日期和状态。 */
@Component
public class PerfArchiveStatsService {
    private final PerfArchiveJdbcStore store;

    public PerfArchiveStatsService(PerfArchiveJdbcStore store) {
        this.store = store;
    }

    public ArchiveStats build(String cycleId) {
        Map<String, Map<String, Object>> persons = new LinkedHashMap<>();
        for (String sheetId : store.listDirectIds("PERF_SHEET", cycleId)) {
            persons.put(sheetId, new LinkedHashMap<>());
        }

        addGroup(cycleId, persons, "scores", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(SUBMITTED='1') AS submitted,SUM(SUBMITTED='0') AS drafts,"
                + "SUM(FROZEN='1') AS frozen,AVG(SCORE) AS averageScore,MIN(SCORE) AS minScore,"
                + "MAX(SCORE) AS maxScore FROM PERF_SCORE WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "dynamicRows", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(ROWSTATE='2') AS formal,SUM(ROWSTATE='1') AS drafts "
                + "FROM PERF_DYNITEM WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "sharedScores", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(FROZEN='1') AS frozen FROM PERF_SHARED_SCORE WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "evaluation", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(TSTATE='1') AS pending,SUM(TSTATE='2') AS submitted,SUM(TSTATE='3') AS skipped,"
                + "SUM(TSTATE='4') AS closed,MIN(SUBMITTIME) AS firstSubmitTime,MAX(SUBMITTIME) AS lastSubmitTime,"
                + "AVG(CASE WHEN SUBMITTIME IS NOT NULL THEN TIMESTAMPDIFF(SECOND,"
                + "STR_TO_DATE(CTIME,'%Y%m%d%H%i%s'),STR_TO_DATE(SUBMITTIME,'%Y%m%d%H%i%s')) END) AS averageSubmitSeconds "
                + "FROM PERF_ETASK WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "checkin", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(RISKFLAG='1') AS risks,AVG(PROGRESS) AS averageProgress,MAX(PROGRESS) AS maxProgress,"
                + "MAX(CHECKDATE) AS lastCheckDate FROM PERF_CHECKIN WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "keyEvents", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(POLARITY='1') AS positive,SUM(POLARITY='2') AS negative,AVG(EVENTLEVEL) AS averageLevel,"
                + "MAX(EVENTDATE) AS lastEventDate FROM PERF_KEYEVENT WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "resolveFailures", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(FSTATE='1') AS pending,SUM(FSTATE='2') AS assigned,SUM(FSTATE='3') AS skipped,"
                + "SUM(FSTATE='4') AS discarded FROM PERF_RESOLVE_FAIL WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "raterList", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(LSTATE='2') AS selected,SUM(LSTATE='3') AS avoided "
                + "FROM PERF_RATER_LIST WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "appeals", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(ASTATE='4') AS finished,SUM(ASTATE='5') AS terminatedCount,MAX(FINISHTIME) AS lastFinishTime,"
                + "AVG(CASE WHEN FINISHTIME IS NOT NULL THEN TIMESTAMPDIFF(SECOND,"
                + "STR_TO_DATE(CTIME,'%Y%m%d%H%i%s'),STR_TO_DATE(FINISHTIME,'%Y%m%d%H%i%s')) END) AS averageFinishSeconds "
                + "FROM PERF_APPEAL WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "interview", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(FINISHTIME IS NOT NULL) AS finished,"
                + "SUM(RATERSIGN='1') AS raterSigned,MAX(INTVDATE) AS lastInterviewDate,"
                + "MAX(FINISHTIME) AS lastFinishTime FROM PERF_INTERVIEW WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "resultRules", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(RSTATE='2') AS emitted,SUM(RSTATE='3') AS manual,SUM(ATTEMPTS) AS attempts,"
                + "MAX(EMITTIME) AS lastEmitTime FROM PERF_RRUN WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "recalc", "SELECT SHEETID,COUNT(*) AS total,"
                + "SUM(RETRYCOUNT) AS retryCount FROM PERF_RECALC_RETRY WHERE CYCLEID=? GROUP BY SHEETID");
        addGroup(cycleId, persons, "publicity", "SELECT SHEETID,COUNT(*) AS listed "
                + "FROM PERF_PUBLIC WHERE CYCLEID=? GROUP BY SHEETID");

        Map<String, Object> recordCounts = new LinkedHashMap<>();
        for (String table : PerfArchiveCatalog.DIRECT_TABLES) {
            recordCounts.put(table, store.count(PerfArchiveCatalog.direct(table, cycleId)));
        }
        Map<String, Object> cycle = new LinkedHashMap<>();
        cycle.put("personCount", persons.size());
        cycle.put("recordCounts", recordCounts);
        return new ArchiveStats(cycle, persons);
    }

    private void addGroup(String cycleId, Map<String, Map<String, Object>> persons,
                          String group, String sql) {
        List<Map<String, Object>> rows = store.queryMaps(sql, List.of(cycleId));
        for (Map<String, Object> row : rows) {
            String sheetId = stringValue(row, "SHEETID");
            Map<String, Object> person = persons.get(sheetId);
            if (person == null) {
                throw new IllegalStateException("归档统计数据存在孤儿考核表关联：" + sheetId);
            }
            Map<String, Object> values = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (!"SHEETID".equalsIgnoreCase(entry.getKey())) {
                    values.put(entry.getKey(), entry.getValue());
                }
            }
            person.put(group, values);
        }
    }

    private String stringValue(Map<String, Object> row, String key) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (key.equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
                return entry.getValue().toString();
            }
        }
        throw new IllegalStateException("归档统计缺少考核表标识");
    }
}
