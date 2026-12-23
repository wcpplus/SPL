package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * P6-4 E3：HR 门户绩效阶段分布环图一档（按周期数，不按人数）。
 * stage=CSTATE 码（2~7 六档），stageName 后端单点给中文名，前端按 stage 码映射颜色。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfStageDto {

    /** 周期态码：2 确认中/3 执行中/4 评价中/5 校准中/6 公示中/7 已发布（未归档） */
    private String stage;
    /** 阶段中文名 */
    private String stageName;
    /** 该阶段周期数 */
    private int count;

    public PortalPerfStageDto(String stage, String stageName, int count) {
        this.stage = stage;
        this.stageName = stageName;
        this.count = count;
    }
}
