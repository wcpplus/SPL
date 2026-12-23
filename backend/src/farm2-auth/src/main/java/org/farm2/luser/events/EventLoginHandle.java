package org.farm2.luser.events;

import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class EventLoginHandle implements Farm2EventHandle {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    @Override
    public void handle(F2Event event) {
        if (event.getAction().getType().equals(F2EActionT.LOGIN)) {
            //登录事件
            localUserServiceImpl.updateLoginTime(event.getAction().getOperator().getUserKey());
        }
    }
}
