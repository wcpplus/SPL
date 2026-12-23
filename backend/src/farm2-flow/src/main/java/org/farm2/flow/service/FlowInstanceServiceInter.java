package org.farm2.flow.service;

import org.farm2.flow.dto.FlowDraftDto;
import org.farm2.flow.dto.FlowInstanceSummaryDto;
import org.farm2.flow.dto.FlowStartDto;
import org.farm2.flow.dto.TestActionDecisionDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 流程实例服务（发起 / 我发起的 / 试运行）。
 *
 * @author SPL
 */
public interface FlowInstanceServiceInter {

    /** 发起流程（范围校验→表单重校验→建实例/上下文/留痕→引擎推进） */
    FlowInstanceSummaryDto start(FlowStartDto dto);

    /**
     * 试运行·准备：校验当前画布图 → 落「测试快照版本」(STATE='T') →
     * 返回 {snapshotId, form=启动节点表单树}（先填启动表单；不受发起范围限制）。
     */
    Map<String, Object> prepareTest(String defineid, FlowDraftDto draft);

    /**
     * 试运行·启动：用启动表单提交数据建 DEBUG=1 实例、写启动变量并推进；
     * 人工节点候选人强制为当前用户、不发站内消息。返回实例摘要。
     */
    FlowInstanceSummaryDto startTest(String snapshotId, Map<String, Object> startFormData);

    /** 放弃准备阶段：删除尚未建实例的测试快照 */
    void discardTestSnapshot(String snapshotId);

    /** 结束并清理试运行：删除该实例的任务/上下文/留痕/实例及测试快照版本 */
    void cleanupTest(String instanceId);

    /** 流程定义删除级联：物理删除该流程全部试运行（DEBUG=1）实例及关联数据（任务/变量/留痕/作业等） */
    void clearDebugInstances(String flowkey);

    /** 试运行状态：节点进度（含当前待办 taskId、待决业务动作 awaitingAction）；办理后面板据此刷新 */
    Map<String, Object> getTestStatus(String instanceId);

    /** 试运行·业务动作决策：对暂停节点指示结果（成功回写/失败/直接通过）并恢复推进 */
    FlowInstanceSummaryDto decideTestAction(TestActionDecisionDto dto);

    /** 试运行实例的上下文变量清单（vkey/vtype/vvalue，按 key 排序；仅 DEBUG 实例可查） */
    List<Map<String, Object>> getTestVariables(String instanceId);

    /** 当前用户可发起的流程清单（发起中心卡片；按发起范围过滤） */
    List<Map<String, Object>> getStartableFlows();

    /**
     * 门户直启：按业务类型（onboard/regular/leave）在当前用户可发起且已发布的流程中
     * 取第一个匹配（流程定义 PORTALTYPES 含该类型）；无匹配/越范围/未发布返回 null。
     */
    Map<String, Object> getStartableFlowByPortalType(String portalType);

    /** 某流程启动节点的发布表单树（发起弹窗渲染用；越范围调用拒） */
    FormTreeDto getStartForm(String flowkey);

    /** 发起前介绍数据（定义级 STARTINTRO 开关 + 名称/分类/描述/发布时间/发布版图；越范围调用拒） */
    Map<String, Object> getStartIntro(String flowkey);

    /** 我发起的实例分页列表 */
    DataResult getMine(DataQuery query);

    /** 我发起的实例轻量详情（基础信息 + 留痕时间线，节点名/操作人名已翻译） */
    Map<String, Object> getMineDetail(String id);

    /** 我已办的实例详情（归属校验=当前用户在该实例存在 STATE='2' 任务；装配同 getMineDetail） */
    Map<String, Object> getDoneDetail(String id);

    /** AI 执行快照懒拉（用户侧；归属=我发起或在该实例办过任务；返回快照元信息 + SNAPSHOT 解析对象） */
    Map<String, Object> getMineAiSnapshot(String snapshotId);

    //-------------------------------------------------------------------
    //实例管理中心（flowInstance.* 权限点后面的管理端能力；均排除 DEBUG 试运行实例）

    /**
     * 实例管理：全量实例分页列表（排除 DEBUG 试运行实例）。
     *
     * @param categoryid 非空按分类（含子孙）过滤
     * @param state      非空按实例 STATE 精确过滤（管理列表默认传 "1"=仅运行中；空=全部状态）
     */
    DataResult queryAdmin(DataQuery query, String categoryid, String state);

    /**
     * 管理端实例分页（支持门户业务类型预选）：portalType 非空时（onboard/regular/leave）
     * 翻译为 FLOWKEY 集合过滤（流程定义 PORTALTYPES 含该类型）；非法值抛运行时异常。
     */
    DataResult queryAdmin(DataQuery query, String categoryid, String state, String portalType);

    /**
     * 引用名称批量解析（免管理权限；表单只读回显用）：按登录名/岗位编码/机构 ID 批量取名称。
     *
     * @return {users:{loginname:name}, positions:{code:name}, orgs:{id:name}}；解析不到的键不放入
     */
    Map<String, Object> loadRefNames(java.util.List<String> userkeys,
                                    java.util.List<String> positioncodes,
                                    java.util.List<String> orgids);

    /**
     * 用户只读详情（登录态即可，无管理权限）：人工表单「用户详情」字段弹窗数据源。
     *
     * @param loginname 用户登录名
     * @return 只读详情（基础信息 + 当前任职 + 员工档案）；用户不存在返回 null
     */
    org.farm2.flow.dto.FlowUserDetailDto getUserDetail(String loginname);

    /** 实例管理：批量停止（逐条执行 stopInstance；不满足条件的跳过并记录原因） */
    Map<String, Object> batchStop(java.util.List<String> ids);

    /** 实例管理：批量删除（逐条执行 deleteInstance；运行中的跳过并记录原因） */
    Map<String, Object> batchDelete(java.util.List<String> ids);

    /** 实例管理：实例详情（基础信息 + 留痕时间线；无归属校验） */
    Map<String, Object> getAdminDetail(String id);

    /** 实例管理：AI 执行快照懒拉（无归属校验，权限由 Controller flowInstance.query 把守） */
    Map<String, Object> getAdminAiSnapshot(String snapshotId);

    /** 实例管理：实例上下文变量清单（vkey/vtype/vvalue，按 key 排序） */
    List<Map<String, Object>> getAdminVariables(String instanceId);

    /** 实例管理：停止实例（STATE=4 取消终态 + 全部待办作废 + CANCEL 留痕 + 通知发起人；不可逆） */
    void stopInstance(String instanceId);

    /** 实例管理：删除实例（仅非运行中：完成/取消/异常；任务/变量/留痕/实例 4 表物理删） */
    void deleteInstance(String instanceId);
}
