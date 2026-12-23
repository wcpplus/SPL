package org.farm2.auth.service.impl;

import org.farm2.auth.dao.EventLogMetaDao;
import org.farm2.auth.domain.EventLogMeta;
import org.farm2.auth.service.EventLogMetaServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventLogMetaServiceImpl implements EventLogMetaServiceInter {

    @Autowired
    private EventLogMetaDao eventLogMetaDao;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Override
    public void saveMeta(String id, String ctime, String content, String params) {
        EventLogMeta meta = new EventLogMeta();
        meta.setId(id);
        meta.setCtime(ctime);
        meta.setContent(content);
        meta.setParams(params);
        eventLogMetaDao.insert(meta);
    }
}
