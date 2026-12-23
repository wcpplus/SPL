package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.farm2.base.db.SuperMapper;
import org.farm2.perf.domain.PerfTalign;

/**
 * 目标对齐关系
 *
 * @author farm2-perf
 */
@Mapper
public interface PerfTalignMapper extends SuperMapper<PerfTalign> {}
