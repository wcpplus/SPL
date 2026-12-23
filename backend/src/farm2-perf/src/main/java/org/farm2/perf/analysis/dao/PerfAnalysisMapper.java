package org.farm2.perf.analysis.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.farm2.perf.analysis.dto.PerfAnalysisQueryRows;

import java.util.List;

/**
 * P6-3 分析专用窄列只读查询。
 * 正式参与人口径与 P5 publishedParticipant 一致：正常 7/8 且非冻结离职，或特殊处理 9。
 */
@Mapper
public interface PerfAnalysisMapper {

    String PARTICIPANT_ON = """
            S.STATE = '1' AND (
              (S.EXEMPTTYPE = '0' AND S.SSTATE IN ('7','8')
                AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resigned')) = 'false')
              OR (S.EXEMPTTYPE != '0' AND S.SSTATE = '9')
            )
            """;

    String PARTICIPANT_WHERE = """
            S.STATE = '1' AND (
              (S.EXEMPTTYPE = '0' AND S.SSTATE IN ('7','8')
                AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resigned')) = 'false')
              OR (S.EXEMPTTYPE != '0' AND S.SSTATE = '9')
            )
            """;

    /** 实际进入定档引擎分组计算的人：正常正式参与、有段内排名且有真实段键。 */
    String GROUPED_NORMAL_WHERE = PARTICIPANT_WHERE + """
            AND S.EXEMPTTYPE = '0' AND S.RANKNO IS NOT NULL
            AND NULLIF(JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')), '') IS NOT NULL
            """;

    /** 同项目已发布周期骨架与聚合一次取出；禁止逐周期查询个人结果。 */
    @Select("""
            SELECT C.ID AS cycleId, C.NAME AS cycleName, C.PROJECTID AS projectId,
                   C.BEGINDATE AS beginDate, C.ENDDATE AS endDate, C.PUBLISHTIME AS publishTime,
                   JSON_UNQUOTE(JSON_EXTRACT(C.CONFJSON, '$.project.noGrade')) AS noGradeFlag,
                   JSON_UNQUOTE(JSON_EXTRACT(C.CONFJSON, '$.project.gradeJson')) AS gradeJson,
                   COUNT(S.ID) AS participantCount,
                   COALESCE(SUM(CASE WHEN S.ID IS NOT NULL AND S.EXEMPTTYPE = '0'
                                     AND S.GRADE IS NOT NULL AND S.GRADE != '' THEN 1 ELSE 0 END), 0) AS gradedCount,
                   COUNT(S.TOTALSCORE) AS scoreCount,
                   COALESCE(SUM(CASE WHEN S.ID IS NOT NULL AND S.EXEMPTTYPE != '0' THEN 1 ELSE 0 END), 0) AS specialCount,
                   SUM(S.TOTALSCORE) AS scoreSum
            FROM perf_cycle C
            LEFT JOIN perf_sheet S ON S.CYCLEID = C.ID AND
            """ + PARTICIPANT_ON + """
            WHERE C.PROJECTID = #{projectId} AND C.STATE = '1' AND C.CSTATE = '7'
            GROUP BY C.ID, C.NAME, C.PROJECTID, C.BEGINDATE, C.ENDDATE, C.PUBLISHTIME
            ORDER BY C.ENDDATE, C.PUBLISHTIME, C.ID
            """)
    List<PerfAnalysisQueryRows.CycleAggregate> aggregatePublishedCycles(@Param("projectId") String projectId);

    /** 同项目所有已发布周期的实际等次人数一次取出；空周期由周期骨架查询保留。 */
    @Select("""
            SELECT C.ID AS cycleId, S.GRADE AS grade, COUNT(*) AS count
            FROM perf_cycle C
            JOIN perf_sheet S ON S.CYCLEID = C.ID AND S.EXEMPTTYPE = '0'
                         AND S.GRADE IS NOT NULL AND S.GRADE != '' AND
            """ + PARTICIPANT_ON + """
            WHERE C.PROJECTID = #{projectId} AND C.STATE = '1' AND C.CSTATE = '7'
            GROUP BY C.ID, S.GRADE
            ORDER BY C.ID, S.GRADE
            """)
    List<PerfAnalysisQueryRows.CycleGradeCount> aggregatePublishedGradeCounts(@Param("projectId") String projectId);

