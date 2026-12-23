package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowRuntimeRecord;

/**
 * FlowRuntimeRecord（只追加：无自定义更新 SQL，插入走 SuperDao，查询走 DataQuery）
 *
 * @author SPL
 */
@Mapper
public interface FlowRecordMapper extends SuperMapper<FlowRuntimeRecord> {
}
