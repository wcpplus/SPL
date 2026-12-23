package org.farm2.perf.dto.appeal;

import lombok.Data;

/**
 * 申诉处理菜单的可恢复版本列表行（端点 15 versions）。
 *
 * <p>白名单裁剪版版本条目：不下发 snapjson/confhash/exthash 等内部定位列，
 * 处理人只需版本号、来源、原因与时间；字段键集合被单测钉死。
 *
 * @author farm2-perf
 */
@Data
public class AppealVersionView {

    /** 版本 ID（restore 入参） */
    private String versionId;
    /** 版本号：评价收口=1，后续校准/申诉连续递增 */
    private Integer versionNo;
    /** 来源码 0评价收口/1校准/2申诉办结 */
    private String source;
    /** 来源中文名 */
    private String sourceName;
    /** 全场结果版本 */
    private Integer resultRev;
    /** 版本原因（校准原因/申诉处理意见；基线为空） */
    private String reason;
    /** 版本产生时间 yyyyMMddHHmmss */
    private String ctime;
    /** MAIN=本 sheet 主版本；LINK=他人主版本中的本 sheet 联动明细 */
    private String relation;
    /**
     * 目标人结果是否发生实际变化（false=零修改"维持原值"版本）。
     * 评价收口/校准版本恒 true；申诉办结版本按版本影响明细目标行前后值比对派生。
     */
    private boolean changed;
}
