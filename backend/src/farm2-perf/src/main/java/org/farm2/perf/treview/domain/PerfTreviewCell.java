package org.farm2.perf.treview.domain;

import lombok.Data;

/**
 * 人员格位结果（perf_treview_cell，P6-1）：系统原始格（ORIG）/当前格（CUR）两本账（TR-9）。
 * 坐标用轴档 binId，未归置='NONE'；CURX/CURY 的 NONE 组合自然表达待归置三件套（TR-22/23），
 * 无需区域字段：双有值=正式格、横有纵无=边缘行、纵有横无=边缘列、双 NONE=统一待选区。
 *
 * @author farm2-perf
 */
@Data
public class PerfTreviewCell {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String treviewid;
    private String memberkey;
    /** 横轴源等次 key，无=NONE */
    private String gradex;
    /** 纵轴源等次 key，无=NONE */
    private String gradey;
    /** 横轴缺数态：0有等次、1依法不定档、2无考核数据 */
    private String missx;
    /** 纵轴缺数态，取值同 MISSX */
    private String missy;
    /** 系统原始格横轴档 ID，无=NONE */
    private String origx;
    /** 系统原始格纵轴档 ID，无=NONE */
    private String origy;
    /** 当前格横轴档 ID，未归置=NONE */
    private String curx;
    /** 当前格纵轴档 ID，未归置=NONE */
    private String cury;
    /** 1自动落格、2被拖动过、3纯人工安置 */
    private String sourcetype;
    /** 行级乐观锁（专用 CAS 语句更新，不走通用 update） */
    private Integer revision;
}
