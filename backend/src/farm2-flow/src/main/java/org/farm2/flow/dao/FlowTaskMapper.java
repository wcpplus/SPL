package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowRuntimeTask;

/**
 * FlowRuntimeTask
 *
 * @author SPL
 */
@Mapper
public interface FlowTaskMapper extends SuperMapper<FlowRuntimeTask> {

    /**
     * 任务完成（正常办理或转交：decision 传按钮 value 或 TRANSFER）。
     * snapshot=办理表单快照 JSON（转交传 null）。仅 STATE='1' 的待办可完成，返回影响行数。
     */
    @Update("UPDATE ${tableName} SET STATE='2', DECISION=#{decision}, COMMENT=#{comment}, "
            + "DONETIME=#{donetime}, SNAPSHOT=#{snapshot}, ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1'")
    int complete(@Param("tableName") String tableName,
                 @Param("id") String id,
                 @Param("decision") String decision,
                 @Param("comment") String comment,
                 @Param("snapshot") String snapshot,
                 @Param("donetime") String donetime,
                 @Param("etime") String etime,
                 @Param("euserkey") String euserkey);

    /**
     * or-sign 作废：同实例同节点的其余候选任务置 STATE='9'。
     */
    @Update("UPDATE ${tableName} SET STATE='9', DECISION='VOID', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND NODEID=#{nodeid} AND STATE='1' AND ID <> #{excludeId}")
    int voidOthers(@Param("tableName") String tableName,
                   @Param("instanceid") String instanceid,
                   @Param("nodeid") String nodeid,
                   @Param("excludeId") String excludeId,
                   @Param("etime") String etime,
                   @Param("euserkey") String euserkey);

    /** 整实例待办作废（管理员停止实例用）：全部 STATE='1' 任务置 '9' */
    @Update("UPDATE ${tableName} SET STATE='9', DECISION='VOID', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND STATE='1'")
    int voidAllByInstance(@Param("tableName") String tableName,
                          @Param("instanceid") String instanceid,
                          @Param("etime") String etime,
                          @Param("euserkey") String euserkey);

    /** 单任务作废（追加指派与办理并发的兜底清理） */
    @Update("UPDATE ${tableName} SET STATE='9', DECISION='VOID', ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE ID=#{id} AND STATE='1'")
    int voidById(@Param("tableName") String tableName,
                 @Param("id") String id,
                 @Param("etime") String etime,
                 @Param("euserkey") String euserkey);

    /**
     * 会签协议：锁定本批全部任务行（{@code FOR UPDATE} 当前读；锁集在 Java 侧计数，
     * 避开 RR 事务快照）。ORDER BY ID 保证多事务同序获锁。
     */
    @org.apache.ibatis.annotations.Select("SELECT * FROM ${tableName} "
            + "WHERE INSTANCEID=#{instanceid} AND MIKEY=#{mikey} ORDER BY ID FOR UPDATE")
    java.util.List<FlowRuntimeTask> lockByMikey(@Param("tableName") String tableName,
                                                @Param("instanceid") String instanceid,
                                                @Param("mikey") String mikey);

    /**
     * 会签收口：本批剩余 STATE='1' 待办作废，NOTE 写作废原因码
     * （SHORT_CIRCUIT 完成条件短路 / STOP 停止）。
     */
    @Update("UPDATE ${tableName} SET STATE='9', DECISION='VOID', NOTE=#{reason}, "
            + "ETIME=#{etime}, EUSERKEY=#{euserkey} "
            + "WHERE INSTANCEID=#{instanceid} AND MIKEY=#{mikey} AND STATE='1'")
    int voidByMikey(@Param("tableName") String tableName,
                    @Param("instanceid") String instanceid,
                    @Param("mikey") String mikey,
                    @Param("reason") String reason,
                    @Param("etime") String etime,
                    @Param("euserkey") String euserkey);

    /** 作废原因码：完成条件短路 */
    String VOID_REASON_SHORT_CIRCUIT = "SHORT_CIRCUIT";
    /** 作废原因码：实例停止 */
    String VOID_REASON_STOP = "STOP";

