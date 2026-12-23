package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * P6-4 E4：HR 门户"进行中绩效周期"列表弹窗入参（POST /api/portal/hr/perf-cycles）。
 * 口径在 farm2-perf 固定：STATE=1、ARCHSTATE=0、CSTATE∈2~7，本 DTO 只承载可变条件。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfCycleQueryDto {

    /** 环图图例单档下钻：CSTATE 2~7 之一；空=六档全量（perf 层白名单夹取，非法值归空） */
    private String cstate;
    /** 周期名/项目名模糊 */
    private String keyword;
    /** 弹窗标题（前端开窗方传入，仅回显用，不参与查询） */
    private String title;
    private Integer page;
    private Integer pageSize;
}
