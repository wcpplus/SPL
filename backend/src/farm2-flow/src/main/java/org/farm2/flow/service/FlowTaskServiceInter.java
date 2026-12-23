package org.farm2.flow.service;

import org.farm2.flow.dto.FlowInstanceSummaryDto;
import org.farm2.flow.dto.FlowTaskCompleteDto;
import org.farm2.flow.dto.FlowTransferDto;
import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.flow.dto.TaskFormDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 人工任务服务（待办 / 办理表单装配 / 办理 / 转交）。
 *
 * @author SPL
 */
public interface FlowTaskServiceInter {

    /** 当前用户待办分页列表（行含实例标题、流程名、节点名） */
    DataResult getTodo(DataQuery query);

    /** 当前用户已办分页列表（STATE='2' 按任务归属人；行含实例标题、流程名、节点名、决策、意见） */
    DataResult getDone(DataQuery query);

    /** 办理窗装配（发布表单树 + 预填模型 + 办理按钮 + 转交标记） */
    TaskFormDto getTaskForm(String taskid);

    /** 办理完成（并发抢占→可编辑字段重校验/写上下文→决策变量→引擎推进） */
    FlowInstanceSummaryDto complete(FlowTaskCompleteDto dto);

    /** 转交（原任务保留 TRANSFER 轨迹，受让人产生新待办并通知） */
    void transfer(FlowTransferDto dto);

    /**
     * 全员在途申请单数（HR 门户驾驶舱"今日 HR 待办"分组用，不按办理人过滤）：
     * 指定业务分组（flow_biztype.TYPEKEY，见 {@link org.farm2.flow.service.FlowBiztypeServiceInter}）下，
     * 流程定义已启用、实例运行中且非试运行、当前仍存在待办任务的去重实例数。
     *
     * @param portalType 业务分组 key（如 onboard/regular/leave）；不存在的 key 抛运行时异常，禁用分组返 0
     */
    int countActiveInstancesByPortalType(String portalType);

    /**
     * "其他流程"兜底组在途申请单数：未打任何内置 HR 业务标签（PORTALTYPES 为空或不含
     * onboard/regular/leave）的启用定义下，实例运行中且非试运行、当前仍存在待办任务的去重实例数。
     */
    int countActiveInstancesOther();

    /**
     * 门户全员待办分页（HR 视图弹窗，不按办理人过滤）：行维度=待办任务
     * （会签/或签一单多行），谓词与 {@link #countActiveInstancesByPortalType} 同源；
     * portalType 有值=单类型；两者皆空=不加类型过滤的真全量（"全部待办"入口）；
     * otherOnly=true=其他流程反选（与 portalType 互斥，同传抛运行时异常）；
     * 非法 portalType 抛运行时异常；keyword 模糊实例标题/发起人姓名。
     * 行大写键 TASKID/INSTANCEID/NODEID/NODENAME/ARRIVETIME/TITLE/FLOWNAME/STARTERKEY/STARTERNAME/
     * VERSIONID/PORTALTYPES。
     */
    DataResult pagePortalTodos(PortalFlowPageQuery query);

    /**
     * 门户在途实例分页（行=去重实例，与徽章计数同源同值；仅列当前存在人工待办的实例）。
     * 行大写键 INSTANCEID/TITLE/FLOWNAME/STARTERKEY/STARTERNAME/NODEID/NODENAME/STARTTIME/
     * VERSIONID/PORTALTYPES/CURRENTTASKID（当前节点任务优先、CTIME 倒序取一，无则 null）。
     */
    DataResult pagePortalInstances(PortalFlowPageQuery query);

    //-------------------------------------------------------------------
    //实例管理中心（flowInstance.* 权限点后面的管理端能力）

    /** 实例管理：实例全部任务（节点/执行人[含姓名]/状态/时间，按创建时间升序） */
    java.util.List<java.util.Map<String, Object>> getInstanceTasks(String instanceId);

    /** 实例管理：追加指派（当前节点增加执行人，原执行人保留；APPEND 留痕 + 站内通知） */
    void appendAssignee(String taskid, java.util.List<String> userkeys);

    /** 实例管理：办理窗装配（代位模式，不做归属校验；配合 completeOnBehalf） */
    TaskFormDto getTaskFormOnBehalf(String taskid);

    /** 实例管理：代位办理（管理员直接完成他人待办；留痕 SUBMIT 记管理员 + 【管理员代位】备注） */
    FlowInstanceSummaryDto completeOnBehalf(FlowTaskCompleteDto dto);

    /** 我已办的·任务快照（归属校验：任务 STATE='2' 且 ASSIGNEEKEY=当前用户；排除试运行实例） */
    String getDoneSnapshot(String taskid);

    /** 实例管理·任务快照（无归属校验；权限由 Controller flowInstance.query 把守） */
    String getAdminTaskSnapshot(String taskid);
}
