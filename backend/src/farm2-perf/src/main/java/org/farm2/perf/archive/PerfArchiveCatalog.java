package org.farm2.perf.archive;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 归档唯一数据字典：预览、导出、在线清理和测试共用，禁止各写一份表清单。 */
public final class PerfArchiveCatalog {
    public static final int FORMAT_VERSION = 1;

    /** 17 张直接 CYCLEID 子表；顺序同时是导出固定顺序。 */
    public static final List<String> DIRECT_TABLES = List.of(
            "PERF_SHEET", "PERF_ETASK", "PERF_SCORE", "PERF_DYNITEM", "PERF_CHECKIN",
            "PERF_KEYEVENT", "PERF_RESOLVE_FAIL", "PERF_RATER_LIST", "PERF_CYCLE_WINDOW",
            "PERF_RECALC_RETRY", "PERF_SHARED_SCORE", "PERF_RVERSION", "PERF_RVERSION_ITEM",
            "PERF_PUBLIC", "PERF_APPEAL", "PERF_RRUN", "PERF_INTERVIEW");

    /** 四张在线主档中的三张直接子表；其余直接子表全部离盘后清理。 */
    public static final List<String> ONLINE_KEEP_DIRECT = List.of(
            "PERF_SHEET", "PERF_RVERSION", "PERF_RVERSION_ITEM");

    public static final List<String> CLEAN_DIRECT_TABLES = DIRECT_TABLES.stream()
            .filter(table -> !ONLINE_KEEP_DIRECT.contains(table)).toList();

    /** 四张在线保留表也可通过 ID 摘要做包/库对账。 */
    public static boolean hasIdPrimaryKey(String table) {
        return DIRECT_TABLES.contains(table) || "PERF_APPEAL_LOG".equals(table)
                || "PERF_RSNAPSHOT_CHUNK".equals(table) || "PERF_AUDIT".equals(table);
    }

    /** 25 张全局/项目/共享/人才盘点表，单周期归档绝不动。 */
    public static final List<String> GLOBAL_UNTOUCHED_TABLES = List.of(
            "PERF_TTAG", "PERF_TARGET", "PERF_TALIGN", "PERF_ITYPE", "PERF_ITYPE_REL",
            "PERF_INDICATOR", "PERF_IVALUE", "PERF_PTYPE", "PERF_PROJECT", "PERF_GROUP",
            "PERF_EUNIT", "PERF_GITEM", "PERF_RRULE", "PERF_GROUP_REFPROJECT", "PERF_RATER_GROUP",
            "PERF_TDATA", "PERF_TDATA_GROUP", "PERF_DATA_REGISTER", "PERF_DATA_VALUE", "PERF_DATA_BATCH",
            "PERF_TREVIEW", "PERF_TREVIEW_MEMBER", "PERF_TREVIEW_CELL", "PERF_TREVIEW_TAG",
            "PERF_TREVIEW_AUDIT");

    private PerfArchiveCatalog() {
    }

    public static List<ArchiveQuery> queries(String cycleId) {
        if (cycleId == null || cycleId.isBlank()) {
            throw new IllegalArgumentException("归档周期不能为空");
        }
        List<ArchiveQuery> result = new ArrayList<>();
        result.add(new ArchiveQuery("PERF_CYCLE", entry("PERF_CYCLE"),
                "SELECT * FROM PERF_CYCLE WHERE ID = ?", "ID", List.of(cycleId), false));
        for (String table : DIRECT_TABLES) {
            result.add(direct(table, cycleId));
        }
        result.add(new ArchiveQuery("PERF_APPEAL_LOG", entry("PERF_APPEAL_LOG"),
                "SELECT L.* FROM PERF_APPEAL_LOG L JOIN PERF_APPEAL A ON A.ID=L.APPEALID "
                        + "WHERE A.CYCLEID = ?", "L.ID", List.of(cycleId), true));
        result.add(new ArchiveQuery("PERF_RSNAPSHOT_CHUNK", entry("PERF_RSNAPSHOT_CHUNK"),
                chunkSelect(), "C.ID", List.of(cycleId, cycleId, cycleId), true));
        result.add(new ArchiveQuery("PERF_AUDIT", "audit/PERF_AUDIT.jsonl",
                auditSelect(), "A.ID", auditParametersWithLogs(cycleId), true));
        return List.copyOf(result);
    }

