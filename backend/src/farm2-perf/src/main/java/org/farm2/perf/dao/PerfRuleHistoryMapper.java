package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 结果规则历史骨架查询（P5-R4b，详设 §8.2）。
 *
 * <p>全周期骨架 LEFT JOIN 形态（审查 M2/二轮 L1 钉死）：先取同项目全部已发布（CSTATE=7）且
 * 复合排序键严格小于当前周期的<b>周期骨架</b>（每周期一行，不管本人是否参评），再 LEFT JOIN
 * 有效参与考核表。<b>publishedParticipant 参与谓词必须全部置于 ON 子句</b>——放 WHERE 会让
 * 参与列为 NULL 的骨架行被过滤，查询静默退化成 INNER JOIN，"未参评空档周期"隐身、断连续计数失效。
 *
 * <p>项目级单查询（N+1 收敛）：不带 OBJKEY 过滤，一次取回全部历史周期与全部有效参与行，
 * Service 内存按 OBJKEY 分组、按骨架重建每人序列；空档周期以参与列 NULL 的一行返回。
 *
 * <p>裸 @Select（非 &lt;script&gt;）字符串，比较符直接写字面量（行构造器内的 &lt; 不做 XML 转义）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRuleHistoryMapper {

    /**
     * 同项目已发布历史骨架 + 全员有效参与行（行构造器严格小于当前周期排序键）。
     *
     * @param projectId   当前周期所属项目
     * @param endDate     当前周期 ENDDATE（排序键第一段，8 位 yyyyMMdd）
     * @param publishTime 当前周期 PUBLISHTIME（排序键第二段，14 位；发布事务内已写入）
     * @param cycleId     当前周期 ID（排序键第三段，同期兜底）
     * @return 大写列 Map：CYCLEID/CYCLENAME/ENDDATE/PUBLISHTIME + OBJKEY/SHEETID/GRADE/EXEMPTTYPE/SSTATE；
     *         空档周期后五列为 NULL。已停止/未发布周期不进序列（CSTATE='7' 谓词）。
     */
    @Select("SELECT C.ID AS CYCLEID, C.NAME AS CYCLENAME, C.ENDDATE AS ENDDATE, "
            + "C.PUBLISHTIME AS PUBLISHTIME, "
            + "S.OBJKEY AS OBJKEY, S.ID AS SHEETID, S.GRADE AS GRADE, "
            + "S.EXEMPTTYPE AS EXEMPTTYPE, S.SSTATE AS SSTATE "
            + "FROM PERF_CYCLE C "
            + "LEFT JOIN PERF_SHEET S "
            + "ON S.CYCLEID = C.ID AND S.STATE = '1' "
            + "AND ( "
            + "  (S.EXEMPTTYPE = '0' AND S.SSTATE IN ('7','8') "
            + "   AND JSON_UNQUOTE(JSON_EXTRACT(S.RESULTJSON, '$.resigned')) = 'false') "
            + "  OR (S.EXEMPTTYPE <> '0' AND S.SSTATE = '9') "
            + ") "
            + "WHERE C.STATE = '1' AND C.PROJECTID = #{projectId} AND C.CSTATE = '7' "
            + "AND (C.ENDDATE, C.PUBLISHTIME, C.ID) < (#{endDate}, #{publishTime}, #{cycleId}) "
            + "ORDER BY C.ENDDATE, C.PUBLISHTIME, C.ID, S.OBJKEY")
    List<Map<String, Object>> listHistoryRows(@Param("projectId") String projectId,
                                              @Param("endDate") String endDate,
                                              @Param("publishTime") String publishTime,
                                              @Param("cycleId") String cycleId);
}
