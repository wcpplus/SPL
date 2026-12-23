package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 周期导入入参（TR-17/31）：按正式参与人直导，交集/并集，重复导入只增不删。
 *
 * @author farm2-perf
 */
@Data
public class TreviewImportDto {
    private String treviewId;
    /** 集合模式：union 并集（默认）/ intersect 交集；单周期项目按并集处理 */
    private String mode;
}
