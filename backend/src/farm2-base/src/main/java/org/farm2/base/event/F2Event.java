package org.farm2.base.event;

import lombok.Data;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 事件
 * <p>
 * 事件触发（Builder）：
 * Farm2Events.builder(F2EObjectT.FILE, fileid, F2EActionT.SUBMIT_FILE).emit();
 *
 * @see F2EventBuilder
 */
@Data
public class F2Event {
    F2EObject obj;
    F2EAction action;
    /**
     * 事件主题：列表展示与通知标题默认值
     */
    String subject;
    /**
     * 事件描述：事件详情与通知正文默认值，可含占位符
     */
    String content;
    /**
     * 类型化业务参数
     */
    List<F2EParam> params;
    /**
     * internal 技术属性（不渲染、不进模板、不在管理界面展示）
     */
    Map<String, String> internals;
    /**
     * 事件携带的接收人名单（登录名）：业务发射时一次性指定的路由数据，
     * 配合 SkcEmsgReceiverTypeEnum.EVENT_RECEIVERS 使用。
     * 不落审计库、不进模板、不进管理界面；null=本事件未携带名单。
     * final + List.copyOf 构成"引用+内容"双不可变，事件 fan-out 多车道并发只读安全。
     */
    final List<String> receiverKeys;
    /**
     * 运行时标记：审计行是否已在业务事务内同步写入（异步日志处理器据此跳过）
     */
    boolean auditWritten;

    /**
     * 旧 6 参构造器保留：全库既有调用点零改动，未携带名单时 receiverKeys=null。
     */
    public F2Event(F2EObject obj, F2EAction action, String subject, String content,
                   List<F2EParam> params, Map<String, String> internals) {
        this(obj, action, subject, content, params, internals, null);
    }

    public F2Event(F2EObject obj, F2EAction action, String subject, String content,
                   List<F2EParam> params, Map<String, String> internals, List<String> receiverKeys) {
        this.obj = obj;
        this.action = action;
        this.subject = subject;
        this.content = content;
        this.params = params;
        this.internals = internals;
        this.receiverKeys = receiverKeys;
    }

    /**
     * 主题缺省由"对象类型标题·动作标题"生成，保证任何事件落日志都有可读主题
     */
    public String getSubjectOrDefault() {
        if (StringUtils.isNotBlank(subject)) {
            return subject;
        }
        return obj.getType().getTitle() + "·" + action.getType().getTitle();
    }

    /**
     * 获取 internal 技术属性
     */
    public String getInternal(String key) {
        return internals == null ? null : internals.get(key);
    }

    public String toString() {
        return obj.getType().getTitle() + "_" + action.getType().getTitle();
    }

    public String getObjUserKey() {
        if (getObj() != null && getObj().getOperator() != null) {
            return getObj().getOperator().getUserKey();
        } else {
            return null;
        }
    }

    public String getActionUserKey() {
        if (getAction() != null && getAction().getOperator() != null) {
            return getAction().getOperator().getUserKey();
        } else {
            return null;
        }
    }
}
