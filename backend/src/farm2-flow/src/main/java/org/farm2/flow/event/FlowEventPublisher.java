package org.farm2.flow.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.F2EParam;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 工作流事件统一发布器（farm2-flow 内唯一的事件出口）。
 * <p>
 * 取代原先散落在引擎/待办服务/实例服务中的站内消息直连：流程只负责"事件发生"，
 * 站内通知由"事件消息注册"配置规则触发。
 * <ul>
 *   <li>{@link F2EActionT#WAIT_USER}：动作执行人=待办执行人，规则接收人选"事件触发者"；
 *       待办来源（新到/追加/转交）用参数 source 区分；</li>
 *   <li>{@link F2EActionT#FINISH}：动作执行人=发起人，携带最后办理人与完结结果文本（参数内收敛长度）；</li>
 *   <li>{@link F2EActionT#STOP}：对象属主=发起人，规则接收人选"对象作者"；</li>
 *   <li>{@link F2EActionT#ABORT}：流程异常终结（确定性致命/重试超限/版本加载失败），对象属主=发起人，
 *       参数 trigger 为触发作业操作人（可能为 SYSTEM，不设动作执行人）；试运行实例不发。</li>
 * </ul>
 * 发布失败仅告警，不阻断业务（沿用原通知语义）。
 *
 * @author SPL
 */
@Component
@Slf4j
public class FlowEventPublisher {

    /** 待办来源：流程新推进到人工节点 */
    public static final String SOURCE_NEW = "NEW";
    /** 待办来源：管理员追加指派 */
    public static final String SOURCE_APPEND = "APPEND";
    /** 待办来源：他人转交 */
    public static final String SOURCE_TRANSFER = "TRANSFER";

    @Autowired
    private LocalUserServiceInter localUserService;

    /**
     * 人工待办事件（新到/追加/转交共用）。
     *
     * @param instance 流程实例
     * @param nodeTitle 人工节点名称
     * @param assignee 待办执行人登录名（动作执行人）
     * @param source   来源码 SOURCE_*
     * @param taskId   待办任务 ID
     */
    public void todo(FlowRuntimeInstance instance, String nodeTitle, String assignee,
                     String source, String taskId) {
        try {
            String starterKey = nz(instance.getStarterkey());
            String starterName = resolveUserName(starterKey);
            Farm2Events.builder(F2EObjectT.FLOW_INSTANCE, instance.getId(), F2EActionT.WAIT_USER)
                    .subject(instance.getTitle())
                    .content(buildTodoContent(source, nodeTitle, instance.getTitle()))
                    .text("source", nz(source))
                    .text("starter", starterKey)
                    .text("starter_name", starterName)
                    .text("node_title", nz(nodeTitle))
                    .text("task_id", nz(taskId))
                    .operatorLoginName(assignee)
                    .objectOwner(starterKey)
                    .emit();
        } catch (Exception e) {
            log.warn("人工待办事件发布失败，不阻断办理: assignee={} source={} node={} {}",
                    assignee, source, nodeTitle, e.getMessage());
        }
    }

    /**
     * 流程完结事件（正常办结，通知发起人）。
     *
     * @param finisherKey 最后节点的实际办理人登录名
     * @param resultText  结束节点结果文本（可空）
     */
    public void finished(FlowRuntimeInstance instance, String finisherKey, String resultText) {
        try {
            String starterKey = nz(instance.getStarterkey());
            String finisher = nz(finisherKey);
            String finisherName = resolveUserName(finisher);
            //空白与 null 同口径：无结果文本
            boolean hasResult = StringUtils.isNotBlank(resultText);
            StringBuilder content = new StringBuilder("您发起的流程「")
                    .append(nz(instance.getTitle())).append("」已完成办理。");
            if (hasResult) {
                //正文可容纳更长文本（build 截到 2000）
                content.append("办理结果：").append(resultText);
            }
            Farm2Events.builder(F2EObjectT.FLOW_INSTANCE, instance.getId(), F2EActionT.FINISH)
                    .subject(instance.getTitle())
                    .content(content.toString())
                    .text("finisher", finisher)
                    .text("finisher_name", finisherName)
                    //参数硬上限 512：超长收敛为截断摘要，避免整个事件被参数校验丢弃
                    .text("result_text", hasResult ? toParamResult(resultText) : "NONE")
                    //动作执行人=发起人（接收人选"事件触发者"）
                    .operatorLoginName(starterKey)
                    .objectOwner(starterKey)
                    .emit();
        } catch (Exception e) {
            log.warn("流程完结事件发布失败，不阻断办结: instance={} {}",
                    instance.getId(), e.getMessage());
        }
    }

    /**
     * 完结结果收敛为事件参数（上限 {@link org.farm2.base.event.F2EParam#MAX_VALUE_LENGTH}）。
     * 超长时截断并加标记；完整文本已放入事件正文。
     */
    private String toParamResult(String result) {
        if (result.length() <= F2EParam.MAX_VALUE_LENGTH) {
            return result;
        }
        String marker = "…(已截断)";
        return result.substring(0, F2EParam.MAX_VALUE_LENGTH - marker.length()) + marker;
    }

    /**
     * 流程终止事件（通知发起人）。
     */
    public void stopped(FlowRuntimeInstance instance) {
        try {
            String starterKey = nz(instance.getStarterkey());
            Farm2Events.builder(F2EObjectT.FLOW_INSTANCE, instance.getId(), F2EActionT.STOP)
                    .subject(instance.getTitle())
                    .content("您发起的流程「" + nz(instance.getTitle()) + "」已被停止（取消）。")
                    .objectOwner(starterKey)
                    .emit();
        } catch (Exception e) {
            log.warn("流程终止事件发布失败，不阻断停止: instance={} {}",
                    instance.getId(), e.getMessage());
        }
    }

    /**
     * 流程异常终结事件（实例被置异常态；试运行实例由调用方判定不发）。
     *
     * @param instance    流程实例
     * @param triggerKey  触发作业操作人登录名（发起人/办理人/SYSTEM，可空）
     * @param fromNodeId  失败起始节点 ID（可空）
     * @param toNodeId    失败目标节点 ID（可空）
     * @param reason      异常原因（完整文本进正文，参数按 512 收敛）
     */
    public void aborted(FlowRuntimeInstance instance, String triggerKey,
                        String fromNodeId, String toNodeId, String reason) {
        try {
            String starterKey = nz(instance.getStarterkey());
            //正文给人看：空原因不用 NONE 占位；参数侧仍按 NONE 口径收敛
            String displayReason = StringUtils.isBlank(reason) ? "未提供具体原因" : reason;
            String content = "您发起的流程「" + nz(instance.getTitle())
                    + "」异常终止，未能继续办理。原因：" + displayReason + "。请联系管理员处理。";
            Farm2Events.builder(F2EObjectT.FLOW_INSTANCE, instance.getId(), F2EActionT.ABORT)
                    .subject(instance.getTitle())
                    .content(content)
                    .text("trigger", nz(triggerKey))
                    .text("from_node", nz(fromNodeId))
                    .text("to_node", nz(toNodeId))
                    .text("error_reason", toParamResult(StringUtils.defaultIfBlank(reason, "NONE")))
                    //不设动作执行人（trigger 可能是 SYSTEM）；接收人按"对象作者"=发起人或指定角色路由
                    .objectOwner(starterKey)
                    .emit();
        } catch (Exception e) {
            log.warn("流程异常终结事件发布失败，不阻断异常收口: instance={} {}",
                    instance.getId(), e.getMessage());
        }
    }

    /** 待办正文按来源分措辞 */
    private String buildTodoContent(String source, String nodeTitle, String instanceTitle) {
        String node = nz(nodeTitle);
        String title = nz(instanceTitle);
        String prefix;
        if (SOURCE_APPEND.equals(source)) {
            prefix = "管理员将您追加为流程执行人：";
        } else if (SOURCE_TRANSFER.equals(source)) {
            prefix = "有一条待办转交给您：";
        } else {
            prefix = "您有新的待办任务：";
        }
        return prefix + node + "（" + title + "），请前往待办中心办理。";
    }

    /** 解析用户姓名；查不到回退登录名 */
    private String resolveUserName(String loginName) {
        LocalUser user = localUserService.getLocalUserByLoginName(loginName, true);
        return user != null && user.getName() != null ? user.getName() : loginName;
    }

    private String nz(String value) {
        return value == null ? "NONE" : value;
    }
}
