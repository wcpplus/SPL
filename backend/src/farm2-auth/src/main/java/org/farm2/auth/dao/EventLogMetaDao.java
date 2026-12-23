package org.farm2.auth.dao;

import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.auth.domain.EventLogMeta;
import org.farm2.tools.bean.FarmBeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.Map;

/**
 * 事件日志元数据：ID 由主表同源传入，不能走 SuperDao 的 UUID 重新生成，
 * 故自定义 insert（直接以元数据自身ID入表）。
 */
@Repository
public class EventLogMetaDao {

    private static final String TABLE_NAME = "FARM2_AUTH_EVENTLOG_META";

    @Autowired
    private EventLogMetaMapper eventLogMetaMapper;

    public void insert(EventLogMeta meta) {
        FarmEmojiUtils.emojiHandle(meta);
        Map<String, Object> values = FarmBeanUtils.copyProperties(meta, new HashMap<>());
        eventLogMetaMapper.insert(values, TABLE_NAME);
    }

    public EventLogMeta findById(String id) {
        return eventLogMetaMapper.findById(TABLE_NAME, id);
    }
}
