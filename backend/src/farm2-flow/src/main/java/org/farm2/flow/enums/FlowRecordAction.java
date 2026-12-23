package org.farm2.flow.enums;

/**
 * 流转留痕动作（flow_record.ACTION；只追加）
 *
 * @author SPL
 */
public class FlowRecordAction {
    /** 发起 */
    public static final String START = "START";
    /** 办理提交（所点按钮 value 在决策变量 node.<节点ID>.result；本动作不区分同意/拒绝） */
    public static final String SUBMIT = "SUBMIT";
    /** 转交 */
    public static final String TRANSFER = "TRANSFER";
    /** 办结 */
    public static final String COMPLETE = "COMPLETE";
    /** 业务动作自动执行（BIZ_ACTION 节点；试运行干跑同此动作，comment 标注） */
    public static final String AUTO = "AUTO";
    /** 事件触发（EVENT_TRIGGER 节点正式运行；comment 记 OBJECT.ACTION） */
    public static final String EVENT = "EVENT";
    /** 定时等待到期（TIMER 节点；扫描器以 SYSTEM 合成上下文写入） */
    public static final String TIMER = "TIMER";
    /** 异常（候选人为空、无边可走、推进超步等） */
    public static final String ERROR = "ERROR";
    /** 管理员停止实例（STATE=4 取消终态） */
    public static final String CANCEL = "CANCEL";
    /** 管理员追加指派（当前节点增加执行人，原执行人保留） */
    public static final String APPEND = "APPEND";
}
