package org.farm2.perf.dto.confirm;

import lombok.Data;

/**
 * 095「我的绩效」列表查询入参（F1b D-68 混排；F4 起按周期状态分档）。
 * 一个列表混排"我要本人确认的"和"我当上级要复核的"，不做页签；
 * 待办类型由前端按行 OBJKEY/MGRKEY 与登录人比对派生，服务端不分视图。
 *
 * @author farm2-perf
 */
@Data
public class ConfirmTodoQuery {

    /** 周期 ID（可空=全部周期） */
    private String cycleid;
    /**
     * 范围：空/"normal"=绩效记录（周期 CSTATE∈1~7，默认，含未结束与已发布）；
     * "stopped"=已停止（周期 CSTATE=8）。
     * 两档均保留"被考核人或直属上级"身份范围，待签字不再做筛选维度，由行标签与 SSTATE 置顶表达。
     */
    private String scope;
    /** 关键字（被考核人姓名/周期名，富化后服务端内存过滤，范式同 etask /mine） */
    private String keyword;
    private Integer page;
    private Integer pagesize;
}
