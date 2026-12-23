package org.farm2.perf.domain;

import lombok.Data;

/**
 * 结果运用规则（perf_rrule，P2-F7）。
 * <p>
 * 仅项目级（2026-10-30 P2-33 取消全局 ALL 层：无 027 菜单/无 manageAll 权限点）。
 * 语义：某项目中，被考核人拿到 GRADE 等次并满足触发条件（当次/连续 N 次/累计 N 次）时，
 * P5 结果执行发出 ACTIONTYPE 指定的系统事件，载荷=PARASJSON 静态参数+运行期上下文。
 * <b>P2 只配置不发射</b>。
 *
 * @author farm2-perf
 */
@Data
public class PerfRrule {

    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属项目 ID（必属某项目，无 ALL） */
    private String projectid;
    /** 等次 key（项目等级 key，或固定 EXEMPT=不确定档次/豁免） */
    private String grade;
    /** 触发类型：1 当次、2 连续 N 次、3 累计 N 次 */
    private String triggertype;
    /** 触发次数 N（类型 2/3 必填≥1；类型 1 恒 NULL） */
    private Integer trignum;
    /** 动作=系统事件身份串 对象.动作（如 SYSTEM.NOTIFY；事件目录 POST /eventlog/cascade） */
    private String actiontype;
    /** 事件静态参数字面量 JSON（键∈所选事件 EventParamSpec，值统一字符串；无参数事件为 NULL） */
    private String parasjson;
    /** 位次（作用域=PROJECTID，项目内排序） */
    private Integer sortcode;
}
