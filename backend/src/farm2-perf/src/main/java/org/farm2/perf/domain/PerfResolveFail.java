package org.farm2.perf.domain;

import lombok.Data;

/**
 * 解析/取数异常处置台账：汇报链解析失败、360 候选不足、数据缺失等全部结构化留痕，不抛 500。
 * 对应表 perf_resolve_fail；FAILTYPE=7（数据缺失跳过）由系统自动登记，
 * FSTATE 直接=3、HANDLERKEY='SYSTEM'。
 *
 * @author farm2-perf
 */
@Data
public class PerfResolveFail {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1；处置态走 FSTATE） */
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
    /** 单元评价人解析型：1本人~7数据提取 */
    private String evaltype;
    /** 失败类型：1无直属、2链断或环、3岗位职务空缺、4候选不足下限、5停用离职、6抽样不足、7数据缺失跳过、9其他 */
    private String failtype;
    /** 失败详情 */
    private String reason;
    /** 失败时单元降级配置快照：1跳过、2回退直属、3转人工 */
    private String failsafe;
    /** 处置态：1待处理、2已指派、3已跳过、4已废弃 */
    private String fstate;
    /** 指派评价人 loginname（多人时首个+",N"或 JSON，列表完整展示） */
    private String assignkey;
    /** 指派评价人姓名 */
    private String assignname;
    /** 处理人 loginname（系统自动=SYSTEM） */
    private String handlerkey;
    /** 处理时间 */
    private String handletime;
}
