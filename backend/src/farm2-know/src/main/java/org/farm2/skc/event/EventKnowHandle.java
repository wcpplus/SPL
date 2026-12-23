package org.farm2.skc.event;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.skc.domain.SkcKnowFile;
import org.farm2.skc.domain.SkcKnowTag;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowTagServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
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
public class EventKnowHandle implements Farm2EventHandle {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcKnowTagServiceInter skcKnowTagServiceImpl;

    @Override
    public void handle(F2Event event) {
        //更新知识预览图缓存
        if ((event.getAction().getType().equals(F2EActionT.UPDATE)) &&
                event.getObj().getType().equals(F2EObjectT.KNOW)
        ) {
            String knowId = event.getObj().getId();
            if (StringUtils.isNotBlank(knowId)) {
                FarmCaches.getInstance().removeCacheData(knowId, FarmCacheKeys.KNOW_VIEW_IMGS);
            }
        }
        //更新知识分类信息
        if ((event.getAction().getType().equals(F2EActionT.UPDATE) || event.getAction().getType().equals(F2EActionT.ADD) || event.getAction().getType().equals(F2EActionT.DELETE)) && event.getObj().getType().equals(F2EObjectT.KNOW)) {
            String knowId = event.getObj().getId();
            if (StringUtils.isNotBlank(knowId)) {
                FarmCaches.getInstance().removeCacheData(FarmCaches.getKey(knowId, "true"), FarmCacheKeys.KNOW_SHOW_TYPES);
                FarmCaches.getInstance().removeCacheData(FarmCaches.getKey(knowId, "false"), FarmCacheKeys.KNOW_SHOW_TYPES);
            }
        }
    }
}
