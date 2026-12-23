package org.farm2.perf.dto.etask;

import lombok.Data;

/**
 * 指定/改派评价人结果（D-50，集合编辑差量计数）。
 * 单事务整笔差量：撤除/新建/重开任一报错全部回滚，计数供前端提示与 e2e 断言。
 *
 * @author farm2-perf
 */
@Data
public class EtaskAssignResult {

    /** 本次新建真人评价任务数（目标人在该单元无任何存量票） */
    private int etaskAdded;
    /** 关闭任务重开数（目标人存量票为 TSTATE=4，4→1 重新开启） */
    private int etaskReopened;
    /** 本次撤除的待评真人任务数（TSTATE=1 物理窄删） */
    private int etaskRemoved;
    /** 本次撤除的 NONE 跳过占位数（补真人时占位必删，同单元 uk 只许一行占位） */
    private int placeholderRemoved;
    /** 联动收口的失败台账行数（FSTATE 1/2/3→2 已指派，含系统自动跳过死路打通） */
    private int failsSettled;
    /** 考核表表态推进数（2→3，幂等条件推进，常态 0 或 1） */
    private int sheetsAdvanced;
}
