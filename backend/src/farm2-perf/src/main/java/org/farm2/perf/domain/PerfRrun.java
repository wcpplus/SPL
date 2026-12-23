package org.farm2.perf.domain;

import lombok.Data;

/**
 * 结果规则执行记录（perf_rrun，P5-R4b）。
 *
 * <p>一条 = 一条结果规则对一张考核表命中后的事件派发台账。发布同事务按 ConfSnapshot.rrules
 * 逐人求值，命中即 insert 一条 RSTATE=0 待发射记录；R4c 派发器/巡检/手工重试驱动其生命周期。
 * 对应表 perf_rrun；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 *
 * @author farm2-perf
 */
@Data
public class PerfRrun {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态恒 1（派发态走 RSTATE，不做逻辑删除） */
    private String state;
    private String note;
    /** 快照规则 ID（CONFJSON.rrules） */
    private String ruleid;
    private String cycleid;
    private String sheetid;
    /** 幂等键=RULEID:CYCLEID:SHEETID，uk_perf_rrun_exec 兜底重复发布不重复建行 */
    private String execkey;
    /** 目标事件身份（对象.动作） */
    private String actiontype;
    /** 0待发射/1发射中/2已发射/3待人工核对 */
    private String rstate;
    /** 派发次数 */
    private Integer attempts;
    /** 命中证据：连续证据窗口/累计计数/历史摘要，不复制全量历史（mediumtext） */
    private String matchjson;
    /** 实际事件参数快照（静态+运行期合并过滤后，R4c 派发时定稿；R4b 先存规则静态 PARASJSON） */
    private String parasjson;
    /** 认领（0→1）时刻 yyyyMMddHHmmss */
    private String claimtime;
    /** 成功发射（→2）时刻 */
    private String emittime;
    /** 最近异常摘要（截断 1024） */
    private String lasterror;
}