    /**
     * 会签批次轻量计数（列表 CS_TOTAL/CS_DONE 装饰用）：按 MIKEY 分组，
     * 不拉任务行/快照。total=STATE∈(1,2) 且非 TRANSFER；done=STATE=2 且非 TRANSFER。
     */
    @org.apache.ibatis.annotations.Select("<script>SELECT MIKEY, "
            + "SUM(CASE WHEN STATE IN ('1','2') AND IFNULL(DECISION,'') != 'TRANSFER' THEN 1 ELSE 0 END) AS C_TOTAL, "
            + "SUM(CASE WHEN STATE = '2' AND IFNULL(DECISION,'') != 'TRANSFER' THEN 1 ELSE 0 END) AS C_DONE "
            + "FROM ${tableName} WHERE INSTANCEID=#{instanceid} AND MIKEY != 'NONE' "
            + "GROUP BY MIKEY</script>")
    java.util.List<java.util.Map<String, Object>> countBatchTotals(
            @Param("tableName") String tableName,
            @Param("instanceid") String instanceid);

    /**
     * 全员在途申请单计数（HR 门户驾驶舱"今日 HR 待办"分组用，统计与办理人无关）：
     * 打了指定业务类型标签（flow_define.PORTALTYPES，FIND_IN_SET 匹配）的定义下，
     * 实例运行中(B.STATE='1')、非试运行(B.DEBUG='0')、当前仍有 STATE='1' 待办任务的
     * <b>去重实例数</b>——DISTINCT 防同一实例因会签/或签候选/并行支路存在多行待办而重复计数。
     * 已停止实例、已无待办（流程实际已走完）、未打标/打其他类型的定义均不计入。
     * 定义停用（D.STATE）不过滤：停用只关新发起，在途票仍是待处理的活，隐藏会造成监控盲区。
     */
    @Select("SELECT COUNT(DISTINCT A.INSTANCEID) FROM ${tableName} A "
            + "JOIN FLOW_INSTANCE B ON A.INSTANCEID = B.ID "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "WHERE A.STATE='1' AND B.STATE='1' AND B.DEBUG='0' "
            + "AND FIND_IN_SET(#{portalType}, D.PORTALTYPES)")
    int countActiveInstancesByPortalType(@Param("tableName") String tableName,
                                         @Param("portalType") String portalType);

    /**
     * 全员在途申请单计数（"其他流程"兜底组）：谓词同 countActiveInstancesByPortalType，
     * 反选——定义 PORTALTYPES 不含任何内置 HR 标签（NULL/空串也算其他）；打了内置标签的
     * 实例即使同时像"其他"也不计入，避免与入职/转正/离职组重复计数。
     * excludeKeys 由服务层从枚举全集生成（非用户入参），至少一个元素。
     */
    @Select("<script>SELECT COUNT(DISTINCT A.INSTANCEID) FROM ${tableName} A "
            + "JOIN FLOW_INSTANCE B ON A.INSTANCEID = B.ID "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "WHERE A.STATE='1' AND B.STATE='1' AND B.DEBUG='0' AND NOT ("
            + "<foreach collection='excludeKeys' item='pt' separator=' OR '>"
            + "FIND_IN_SET(#{pt}, IFNULL(D.PORTALTYPES,''))</foreach>)</script>")
    int countActiveInstancesOther(@Param("tableName") String tableName,
                                  @Param("excludeKeys") java.util.Collection<String> excludeKeys);

