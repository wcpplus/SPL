package org.farm2.perf.domain;

import lombok.Data;

/** P5 结果版本主表 perf_rversion。 */
@Data
public class PerfRversion {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String cycleid;
    private String sheetid;
    /** 0评价收口/1校准/2申诉办结 */
    private String source;
    private String appealid;
    /** 主 sheet 内连续版本号：评价收口=1，后续校准/申诉连续递增 */
    private Integer versionno;
    private Integer resultrev;
    private String reason;
    private String confhash;
    private String exthash;
    /** 四份逻辑快照的定位、字节数、块数与摘要 */
    private String snapjson;
    private String warnjson;
}
