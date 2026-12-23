package org.farm2.demo.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.demo.domain.DemoTask;

/**
 * 演示任务（单表维护规范验证样例）
 *
 * @author farm2-demo
 */
@Mapper
public interface DemoTaskMapper extends SuperMapper<DemoTask> {}
