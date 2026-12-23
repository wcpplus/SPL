package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;
import org.farm2.hr.dto.HrSeriesStructureItemDto;

import java.util.List;

/**
 * 人员结构环图：各序列扇区 + 中心总数（各扇区合计）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalSeriesStructureDto {

    /** 中心总数=各扇区 count 之和 */
    private int total;
    /** 序列扇区（当前有效主岗去重计人） */
    private List<HrSeriesStructureItemDto> items;
}
