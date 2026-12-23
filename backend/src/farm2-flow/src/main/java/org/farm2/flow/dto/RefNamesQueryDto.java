package org.farm2.flow.dto;

import lombok.Data;

import java.util.List;

/**
 * 引用名称批量解析入参（人员登录名 / 岗位编码 / 机构 ID）。
 *
 * @author SPL
 */
@Data
public class RefNamesQueryDto {
    /** 人员登录名集合 */
    private List<String> userkeys;
    /** 岗位编码集合 */
    private List<String> positioncodes;
    /** 组织机构 ID 集合（v0.13.0） */
    private List<String> orgids;
}
