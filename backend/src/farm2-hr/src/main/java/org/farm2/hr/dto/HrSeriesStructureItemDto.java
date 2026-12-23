package org.farm2.hr.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 人员结构环图一个扇区：当前有效主岗按岗位所属序列去重计人。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class HrSeriesStructureItemDto {

    /** 序列 ID（HR_JOB_SERIES.ID） */
    private String seriesid;

    /** 序列名称 */
    private String seriesname;

    /** 该序列当前主岗人数（COUNT DISTINCT USERKEY） */
    private int count;
}
