package org.farm2.hr.flow;

import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 转正业务动作（HR_REGULARIZE）：写转正事件。
 * 底层校验：已入职、未转正、未离职、有有效主岗、日期不早于入职。
 *
 * @author SPL
 */
@Component
public class HrRegularizeBizActionHandler extends AbstractLifecycleBizAction {

    public static final String ACTION_KEY = "HR_REGULARIZE";

    public HrRegularizeBizActionHandler(HrEmpLifecycleServiceInter lifecycleService) {
        super(lifecycleService);
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    protected String eventCode() {
        return "2";
    }

    @Override
    public String getTitle() {
        return "转正";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        return baseParams();
    }

    @Override
    protected HrEmpLifecycle doAction(FlowBizActionContext ctx, String userkey,
                                      String eventdate, String note) {
        LifecycleRegularizeDto dto = new LifecycleRegularizeDto();
        dto.setUserkey(userkey);
        dto.setEventdate(eventdate);
        dto.setNote(note);
        return lifecycleService.regularize(dto);
    }
}