    /**
     * 门户全员待办分页（行维度=去重流程实例；或签/会签同一实例的多条任务聚合为一行，
     * 与待办组徽章 COUNT(DISTINCT INSTANCEID) 同口径同值）。
     * 谓词与 countActiveInstancesByPortalType 同源，三种过滤模式（服务层保证互斥）：
     * portalTypes 非空=命中合集（1 个=单类型）；excludePortalTypes 非空="其他流程"反选
     * （IFNULL 兜 NULL，未打标定义计入）；两者皆 null=不加类型谓词，真正全量（"全部待办"入口）。
     * keyword 非空时模糊实例标题或发起人姓名。
     * 行键 INSTANCEID/NODEID(=CURRENTNODEID)/ARRIVETIME(=该批待办最早 CTIME)/TITLE/FLOWKEY/FLOWNAME/
     * STARTERKEY/STARTERNAME/VERSIONID/PORTALTYPES（大写）；
     * ASSIGNEE_NAMES=当前待办办理人姓名聚合（用户表缺失时回落登录名，逗号分隔）；
     * MY_TASK_ID=当前登录人在该实例的可办任务 id（无则 null）；CANHANDLE=是否存在本人待办（1/0）。
     */
    @Select("<script>SELECT B.ID AS INSTANCEID, B.TITLE AS TITLE, B.FLOWKEY AS FLOWKEY, "
            + "D.NAME AS FLOWNAME, B.STARTERKEY AS STARTERKEY, U.NAME AS STARTERNAME, "
            + "B.VERSIONID AS VERSIONID, D.PORTALTYPES AS PORTALTYPES, B.CURRENTNODEID AS NODEID, "
            + "MIN(A.CTIME) AS ARRIVETIME, "
            + "GROUP_CONCAT(DISTINCT COALESCE(AU.NAME, A.ASSIGNEEKEY) ORDER BY A.ASSIGNEEKEY SEPARATOR ',') AS ASSIGNEE_NAMES, "
            + "MAX(CASE WHEN A.ASSIGNEEKEY = #{currentUserKey} THEN A.ID END) AS MY_TASK_ID, "
            + "MAX(CASE WHEN A.ASSIGNEEKEY = #{currentUserKey} THEN 1 ELSE 0 END) AS CANHANDLE "
            + "FROM ${tableName} A "
            + "JOIN FLOW_INSTANCE B ON A.INSTANCEID = B.ID "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "LEFT JOIN FARM2_LOCAL_USER U ON B.STARTERKEY = U.LOGINNAME "
            + "LEFT JOIN FARM2_LOCAL_USER AU ON AU.LOGINNAME = A.ASSIGNEEKEY "
            + "WHERE A.STATE='1' AND B.STATE='1' AND B.DEBUG='0' "
            + "<if test='portalTypes != null'>AND ("
            + "<foreach collection='portalTypes' item='pt' separator=' OR '>"
            + "FIND_IN_SET(#{pt}, D.PORTALTYPES)</foreach>) </if>"
            + "<if test='excludePortalTypes != null'>AND NOT ("
            + "<foreach collection='excludePortalTypes' item='ept' separator=' OR '>"
            + "FIND_IN_SET(#{ept}, IFNULL(D.PORTALTYPES,''))</foreach>) </if>"
            + "<if test='keyword != null and keyword != \"\"'>"
            + " AND (B.TITLE LIKE #{keyword} OR U.NAME LIKE #{keyword}) </if>"
            + "GROUP BY B.ID, B.TITLE, B.FLOWKEY, D.NAME, B.STARTERKEY, U.NAME, B.VERSIONID, "
            + "D.PORTALTYPES, B.CURRENTNODEID, B.CTIME "
            + "ORDER BY ARRIVETIME DESC, INSTANCEID DESC LIMIT #{offset}, #{limit}</script>")
    java.util.List<java.util.Map<String, Object>> pagePortalTodos(
            @Param("tableName") String tableName,
            @Param("portalTypes") java.util.Collection<String> portalTypes,
            @Param("excludePortalTypes") java.util.Collection<String> excludePortalTypes,
            @Param("keyword") String keyword,
            @Param("offset") int offset,
            @Param("limit") int limit,
            @Param("currentUserKey") String currentUserKey);

    /** 门户全员待办实例数（同 pagePortalTodos 谓词，COUNT DISTINCT 实例，include/exclude/全量三模式）。 */
    @Select("<script>SELECT COUNT(DISTINCT B.ID) FROM ${tableName} A "
            + "JOIN FLOW_INSTANCE B ON A.INSTANCEID = B.ID "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "LEFT JOIN FARM2_LOCAL_USER U ON B.STARTERKEY = U.LOGINNAME "
            + "WHERE A.STATE='1' AND B.STATE='1' AND B.DEBUG='0' "
            + "<if test='portalTypes != null'>AND ("
            + "<foreach collection='portalTypes' item='pt' separator=' OR '>"
            + "FIND_IN_SET(#{pt}, D.PORTALTYPES)</foreach>) </if>"
            + "<if test='excludePortalTypes != null'>AND NOT ("
            + "<foreach collection='excludePortalTypes' item='ept' separator=' OR '>"
            + "FIND_IN_SET(#{ept}, IFNULL(D.PORTALTYPES,''))</foreach>) </if>"
            + "<if test='keyword != null and keyword != \"\"'>"
            + " AND (B.TITLE LIKE #{keyword} OR U.NAME LIKE #{keyword}) </if>"
            + "</script>")
    int countPortalTodos(@Param("tableName") String tableName,
                         @Param("portalTypes") java.util.Collection<String> portalTypes,
                         @Param("excludePortalTypes") java.util.Collection<String> excludePortalTypes,
                         @Param("keyword") String keyword);

