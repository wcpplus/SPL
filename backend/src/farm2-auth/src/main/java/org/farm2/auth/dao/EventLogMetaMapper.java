package org.farm2.auth.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.auth.domain.EventLogMeta;

/**
 * 事件日志元数据 mapper
 */
@Mapper
public interface EventLogMetaMapper extends SuperMapper<EventLogMeta> {
}
