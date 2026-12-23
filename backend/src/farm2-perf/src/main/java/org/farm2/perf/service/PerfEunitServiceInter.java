package org.farm2.perf.service;

import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.dto.PerfEunitSaveDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

/**
 * 评分单元维护（P2-F3；创建一步填全，创建/编辑同一入参）。
 *
 * @author farm2-perf
 */
public interface PerfEunitServiceInter {

    /** 按条件查询（DataResult 大写列；前端按 GROUPID 规则查同组单元） */
    DataResult queryUnits(DataQuery query);

    /** 新建单元（挂评价组，七型配置一步填全；落同组末位） */
    PerfEunit addUnit(PerfEunitSaveDto dto);

    /** 编辑单元（白名单全配置；sortcode 非空时同组位次重排） */
    void editUnit(String id, PerfEunitSaveDto dto);

    /** 删除单元（被他单元 SHOWUNITS 引用时拒绝；物理删除后同组位次收编） */
    void deleteUnit(String id);
}
