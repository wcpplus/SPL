package org.farm2.hr.flow;

import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 入职业务动作（HR_ONBOARD）：写入职事件，可选同事务定岗。
 * 岗位经编码解析并取其所属机构；无岗入职须显式给机构。
 *
 * @author SPL
 */
@Component
public class HrOnboardBizActionHandler extends AbstractLifecycleBizAction {

    public static final String ACTION_KEY = "HR_ONBOARD";

    private final HrPositionServiceInter positionService;

    public HrOnboardBizActionHandler(HrEmpLifecycleServiceInter lifecycleService,
                                     HrPositionServiceInter positionService) {
        super(lifecycleService);
        this.positionService = positionService;
    }

    @Override
    public String getActionKey() {
        return ACTION_KEY;
    }

    @Override
    protected String eventCode() {
        return "1";
    }

    @Override
    public String getTitle() {
        return "入职";
    }

    @Override
    public String getDescription() {
        return "办理员工入职（可同步定岗），写入生命周期台账";
    }

    @Override
    public List<FlowBizActionParam> getParams() {
        List<FlowBizActionParam> params = new ArrayList<>(baseParams());
        params.add(new FlowBizActionParam("positioncode", false, FlowVariableType.POSITION,
                "入职岗位编码（选填；填写则同事务定岗并取岗位机构）"));
        params.add(new FlowBizActionParam("orgid", false, FlowVariableType.ORG,
                "入职机构（无岗入职必填；与岗位同填时须与岗位机构一致）"));
        return params;
    }

    @Override
    protected HrEmpLifecycle doAction(FlowBizActionContext ctx, String userkey,
                                      String eventdate, String note) {
        Object codeRaw = ctx.getParams().get("positioncode");
        String positioncode = codeRaw == null ? "" : String.valueOf(codeRaw).trim();
        Object orgRaw = ctx.getParams().get("orgid");
        String orgid = orgRaw == null ? "" : String.valueOf(orgRaw).trim();

        String positionid = null;
        String onboardOrg;
        if (!positioncode.isEmpty()) {
            //编码→岗位（须传编码而非岗位 ID）
            HrPosition position = positionService.getByCode(positioncode);
            if (position == null) {
                throw new RuntimeException("岗位编码不存在（需传编码而非岗位 ID）:" + positioncode);
            }
            positionid = position.getId();
            onboardOrg = position.getOrgid();
            //同填 orgid 时必须与岗位机构一致
            if (!orgid.isEmpty() && !orgid.equals(onboardOrg)) {
                throw new RuntimeException("入职机构与岗位所属机构不一致：岗位机构 " + onboardOrg);
            }
        } else {
            onboardOrg = orgid;
            if (onboardOrg.isEmpty()) {
                throw new RuntimeException("入职需指定岗位或入职机构，二者不能都为空");
            }
        }

        LifecycleOnboardDto dto = new LifecycleOnboardDto();
        dto.setUserkey(userkey);
        dto.setOrgid(onboardOrg);
        dto.setEventdate(eventdate);
        dto.setPositionid(positionid);
        dto.setChangetype("1");
        dto.setNote(note);
        return lifecycleService.onboard(dto);
    }
}
