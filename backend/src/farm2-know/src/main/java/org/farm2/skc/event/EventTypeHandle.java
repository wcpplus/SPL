package org.farm2.skc.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.service.*;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 记录用户标签（访问标签和使用标签）
 */
@Slf4j
@Service
public class EventTypeHandle implements Farm2EventHandle {
    @Autowired
    private SkcKnowTypeServiceInter skcKnowTypeServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;

    @Override
    public void handle(F2Event event) {
        //更新知识预览图缓存
        if ((event.getAction().getType().equals(F2EActionT.UPDATE_TYPE_KNOW_NUM)) &&
                event.getObj().getType().equals(F2EObjectT.TYPE)
        ) {
            SkcType type = skcTypeServiceImpl.getSkcTypeById(event.getObj().getId());
            if (type != null) {
                skcTypeServiceImpl.reLoadKnowNum(type.getId());
            }
        }
    }
}
