package org.farm2.service.portal.service;

import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfSummaryDto;

/**
 * 绩效视图驾驶舱聚合（PORTAL_PERF 应用组菜单门控在 Controller）。
 * 本层只组合 E1/E2/E3/E4 既有装配内核，不写重复 SQL、不新定统计口径。
 *
 * @author SPL
 */
public interface PortalPerfService {

    /** E5：KPI 砖＋我的绩效待办＋阶段六档＋我的周期，一次装齐 */
    PortalPerfSummaryDto buildSummary();

    /**
     * 进行中周期轻量分页（环图下钻与周期列表卡共用；PORTAL_PERF 门控版本的 E4，
     * 内部走同一 farm2-perf 内核，六档/非归档固定谓词不变）。
     */
    PageResultDto<PortalPerfCycleRowDto> pagePerfCycles(PortalPerfCycleQueryDto query);
}
