package org.farm2.flow.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户"全员待办/在途实例"列表分页入参（v0.19 F2④b）。
 * portalType 可空（flow_biztype.TYPEKEY 动态分组 key，服务端校验存在且启用）；keyword 模糊实例标题，可空。
 * 待办查询三模式：otherOnly=true=其他流程反选（与 portalType 互斥）；portalType 有值=单分组；
 * 两者皆空=真全量。在途实例查询不支持 otherOnly，空 portalType 仍为启用分组合集。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalFlowPageQuery {

    /** 业务类型 onboard/regular/leave */
    private String portalType;
    /** 其他流程：仅查未打内置 HR 标签的流程（待办查询用，与 portalType 互斥） */
    private Boolean otherOnly;
    /** 实例标题模糊关键字（可空） */
    private String keyword;
    /** 页码，从 1 开始；服务端兜底 */
    private Integer page;
    /** 每页条数；服务端夹取到 1..100 */
    private Integer pageSize;
}
