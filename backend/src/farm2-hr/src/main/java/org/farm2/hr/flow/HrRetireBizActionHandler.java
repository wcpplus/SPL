package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 退休业务动作（HR_RETIRE）：结束任职与汇报关系、停用账号、写退休事件。
 *
 * @author SPL
 */
@Component
public class HrRetireBizActionHandler extends AbstractLifecycleBizAction {

    public static final String ACTION_KEY = "HR_RETIRE";

    public HrRetireBizActionHandler(HrEmpLifecycleServiceInter lifecycleService) {
        super(lifecycleService);
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    protected String eventCode() {
        return "4";
    }

    @Override
    public String getTitle() {
        return "退休";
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
        dto.setEvent("4");
        dto.setEventdate(eventdate);
        dto.setNote(note);
        return lifecycleService.leave(dto);
    }
}
