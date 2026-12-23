package org.farm2.perf.dto.etask;

import lombok.Data;

/**
 * 单元当前评价人回显行（D-50 指定/改派评价人小窗）。
 * 仅含在评真人票（待评 1/已交 2）：NONE 占位与已关闭票不是当前评价人，不进回显。
 * 管理处置场景（086 点码）显真名，不过匿名器；本 DTO 严禁下发员工面。
 *
 * @author farm2-perf
 */
@Data
public class UnitRaterView {

    /** 评价任务 ID */
    private String etaskId;
    /** 评价人登录名 */
    private String raterKey;
    /** 评价人姓名（缺失由装配层兜底登录名） */
    private String raterName;
    /** 任务态：1待评（可移除）/2已交（小窗灰色不可移除，须先退回） */
    private String tstate;
}
