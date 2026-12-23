package org.farm2.perf.dto.publicity;

import lombok.Data;

/**
 * 绩效公示跨周期查询条件。
 * 公示日期按开始日期闭区间筛选；page/pagesize 与员工端其他自定义分页接口保持一致。
 */
@Data
public class PerfPublicSearchQuery {
    /** 考核周期名，模糊匹配 */
    private String cycleName;
    /** 被公示人姓名，模糊匹配 */
    private String objname;
    /** 最终等次展示名或原始 key，模糊匹配 */
    private String grade;
    /** 机构 ID，按公示名单机构快照匹配本机构及全部下级 */
    private String orgId;
    /** 公示开始日期起 yyyyMMdd */
    private String publishDateFrom;
    /** 公示开始日期止 yyyyMMdd */
    private String publishDateTo;
    /** 页码，默认 1 */
    private Integer page;
    /** 每页条数，默认 10，最大 200 */
    private Integer pagesize;
}
