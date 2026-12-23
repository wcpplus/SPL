package org.farm2.perf.dto.rater;

import lombok.Data;

import java.util.List;

/**
 * 圈定工作台名单态变更（F2b）：圈入（→2）/ 取消圈定、撤销回避（→1）。
 * 双模式：mode=ids 按行 ID 集合（页内勾选）；mode=match 按筛选条件全量命中（选中全部匹配项）。
 * 状态机纪律由服务端硬校：直接发卷档（PICKMODE=1）禁圈入；系统未中签行（LSTATE=3 且 AUDITKEY=NONE）只读。
 *
 * @author farm2-perf
 */
@Data
public class RaterStateDto {

    private String cycleid;
    private String ratergroupid;
    /** 目标名单态：2=圈入，1=回待圈（取消圈定/撤销回避） */
    private String target;
    /** ids=行 ID 集合模式；match=筛选全量模式 */
    private String mode;
    /** mode=ids 时的行 ID 集合（PERF_RATER_LIST.ID） */
    private List<String> ids;
    /** mode=match 时的筛选快照 */
    private RaterMatch match;
}
