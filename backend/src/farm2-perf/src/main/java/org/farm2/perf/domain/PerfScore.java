package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 评分明细：评价人×被评人×组×单元×指标×动态行 的一行票。
 * 对应表 perf_score。VALUESJSON 是唯一录入事实源；SCORE 是引擎第③步投影回写，
 * 回写失败整事务回滚。系统票 RATERKEY='NONE'，插入即 SUBMITTED='1'。
 *
 * @author farm2-perf
 */
@Data
public class PerfScore {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String cusername;
    private String eusername;
    /** 骨架状态（恒 1） */
    private String state;
    private String note;
    /** 所属周期 */
    private String cycleid;
    /** 所属考核表 */
    private String sheetid;
    /** 评价分组 */
    private String groupid;
    /** 评分单元 */
    private String unitid;
    /** 指标 key */
    private String indkey;
    /** 评价人 loginname；系统票=NONE */
    private String raterkey;
    /** 动态行 ID，NONE=库内指标行 */
    private String dynid;
    /** 指标评分投影（引擎回写） */
    private BigDecimal score;
    /** 指标值录入（按 VALUEKEY：佐证/多分值/附件 ID 清单） */
    private String valuesjson;
    /** 1已提交锁定、0草稿；系统票插入即 1 */
    private String submitted;
    /** 系统票来源数据池行 ID（逗号拼接）；defval 默认值票为空 */
    private String srcids;
    /** 1已定格（系统票关窗/人工票提交即锁）、0未定格（池行到达可刷新） */
    private String frozen;
    /** 定格时间 */
    private String freezetime;
}
