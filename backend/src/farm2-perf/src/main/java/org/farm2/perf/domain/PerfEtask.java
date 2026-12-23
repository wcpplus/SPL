package org.farm2.perf.domain;

import lombok.Data;

/**
 * 评价任务：评价关系物化（开窗时生成，7 型数据提取单元不建行）。
 * 对应表 perf_etask；数量关系=被评人数×该单元每人数（域模型 §3.3）。
 * 匿名单元的真实评价人仅存本表，所有查询面按 ANONYMOUS 脱敏（显"匿名评价人 N"）。
 *
 * @author farm2-perf
 */
@Data
public class PerfEtask {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String cusername;
    private String eusername;
    /** 骨架状态（恒 1；任务关闭/跳过走 TSTATE） */
    private String state;
    private String note;
    /** 所属周期 */
    private String cycleid;
    /** 所属考核表 */
    private String sheetid;
    /** 评价分组（UNITID 已定位组，冗余便于查询） */
    private String groupid;
    /** 评分单元 */
    private String unitid;
    /** 评价人 loginname */
    private String raterkey;
    /** 评价人姓名冗余 */
    private String ratername;
    /** 1匿名、0实名 */
    private String anonymous;
    /** 任务态：1待评价、2已提交、3已跳过（skipped 供引擎重归一化）、4已关闭 */
    private String tstate;
    /** 提交时间 */
    private String submittime;
    /** 催办标记：1已发、0未发（催办一次） */
    private String warned;
    /** F3 重开特许标记：1=补评/返工任务（关窗后凭此列+TSTATE=1 获得交票资格），提交成功清 0 */
    private String reopenflag;
    /** F3 关闭来源：1=关窗定格、2=管理员人工关闭（reopenByIds 不恢复人工关闭行） */
    private String closesource;
    /** F3 护栏强制放行：1=管理员已强制放行填写顺序护栏，按任务一次性，提交成功清 0 */
    private String forceflag;
}
