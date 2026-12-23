package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowVersion;

/**
 * 流程版本
 *
 * @author SPL
 */
@Mapper
public interface FlowVersionMapper extends SuperMapper<FlowVersion> {}
