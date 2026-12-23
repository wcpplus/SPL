package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉办结响应白名单（端点 18）。
 *
 * <p>只给前端收口确认所需字段：新版本锚点、全场结果版本、办结时间与意见、联动人数、
 * 是否零修改。禁出 OBJKEY/RESOLVERKEY/WORKGUARD/DRAFT 系列/NOTE 等内部列，键集合由反射单测钉死，
 * 扩列须同步测试与契约。
 *
 * @author farm2-perf
 */
@Data
public class PerfAppealFinishView {

    /** 申诉单 ID。 */
    private String appealId;

    /** 办结后工单状态（恒为 4 已办结）。 */
    private String astate;

    /** 状态中文名。 */
    private String astateName;

    /** 本次生成的结果版本 ID（同时回写工单 VERSIONID）。 */
    private String versionId;

    /** 主 sheet 内连续版本号（vN 展示用）。 */
    private Integer versionNo;

    /** 办结后全场结果版本（cycle.RESULTREV）。 */
    private Integer resultRev;

    /** 办结时间 yyyyMMddHHmmss。 */
    private String finishtime;

    /** 办结处理意见全文（工单 RESULT 原文）。 */
    private String result;

    /** false=零修改办结（版本语义为"维持原值"），true=存在实际人工输入变更。 */
    private boolean changed;

    /** 被动受影响人数（联动明细中除目标人外实际发生变化的人数）。 */
    private int impactCount;
}
