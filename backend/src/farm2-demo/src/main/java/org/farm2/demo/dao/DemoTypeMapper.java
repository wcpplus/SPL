package org.farm2.demo.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.demo.domain.DemoType;

/**
 * 演示分类（单表维护规范树形样例）
 *
 * @author farm2-demo
 */
@Mapper
public interface DemoTypeMapper extends SuperMapper<DemoType> {}