    /** 全场正式参与状态，用于把特殊处理与未进入分组计算者单列，不塞进等次格。 */
    @Select("""
            SELECT COALESCE(SUM(CASE WHEN S.EXEMPTTYPE = '0' THEN 1 ELSE 0 END), 0) AS normalCount,
                   COALESCE(SUM(CASE WHEN S.EXEMPTTYPE != '0' THEN 1 ELSE 0 END), 0) AS specialCount
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + PARTICIPANT_WHERE)
    PerfAnalysisQueryRows.FormalStatus countFormalStatus(@Param("cycleId") String cycleId);

    /**
     * 分组计算段×等次聚合。段键直接取定档引擎写入的 RESULTJSON.output.segmentKey，
     * 不按当前机构树重排历史；机构/岗位名称仅取冻结快照用于段名翻译。
     */
    @Select("""
            SELECT JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) AS segmentKey,
                   MAX(S.ORGID) AS orgId, MAX(S.ORGNAME) AS orgName,
                   MAX(S.POSTID) AS postId, MAX(S.POSTNAME) AS postName,
                   S.GRADE AS grade,
                   COUNT(*) AS participantCount,
                   COALESCE(SUM(CASE WHEN S.GRADE IS NOT NULL AND S.GRADE != '' THEN 1 ELSE 0 END), 0) AS gradedCount,
                   COALESCE(SUM(CASE WHEN S.GRADE IS NULL OR S.GRADE = '' THEN 1 ELSE 0 END), 0) AS ungradedCount
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + GROUPED_NORMAL_WHERE + """
            GROUP BY JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')), S.GRADE
            ORDER BY segmentKey, grade
            """)
    List<PerfAnalysisQueryRows.DistributionAggregate> aggregateDistribution(@Param("cycleId") String cycleId);

    String BASELINE_JOIN = """
            JOIN perf_rversion BV ON BV.CYCLEID = S.CYCLEID AND BV.SHEETID = S.ID AND BV.STATE = '1'
                                 AND BV.SOURCE = '0' AND BV.VERSIONNO = 1
            JOIN perf_rversion_item BASELINE ON BASELINE.VERSIONID = BV.ID AND BASELINE.SHEETID = S.ID
                                            AND BASELINE.CYCLEID = S.CYCLEID AND BASELINE.STATE = '1'
            """;

    String LAST_CALIBRATION_GRADE_JOIN = """
            LEFT JOIN (
              SELECT I.SHEETID, I.AFTERGRADE
              FROM perf_rversion_item I
              JOIN perf_rversion V ON V.ID = I.VERSIONID AND V.STATE = '1'
                                  AND V.SOURCE = '1' AND V.CYCLEID = #{cycleId}
              JOIN (
                SELECT I2.SHEETID, MAX(V2.RESULTREV) AS maxResultRev
                FROM perf_rversion_item I2
                JOIN perf_rversion V2 ON V2.ID = I2.VERSIONID AND V2.STATE = '1'
                                     AND V2.SOURCE = '1' AND V2.CYCLEID = #{cycleId}
                WHERE I2.STATE = '1' AND I2.CYCLEID = #{cycleId}
                GROUP BY I2.SHEETID
              ) M ON M.SHEETID = I.SHEETID AND M.maxResultRev = V.RESULTREV
              WHERE I.STATE = '1' AND I.CYCLEID = #{cycleId}
            ) LASTCAL ON LASTCAL.SHEETID = S.ID
            """;

    /** 一次周期级聚合返回 B/C/F 三个端点；三视图在纯计算层分别归并，不能相加三个人数。 */
    @Select("""
            SELECT NULLIF(BASELINE.AFTERGRADE, '') AS baselineGrade,
                   NULLIF(CASE WHEN LASTCAL.SHEETID IS NULL THEN BASELINE.AFTERGRADE
                               ELSE LASTCAL.AFTERGRADE END, '') AS calibrationGrade,
                   NULLIF(S.GRADE, '') AS finalGrade,
                   COUNT(*) AS count
            FROM perf_sheet S
            """ + BASELINE_JOIN + LAST_CALIBRATION_GRADE_JOIN + """
            WHERE S.CYCLEID = #{cycleId} AND S.EXEMPTTYPE = '0' AND
            """ + PARTICIPANT_WHERE + """
            GROUP BY baselineGrade, calibrationGrade, finalGrade
            """)
    List<PerfAnalysisQueryRows.AdjustmentFact> aggregateAdjustmentFacts(@Param("cycleId") String cycleId);

    String LAST_CALIBRATION_DETAIL_JOIN = """
            LEFT JOIN (
              SELECT I.SHEETID, I.AFTERGRADE, I.AFTERSCORE, I.AFTERRANK, I.IMPACTTYPE,
                     CAST(JSON_UNQUOTE(JSON_EXTRACT(I.AFTEREVIDENCE, '$.grade.rosterSize')) AS UNSIGNED) AS afterRosterSize,
                     JSON_UNQUOTE(JSON_EXTRACT(I.AFTEREVIDENCE, '$.segmentKey')) AS afterSegmentKey
              FROM perf_rversion_item I
              JOIN perf_rversion V ON V.ID = I.VERSIONID AND V.STATE = '1'
                                  AND V.SOURCE = '1' AND V.CYCLEID = #{cycleId}
              JOIN (
                SELECT I2.SHEETID, MAX(V2.RESULTREV) AS maxResultRev
                FROM perf_rversion_item I2
                JOIN perf_rversion V2 ON V2.ID = I2.VERSIONID AND V2.STATE = '1'
                                     AND V2.SOURCE = '1' AND V2.CYCLEID = #{cycleId}
                WHERE I2.STATE = '1' AND I2.CYCLEID = #{cycleId}
                GROUP BY I2.SHEETID
              ) M ON M.SHEETID = I.SHEETID AND M.maxResultRev = V.RESULTREV
              WHERE I.STATE = '1' AND I.CYCLEID = #{cycleId}
            ) LASTCAL ON LASTCAL.SHEETID = S.ID
            """;

    /** 方向和具体迁移对统一翻译成端点组合；全部使用 MyBatis 参数，不拼接等次值。 */
    String ADJUSTMENT_PAIR_FILTER = """
            <if test="pairs != null">
              AND
              <foreach collection="pairs" item="pair" open="(" separator=" OR " close=")">
                (
                <choose>
                  <when test="scope == 'FULL' or scope == 'CALIBRATION'">F.baselineGrade</when>
                  <otherwise>F.calibrationGrade</otherwise>
                </choose>
                <choose>
                  <when test="pair.fromUngraded">IS NULL</when>
                  <otherwise>= #{pair.fromGrade}</otherwise>
                </choose>
                AND
                <choose>
                  <when test="scope == 'CALIBRATION'">F.calibrationGrade</when>
                  <otherwise>F.grade</otherwise>
                </choose>
                <choose>
                  <when test="pair.toUngraded">IS NULL</when>
                  <otherwise>= #{pair.toGrade}</otherwise>
                </choose>
                )
              </foreach>
            </if>
            """;

    /** 与结果调整矩阵同一 B/C/F 事实集的个人总数，筛选和分页均在库内完成。 */
    @Select("""
            <script>
            SELECT COUNT(*) FROM (
              SELECT S.ID AS sheetId,
                     NULLIF(BASELINE.AFTERGRADE, '') AS baselineGrade,
                     NULLIF(CASE WHEN LASTCAL.SHEETID IS NULL THEN BASELINE.AFTERGRADE
                                 ELSE LASTCAL.AFTERGRADE END, '') AS calibrationGrade,
                     NULLIF(S.GRADE, '') AS grade
              FROM perf_sheet S
            """ + BASELINE_JOIN + LAST_CALIBRATION_GRADE_JOIN + """
              WHERE S.CYCLEID = #{cycleId} AND S.EXEMPTTYPE = '0' AND
            """ + PARTICIPANT_WHERE + """
            ) F
            WHERE 1 = 1
            """ + ADJUSTMENT_PAIR_FILTER + """
            </script>
            """)
    long countAdjustmentPeople(@Param("cycleId") String cycleId,
                               @Param("scope") String scope,
                               @Param("pairs") List<PerfAnalysisQueryRows.GradePair> pairs);

    /**
     * 三段个人结果只读 AFTER* 与当前结果；证据只投影 segmentKey、grade.rosterSize。
     * 当前 resultVersionId 仅在 SOURCE=2 时用于识别最后申诉的主对象/联动影响，不读取申诉正文。
     */
    @Select("""
            <script>
            SELECT * FROM (
              SELECT S.ID AS sheetId, S.OBJNAME AS name,
                     COALESCE(NULLIF(S.ORGID, ''), 'NONE') AS orgId,
                     CASE WHEN S.ORGID IS NULL OR S.ORGID = '' OR S.ORGID = 'NONE'
                          THEN '未分配机构' ELSE S.ORGNAME END AS orgName,
                     S.POSTID AS postId, S.POSTNAME AS postName, S.TOTALSCORE AS totalScore,
                     NULLIF(S.GRADE, '') AS grade, S.RANKNO AS rankNo,
                     CAST(JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.grade.rosterSize')) AS UNSIGNED) AS rosterSize,
                     JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) AS segmentKey,
                     S.EXEMPTTYPE AS exemptType,
                     BASELINE.AFTERSCORE AS baselineTotalScore,
                     NULLIF(BASELINE.AFTERGRADE, '') AS baselineGrade,
                     BASELINE.AFTERRANK AS baselineRankNo,
                     CAST(JSON_UNQUOTE(JSON_EXTRACT(BASELINE.AFTEREVIDENCE, '$.grade.rosterSize')) AS UNSIGNED) AS baselineRosterSize,
                     JSON_UNQUOTE(JSON_EXTRACT(BASELINE.AFTEREVIDENCE, '$.segmentKey')) AS baselineSegmentKey,
                     CASE WHEN LASTCAL.SHEETID IS NULL THEN BASELINE.AFTERSCORE
                          ELSE LASTCAL.AFTERSCORE END AS calibrationTotalScore,
                     NULLIF(CASE WHEN LASTCAL.SHEETID IS NULL THEN BASELINE.AFTERGRADE
                                 ELSE LASTCAL.AFTERGRADE END, '') AS calibrationGrade,
                     CASE WHEN LASTCAL.SHEETID IS NULL THEN BASELINE.AFTERRANK
                          ELSE LASTCAL.AFTERRANK END AS calibrationRankNo,
                     CASE WHEN LASTCAL.SHEETID IS NULL THEN
                           CAST(JSON_UNQUOTE(JSON_EXTRACT(BASELINE.AFTEREVIDENCE, '$.grade.rosterSize')) AS UNSIGNED)
                          ELSE LASTCAL.afterRosterSize END AS calibrationRosterSize,
                     CASE WHEN LASTCAL.SHEETID IS NULL THEN
                           JSON_UNQUOTE(JSON_EXTRACT(BASELINE.AFTEREVIDENCE, '$.segmentKey'))
                          ELSE LASTCAL.afterSegmentKey END AS calibrationSegmentKey,
                     LASTCAL.IMPACTTYPE AS calibrationImpactType,
                     FINALAPPEAL.IMPACTTYPE AS appealImpactType
              FROM perf_sheet S
            """ + BASELINE_JOIN + LAST_CALIBRATION_DETAIL_JOIN + """
              LEFT JOIN perf_rversion FINALVERSION ON FINALVERSION.CYCLEID = S.CYCLEID AND FINALVERSION.STATE = '1'
                AND FINALVERSION.SOURCE = '2'
                AND FINALVERSION.ID = JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resultVersionId'))
              LEFT JOIN perf_rversion_item FINALAPPEAL ON FINALAPPEAL.VERSIONID = FINALVERSION.ID
                AND FINALAPPEAL.CYCLEID = S.CYCLEID AND FINALAPPEAL.SHEETID = S.ID AND FINALAPPEAL.STATE = '1'
              WHERE S.CYCLEID = #{cycleId} AND S.EXEMPTTYPE = '0' AND
            """ + PARTICIPANT_WHERE + """
            ) F
            WHERE 1 = 1
            """ + ADJUSTMENT_PAIR_FILTER + """
            ORDER BY F.segmentKey, F.rankNo, F.sheetId
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PerfAnalysisQueryRows.PersonRow> queryAdjustmentPeople(
            @Param("cycleId") String cycleId,
            @Param("scope") String scope,
            @Param("pairs") List<PerfAnalysisQueryRows.GradePair> pairs,
            @Param("limit") int limit,
            @Param("offset") long offset);

    /** 与分布矩阵同一事实集的个人总数，按可选段键和冻结等次组合过滤。 */
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + GROUPED_NORMAL_WHERE + """
            <if test="segmentKey != null">
              AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) = #{segmentKey}
            </if>
            <if test="gradeKeys != null and gradeKeys.size() > 0">
              AND S.GRADE IN
              <foreach collection="gradeKeys" item="gradeKey" open="(" separator="," close=")">#{gradeKey}</foreach>
            </if>
            </script>
            """)
    long countDistributionPeople(@Param("cycleId") String cycleId,
                                 @Param("segmentKey") String segmentKey,
                                 @Param("gradeKeys") List<String> gradeKeys);

    /**
     * 当前个人结果只投影 RESULTJSON 的 output.segmentKey 与 output.grade.rosterSize 两条白名单路径；
     * 不选完整 RESULTJSON。固定按段键、段内排名、S.ID 排序，保证跨页不重不漏。
     */
    @Select("""
            <script>
            SELECT S.ID AS sheetId, S.OBJNAME AS name,
                   COALESCE(NULLIF(S.ORGID, ''), 'NONE') AS orgId,
                   CASE WHEN S.ORGID IS NULL OR S.ORGID = '' OR S.ORGID = 'NONE'
                        THEN '未分配机构' ELSE S.ORGNAME END AS orgName,
                   S.POSTID AS postId, S.POSTNAME AS postName, S.TOTALSCORE AS totalScore,
                   S.GRADE AS grade, S.RANKNO AS rankNo,
                   CAST(JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.grade.rosterSize')) AS UNSIGNED) AS rosterSize,
                   JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) AS segmentKey,
                   S.EXEMPTTYPE AS exemptType
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + GROUPED_NORMAL_WHERE + """
            <if test="segmentKey != null">
              AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) = #{segmentKey}
            </if>
            <if test="gradeKeys != null and gradeKeys.size() > 0">
              AND S.GRADE IN
              <foreach collection="gradeKeys" item="gradeKey" open="(" separator="," close=")">#{gradeKey}</foreach>
            </if>
            ORDER BY segmentKey, S.RANKNO, S.ID
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<PerfAnalysisQueryRows.PersonRow> queryDistributionPeople(
            @Param("cycleId") String cycleId,
            @Param("segmentKey") String segmentKey,
            @Param("gradeKeys") List<String> gradeKeys,
            @Param("limit") int limit,
            @Param("offset") long offset);

    /** 历史周期正式参与人全集：含特殊处理和不定档人员，排除冻结离职与未完成者。 */
    @Select("""
            SELECT COUNT(*)
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + PARTICIPANT_WHERE)
    long countTrendPeople(@Param("cycleId") String cycleId);

    /** 历史人员只读目标周期自己的结果与两个窄证据路径，不选完整 RESULTJSON。 */
    @Select("""
            SELECT S.ID AS sheetId, S.OBJNAME AS name,
                   COALESCE(NULLIF(S.ORGID, ''), 'NONE') AS orgId,
                   CASE WHEN S.ORGID IS NULL OR S.ORGID = '' OR S.ORGID = 'NONE'
                        THEN '未分配机构' ELSE S.ORGNAME END AS orgName,
                   S.POSTID AS postId, S.POSTNAME AS postName, S.TOTALSCORE AS totalScore,
                   S.GRADE AS grade, S.RANKNO AS rankNo,
                   CAST(JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.grade.rosterSize')) AS UNSIGNED) AS rosterSize,
                   JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.output.segmentKey')) AS segmentKey,
                   S.EXEMPTTYPE AS exemptType
            FROM perf_sheet S
            WHERE S.CYCLEID = #{cycleId} AND
            """ + PARTICIPANT_WHERE + """
            ORDER BY segmentKey, S.RANKNO IS NULL, S.RANKNO, S.ID
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<PerfAnalysisQueryRows.PersonRow> queryTrendPeople(
            @Param("cycleId") String cycleId, @Param("limit") int limit, @Param("offset") long offset);
}