    /**
     * 门户在途实例分页（行维度=去重实例，与徽章 COUNT DISTINCT 同源同值）。
     * EXISTS 保证实例当前存在 STATE=1 人工待办（停在自动节点的不列）；
     * CURRENTTASKID 由子查询直接带出（当前节点任务优先、CTIME 倒序取一）。
     * 行键 INSTANCEID/TITLE/FLOWKEY/FLOWNAME/STARTERKEY/STARTERNAME/NODEID(=CURRENTNODEID)/
     * STARTTIME/VERSIONID/PORTALTYPES/CURRENTTASKID。
     * 列表是全员全景（不按办理人过滤），但办理能力按人判定：
     * CANHANDLE=当前登录人是否为该实例任一在途待办办理人（1/0，currentUserKey 为空恒 0）；
     * MY_TASK_ID=本人在该实例的可办任务 id（无则 null）——前端据此决定"办理"还是"详情"，
     * 杜绝把他人任务 id 交给办理窗、点了才报"待办不存在或已不属于您"。
     */
    @Select("<script>SELECT B.ID AS INSTANCEID, B.TITLE AS TITLE, B.FLOWKEY AS FLOWKEY, "
            + "D.NAME AS FLOWNAME, B.STARTERKEY AS STARTERKEY, U.NAME AS STARTERNAME, "
            + "B.CURRENTNODEID AS NODEID, B.CTIME AS STARTTIME, B.VERSIONID AS VERSIONID, "
            + "D.PORTALTYPES AS PORTALTYPES, "
            + "(SELECT A2.ID FROM ${tableName} A2 WHERE A2.INSTANCEID = B.ID AND A2.STATE='1' "
            + "ORDER BY (A2.NODEID = B.CURRENTNODEID) DESC, A2.CTIME DESC LIMIT 1) AS CURRENTTASKID, "
            + "(SELECT A4.ID FROM ${tableName} A4 WHERE A4.INSTANCEID = B.ID AND A4.STATE='1' "
            + "AND A4.ASSIGNEEKEY = #{currentUserKey} "
            + "ORDER BY (A4.NODEID = B.CURRENTNODEID) DESC, A4.CTIME DESC LIMIT 1) AS MY_TASK_ID, "
            + "IF(EXISTS(SELECT 1 FROM ${tableName} A3 WHERE A3.INSTANCEID = B.ID AND A3.STATE='1' "
            + "AND A3.ASSIGNEEKEY = #{currentUserKey}), 1, 0) AS CANHANDLE "
            + "FROM FLOW_INSTANCE B "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "LEFT JOIN FARM2_LOCAL_USER U ON B.STARTERKEY = U.LOGINNAME "
            + "WHERE B.STATE='1' AND B.DEBUG='0' "
            + "AND EXISTS (SELECT 1 FROM ${tableName} A WHERE A.INSTANCEID = B.ID AND A.STATE='1') AND ("
            + "<foreach collection='portalTypes' item='pt' separator=' OR '>"
            + "FIND_IN_SET(#{pt}, D.PORTALTYPES)</foreach>) "
            + "<if test='keyword != null and keyword != \"\"'>"
            + " AND (B.TITLE LIKE #{keyword} OR U.NAME LIKE #{keyword}) </if>"
            + "ORDER BY B.CTIME DESC LIMIT #{offset}, #{limit}</script>")
    java.util.List<java.util.Map<String, Object>> pagePortalInstances(
            @Param("tableName") String tableName,
            @Param("portalTypes") java.util.Collection<String> portalTypes,
            @Param("keyword") String keyword,
            @Param("offset") int offset,
            @Param("limit") int limit,
            @Param("currentUserKey") String currentUserKey);

    /** 门户在途实例数（同 pagePortalInstances 谓词）。 */
    @Select("<script>SELECT COUNT(*) FROM FLOW_INSTANCE B "
            + "JOIN FLOW_DEFINE D ON B.FLOWKEY = D.FLOWKEY "
            + "LEFT JOIN FARM2_LOCAL_USER U ON B.STARTERKEY = U.LOGINNAME "
            + "WHERE B.STATE='1' AND B.DEBUG='0' "
            + "AND EXISTS (SELECT 1 FROM ${tableName} A WHERE A.INSTANCEID = B.ID AND A.STATE='1') AND ("
            + "<foreach collection='portalTypes' item='pt' separator=' OR '>"
            + "FIND_IN_SET(#{pt}, D.PORTALTYPES)</foreach>) "
            + "<if test='keyword != null and keyword != \"\"'>"
            + " AND (B.TITLE LIKE #{keyword} OR U.NAME LIKE #{keyword}) </if>"
            + "</script>")
    int countPortalInstances(@Param("tableName") String tableName,
                             @Param("portalTypes") java.util.Collection<String> portalTypes,
                             @Param("keyword") String keyword);
}
