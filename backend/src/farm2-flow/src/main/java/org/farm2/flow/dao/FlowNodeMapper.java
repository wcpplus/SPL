package org.farm2.flow.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.flow.domain.FlowNode;

/**
 * 流程节点参数
 *
 * @author SPL
 */
@Mapper
public interface FlowNodeMapper extends SuperMapper<FlowNode> {}
