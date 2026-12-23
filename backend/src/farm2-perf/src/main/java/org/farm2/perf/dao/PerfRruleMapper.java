package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfRrule;

import java.util.List;

/**
 * 结果运用规则 Mapper（物理删除，同 perf_group 口径）。
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfRruleMapper extends SuperMapper<PerfRrule> {

    /** 项目内全部规则（位次升序） */
    @Select("SELECT * FROM perf_rrule WHERE PROJECTID = #{projectId} ORDER BY SORTCODE")
    List<PerfRrule> findByProject(@Param("projectId") String projectId);

    /**
     * 同键规则数（uk 在 TRIGNUM 为 NULL 时不去重——MySQL 多 NULL 语义，
     * 类型 1（当次）的重复由此计数兜底；excludeId 编辑态排除自身）。
     * 键=PROJECTID+GRADE+TRIGGERTYPE+TRIGNUM+ACTIONTYPE。
     * 注意：&lt;script&gt; 块按 XML 解析，禁裸 &lt;&gt;，条件用 !=。
     */
    @Select({"<script>SELECT COUNT(1) FROM perf_rrule ",
            "WHERE PROJECTID = #{projectId} AND GRADE = #{grade} ",
            "AND TRIGGERTYPE = #{triggerType} AND ACTIONTYPE = #{actionType} ",
            "<choose><when test='trigNum != null'>AND TRIGNUM = #{trigNum}</when>",
            "<otherwise>AND TRIGNUM IS NULL</otherwise></choose> ",
            "<if test='excludeId != null'>AND ID != #{excludeId}</if></script>"})
    int countDuplicate(@Param("projectId") String projectId, @Param("grade") String grade,
                       @Param("triggerType") String triggerType, @Param("trigNum") Integer trigNum,
                       @Param("actionType") String actionType, @Param("excludeId") String excludeId);

    /** 项目内引用了给定等次 key 集合的规则数（等级改名/删除保存期拦截；EXEMPT 不计） */
    @Select({"<script>SELECT COUNT(1) FROM perf_rrule ",
            "WHERE PROJECTID = #{projectId} AND GRADE != 'EXEMPT' AND GRADE IN ",
            "<foreach collection='grades' item='g' open='(' separator=',' close=')'>#{g}</foreach>",
            "</script>"})
    int countByGrades(@Param("projectId") String projectId, @Param("grades") List<String> grades);

    /** 删项目级联：本项目所有规则（最前序） */
    @Delete("DELETE FROM perf_rrule WHERE PROJECTID = #{projectId}")
    int deleteByProjectId(@Param("projectId") String projectId);

    /*------------ 通用 update 跳过 null：清空类字段专用 SET NULL ------------*/

    /** 清空触发次数（触发类型切回"当次"时持久化） */
    @Update("UPDATE perf_rrule SET TRIGNUM = NULL WHERE ID = #{id}")
    int clearTrignum(@Param("id") String id);

    /** 清空事件静态参数（改选无参数事件时持久化） */
    @Update("UPDATE perf_rrule SET PARASJSON = NULL WHERE ID = #{id}")
    int clearParasjson(@Param("id") String id);
}
