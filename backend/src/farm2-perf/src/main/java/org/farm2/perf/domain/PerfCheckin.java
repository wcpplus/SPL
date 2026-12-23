package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 过程沟通（check-in）：本人登记目标推进/风险，F4 切片消费。
 * 对应表 perf_checkin；进行中周期自己的 sheet 可登记，创建人可改删（物理删）。
 *
 * @author farm2-perf
 */
@Data
public class PerfCheckin {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1） */
    private String state;
    /** 所属周期 */
    private String cycleid;
    /** 所属考核表 */
    private String sheetid;
    /** 关联目标 ID，NONE=仅挂考核表的总体进展 */
    private String targetid;
    /** 沟通业务日期 yyyyMMdd（F4；默认登记当天，限周期区间；区别于 ctime 系统登记时刻） */
    private String checkdate;
    /** 进度百分比 0~100 */
    private BigDecimal progress;
    /** 1有风险、0无 */
    private String riskflag;
    /** 沟通内容 */
    private String content;
}
