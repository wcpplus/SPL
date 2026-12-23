package org.farm2.perf.dto.api;

import lombok.Data;

/**
 * F6-2 开放接口池数据查询体（/api/v1/perf/values/query）。
 *
 * <p>regKey 必填（不允许开放接口全表扫）；主体键与发生日区间可选；
 * 只返回 STATE=1 有效行，默认接收时间倒序。
 *
 * @author farm2-perf
 */
@Data
public class ApiPerfQueryDto {

    /** 注册 key（注册行 REGKEY，必填） */
    private String regKey;
    /** 主体键可选；公司级传 NONE；不传=该注册行下全部主体 */
    private String subjectKey;
    /** 发生日区间起 yyyyMMdd（含） */
    private String beginDate;
    /** 发生日区间止 yyyyMMdd（含） */
    private String endDate;
    /** 页码，默认 1 */
    private Integer page;
    /** 每页条数，默认 20，上限 500 */
    private Integer pageSize;
}