    public static ArchiveQuery direct(String table, String cycleId) {
        if (!DIRECT_TABLES.contains(table)) {
            throw new IllegalArgumentException("非归档目录表：" + table);
        }
        return new ArchiveQuery(table, entry(table),
                "SELECT * FROM " + table + " WHERE CYCLEID = ?", "ID",
                List.of(cycleId), CLEAN_DIRECT_TABLES.contains(table));
    }

    public static String entry(String table) {
        return "tables/" + table + ".jsonl";
    }

    /** 删除 VERSION/APPEAL/LOG 三类属主块时与导出使用同一属主谓词。 */
    public static String chunkPredicate() {
        return "(C.OWNERKIND='VERSION' AND C.OWNERID IN (SELECT ID FROM PERF_RVERSION WHERE CYCLEID=?)) "
                + "OR (C.OWNERKIND='APPEAL' AND C.OWNERID IN (SELECT ID FROM PERF_APPEAL WHERE CYCLEID=?)) "
                + "OR (C.OWNERKIND='LOG' AND C.OWNERID IN (SELECT L.ID FROM PERF_APPEAL_LOG L "
                + "JOIN PERF_APPEAL A ON A.ID=L.APPEALID WHERE A.CYCLEID=?))";
    }

    public static List<Object> chunkParameters(String cycleId) {
        return List.of(cycleId, cycleId, cycleId);
    }

    /** 删除审计时复用相同对象集合；表名来自固定 DIRECT_TABLES，不接受外部输入。 */
    public static String auditPredicate() {
        //新审计优先读永久 CYCLEID；仅对升级前 CYCLEID=NULL 的记录保留现存对象反查兜底。
        return auditPredicateSkeleton("?");
    }

    /**
     * 审计归属谓词骨架：JDBC「?」与 MyBatis「#{}」两版共用，禁止再各写一份。
     * 新审计优先读永久 CYCLEID；仅对升级前 CYCLEID=NULL 的记录保留现存对象反查兜底。
     */
    private static String auditPredicateSkeleton(String placeholder) {
        StringBuilder sql = new StringBuilder("(A.CYCLEID=" + placeholder
                + ") OR (A.CYCLEID IS NULL AND (A.OBJID=" + placeholder);
        for (String table : DIRECT_TABLES) {
            sql.append(" OR A.OBJID IN (SELECT ID FROM ").append(table)
                    .append(" WHERE CYCLEID=").append(placeholder).append(")");
        }
        return sql.append("))").toString();
    }

    public static List<Object> auditParameters(String cycleId) {
        List<Object> params = new ArrayList<>();
        params.add(cycleId);
        params.add(cycleId);
        for (int i = 0; i < DIRECT_TABLES.size(); i++) {
            params.add(cycleId);
        }
        return params;
    }

    /** 审计查询/删除共用：永久周期归属 + 升级前现存对象/间接申诉日志兜底。 */
    public static String auditPredicateWithLogs() {
        return "(" + auditPredicate() + ") OR (A.CYCLEID IS NULL AND A.OBJID IN "
                + "(SELECT L.ID FROM PERF_APPEAL_LOG L "
                + "JOIN PERF_APPEAL P ON P.ID=L.APPEALID WHERE P.CYCLEID=?))";
    }

    /**
     * MyBatis 注解占位版（删周期审计级联用）：与 {@link #auditPredicateWithLogs()} 同骨架，
     * 仅占位符换为 #{cycleId} 单参数绑定；表清单唯一定义点仍是 DIRECT_TABLES，改口径必须两版同改。
     */
    public static String mybatisAuditPredicateWithLogs() {
        return "(" + auditPredicateSkeleton("#{cycleId}") + ") OR (A.CYCLEID IS NULL AND A.OBJID IN "
                + "(SELECT L.ID FROM PERF_APPEAL_LOG L "
                + "JOIN PERF_APPEAL P ON P.ID=L.APPEALID WHERE P.CYCLEID=#{cycleId}))";
    }

    public static List<Object> auditParametersWithLogs(String cycleId) {
        List<Object> params = new ArrayList<>(auditParameters(cycleId));
        params.add(cycleId);
        return params;
    }

    private static String auditSelect() {
        return "SELECT A.* FROM PERF_AUDIT A WHERE " + auditPredicateWithLogs();
    }

    private static String chunkSelect() {
        return "SELECT C.* FROM PERF_RSNAPSHOT_CHUNK C WHERE " + chunkPredicate();
    }
}
