package org.farm2.base.event;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.tools.time.FarmTimeTool;

/**
 * 事件行为：动作类型 + 操作人 + 发生时间
 */
@Data
@NoArgsConstructor
public class F2EAction {
    private F2EActionT type;
    private F2EUser operator;
    private String time;

    /**
     * 操作人取当前线程用户
     */
    public F2EAction(F2EActionT farm2EventActionType) {
        init(farm2EventActionType, FarmUserContextLoader.getCurrentUser());
    }

    /**
     * 显式指定操作人上下文
     */
    public F2EAction(F2EActionT farm2EventActionType, FarmUserContext user) {
        init(farm2EventActionType, user);
    }

    /**
     * 直接指定操作人登录名。用于动作人与当前线程用户不一致的场景，
     * 例如审核通过时业务事件的动作人应为版本提交人，而非执行审核操作的审核人。
     *
     * @param farm2EventActionType 事件动作类型
     * @param actionUserKey        动作人登录名（为空时按匿名用户处理）
     */
    public F2EAction(F2EActionT farm2EventActionType, String actionUserKey) {
        this.type = farm2EventActionType;
        this.time = FarmTimeTool.getTimeDate14();
        if (StringUtils.isNotBlank(actionUserKey)) {
            this.operator = new F2EUser();
            this.operator.setUserKey(actionUserKey);
        } else {
            this.operator = F2EUser.getAnonymous();
        }
    }

    private void init(F2EActionT farm2EventActionType, FarmUserContext user) {
        if (user != null) {
            this.operator = new F2EUser();
            this.operator.setUserKey(user.getLoginname());
            this.operator.setIp(user.getIp());
        } else {
            this.operator = F2EUser.getAnonymous();
        }
        this.type = farm2EventActionType;
        this.time = FarmTimeTool.getTimeDate14();
    }
}
