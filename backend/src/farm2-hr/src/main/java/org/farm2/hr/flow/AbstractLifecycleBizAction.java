package org.farm2.hr.flow;

import org.farm2.flow.enums.FlowVariableType;
import org.farm2.flow.node.FlowBizActionContext;
import org.farm2.flow.node.FlowBizActionHandler;
import org.farm2.flow.node.FlowBizActionOutput;
import org.farm2.flow.node.FlowBizActionParam;
import org.farm2.flow.node.FlowBizActionResult;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.tools.time.FarmTimeTool;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 员工生命周期业务动作基类（入职/转正/离职/退休共用）：
 * 统一日期口径、重入跳过、事件 ID 输出、台账来源 note。
 *
 * @author SPL
 */
public abstract class AbstractLifecycleBizAction implements FlowBizActionHandler {

    protected final HrEmpLifecycleServiceInter lifecycleService;

    protected AbstractLifecycleBizAction(HrEmpLifecycleServiceInter lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    /** 动作标识 HR_ONBOARD/HR_REGULARIZE/HR_LEAVE/HR_RETIRE */
    @Override
    public abstract String getActionKey();

    /** 生命周期事件码：1入职/2转正/3离职/4退休 */
    protected abstract String eventCode();

    /** 动作中文名 */
    @Override
    public abstract String getTitle();

    /** 子类的实际办理（调用 lifecycleService 对应方法） */
    protected abstract HrEmpLifecycle doAction(FlowBizActionContext ctx,
                                               String userkey, String eventdate, String note);

    @Override
    public String getGroup() {
        return "人事管理";
    }

    @Override
    public String getDescription() {
        return "员工" + getTitle() + "办理";
    }

    @Override
    public List<FlowBizActionOutput> getOutputs() {
        return List.of(new FlowBizActionOutput(getActionKey() + ".eventId",
                FlowVariableType.STRING, "生命周期事件台账 ID"));
    }

    /** 公共参数：目标员工必填、办理日期选填（空=执行当天） */
    protected List<FlowBizActionParam> baseParams() {
        return List.of(
                new FlowBizActionParam("userkey", true, FlowVariableType.USER, "目标员工登录名"),
                new FlowBizActionParam("eventdate", false, FlowVariableType.STRING,
                        "办理日期 yyyyMMdd；留空=执行当天"));
    }

    @Override
    public FlowBizActionResult execute(FlowBizActionContext ctx) {
        String userkey = String.valueOf(ctx.getParams().get("userkey"));
        String note = "流程自动办理，实例:" + ctx.getInstanceId();
        Object rawDate = ctx.getParams().get("eventdate");
        String eventdate = resolveEventDate(rawDate);

        //重入判断：同类型事件已存在
        HrEmpLifecycle existing = lifecycleService.findActiveEvent(userkey, eventCode());
        if (existing != null) {
            //日期+来源(同实例 note)均一致=崩溃重入，跳过；否则视为重复办理硬失败
            if (eventdate.equals(existing.getEventdate()) && note.equals(existing.getNote())) {
                return FlowBizActionResult.ok("「" + getTitle() + "」已办理，跳过重入",
                        output(existing));
            }
            throw new RuntimeException("员工已存在「" + getTitle() + "」记录，不能重复办理:" + userkey);
        }

        HrEmpLifecycle saved = doAction(ctx, userkey, eventdate, note);
        return FlowBizActionResult.ok("员工" + getTitle() + "办理完成", output(saved));
    }

    private Map<String, Object> output(HrEmpLifecycle event) {
        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put(getActionKey() + ".eventId", event.getId());
        return updates;
    }

    /**
     * 日期口径：空白（含清空后的 ""）→ 执行当天；非空 trim 后必须 8 位数字且为真实日历日。
     */
    protected static String resolveEventDate(Object raw) {
        if (raw == null || String.valueOf(raw).isBlank()) {
            return FarmTimeTool.getTimeDate14().substring(0, 8);
        }
        String text = String.valueOf(raw).trim();
        if (!text.matches("^\\d{8}$")) {
            throw new RuntimeException("办理日期格式非法（须 8 位 yyyyMMdd）：" + text);
        }
        try {
            LocalDate.parse(text, java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException e) {
            throw new RuntimeException("办理日期不是有效日历日：" + text);
        }
        return text;
    }
}
