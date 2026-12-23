package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 离职业务动作（HR_LEAVE）：结束任职与汇报关系、停用账号、写离职事件。
 *
 * @author SPL
 */
@Component
public class HrLeaveBizActionHandler extends AbstractLifecycleBizAction {

    public static final String ACTION_KEY = "HR_LEAVE";

    public HrLeaveBizActionHandler(HrEmpLifecycleServiceInter lifecycleService) {
        super(lifecycleService);
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    protected String eventCode() {
        return "3";
    }

    @Override
    public String getTitle() {
        return "离职";
    }

    @Override
    public List<org.farm2.flow.node.FlowBizActionParam> getParams() {
        return baseParams();
    }

    @Override
    protected HrEmpLifecycle doAction(FlowBizActionContext ctx, String userkey,
                                      String eventdate, String note) {
        LifecycleLeaveDto dto = new LifecycleLeaveDto();
        dto.setUserkey(userkey);
        dto.setEvent("3");
        dto.setEventdate(eventdate);
        dto.setNote(note);
        return lifecycleService.leave(dto);
    }
}
