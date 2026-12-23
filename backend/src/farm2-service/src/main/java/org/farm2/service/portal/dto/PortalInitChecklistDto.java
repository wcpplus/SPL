package org.farm2.service.portal.dto;

import lombok.Data;

/**
 * HR 门户"初始化清单"卡数据（v0.21 首次登录引导）：
 * 五项初始化检测，全部 ready 时前端隐藏卡片。
 */
@Data
public class PortalInitChecklistDto {
    /** 机构≥2（建了真实机构树） */
    private boolean orgReady;
    /** 启用岗位≥1 */
    private boolean positionReady;
    /** 启用用户≥2（导入了员工） */
    private boolean empReady;
    /** 当前有效汇报关系≥1（审批链可推导） */
    private boolean managerReady;
    /** 已配业务类型的流程数（PORTALTYPES 命中 onboard/regular/leave 的类数） */
    private int flowsInstalled;
    /** 门户业务类型总数（固定 3：入职/转正/离职） */
    private int flowsTotal;
    /** 启用中的事件消息规则数（默认通知规则） */
    private int msgRules;

    /** 模板包视为就绪：3 类业务类型流程全配齐且默认消息规则≥1 */
    public boolean isTemplateReady() {
        return flowsInstalled >= flowsTotal && msgRules >= 1;
    }

    public boolean isAllReady() {
        return orgReady && positionReady && empReady && managerReady && isTemplateReady();
    }
}
