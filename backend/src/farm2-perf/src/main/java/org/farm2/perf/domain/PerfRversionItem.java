package org.farm2.perf.domain;

import lombok.Data;
import java.math.BigDecimal;

/** P5 版本影响明细 perf_rversion_item。 */
@Data
public class PerfRversionItem {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    private String versionid;
    private String cycleid;
    private String sheetid;
    private String objname;
    /** 1主对象/2联动影响 */
    private String impacttype;
    private BigDecimal beforescore;
    private BigDecimal afterscore;
    private String beforegrade;
    private String aftergrade;
    private String beforeorigrade;
    private String afterorigrade;
    private Integer beforerank;
    private Integer afterrank;
    private String beforepending;
    private String afterpending;
    private String beforeevidence;
    private String afterevidence;
}
