package org.farm2.perf.dto.api;

import lombok.Data;

/**
 * 开放接口数据注册行查询体（/api/v1/perf/registers/query）。
 *
 * <p>全部条件可选：不传任何条件=当前接口账号可见的全部启用注册行分页返回。
 * 可见性口径与推送/池查询同一事实源（{@code PerfRegisterLocator.isAccountAllowed}）：
 * 白名单为空或名单内含当前账号的行才出现，停用、软删、他账号专属行一律不外露存在性。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfRegisterQueryDto {

    /** 注册名称模糊匹配（可选，包含即命中，自动去首尾空白） */
    private String regName;

    /** 主体类型过滤（可选）：1 人、2 机构、3 公司 */
    private String subjectType;

    /** 页码，默认 1，小于 1 兜底为 1 */
    private Integer page;

    /** 每页条数，默认 20，上限 500（与 perf/values/query 同尺） */
    private Integer pageSize;
}
