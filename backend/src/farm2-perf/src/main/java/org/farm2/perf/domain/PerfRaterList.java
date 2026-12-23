package org.farm2.perf.domain;

import lombok.Data;

/**
 * 360 周期候选名单：启动时按 360 组范围逐 sheet 冻结。
 * 对应表 perf_rater_list。LSTATE 状态机（P4-详设 §3.10/§6.3.1）：
 * ①PICKMODE=1 全员档（N 空）：候选恒 1（待发卷），非回避即发卷；
 * ②PICKMODE=1 抽样档（N 非空）：候选&gt;N 时启动确定性抽样（种子=cycleId+sheetId+groupId），
 *   中签置 2、未中签置 3（系统行只读）；候选≤N 不抽签保留态 1；人工撤销回避统一回态 1。
 *   直发档两形态发卷口径统一：态 1/2 均发卷、态 3 排除（ResolveContext.selectedOf）；
 * ③PICKMODE=2：候选=1，HR 勾定置 2，开窗只取 2（态 1=未圈定不发卷）。
 *
 * @author farm2-perf
 */
@Data
public class PerfRaterList {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1；回避/选中走 LSTATE） */
    private String state;
    /** 所属周期 */
    private String cycleid;
    /** 所属考核表（名单按被评人逐表冻结） */
    private String sheetid;
    /** 360 评价人组 ID */
    private String ratergroupid;
    /** 候选人 loginname（排除本人/离职/停用后冻结） */
    private String candidatekey;
    /** 候选人姓名冗余 */
    private String candname;
    /** 名单态：1候选有效、2选中（中签/圈定）、3回避（开窗取人排除） */
    private String lstate;
    /** 回避原因（置 3 必填） */
    private String reason;
    /** 圈定/回避操作人 loginname */
    private String auditkey;
    /** 圈定/回避操作时间 */
    private String audittime;
}
