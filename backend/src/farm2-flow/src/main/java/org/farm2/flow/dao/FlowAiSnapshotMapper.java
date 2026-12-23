package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowAiSnapshot;

/**
 * FlowAiSnapshot（只追加：插入走 SuperDao，查询走 DataQuery/自定义轻量查询）
 *
 * @author SPL
 */
@Mapper
public interface FlowAiSnapshotMapper extends SuperMapper<FlowAiSnapshot> {
}
