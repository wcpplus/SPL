package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 驾驶舱"最近出结果的周期"一行（summary 内 publishedCycles 元素）。
 * 只含已发布未归档周期，点击可直接打开分析报表（在线明细完整）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPublishedCycleDto {

    private String cycleId;
    private String cycleName;
    /** 所属考核项目名；项目被删为 null */
    private String projectName;
    private String beginDate;
    private String endDate;
    /** 正式发布时刻 yyyyMMddHHmmss */
    private String publishTime;
    /** 参与人次 */
    private int memberCount;
}
