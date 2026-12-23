package org.farm2.perf.domain;

import lombok.Data;

/**
 * 评价窗口运行态：F2c-2 起每评价人单元一窗，扫描器/手动开窗/关窗/重启全部以此行为准
 * （CONFJSON 不再承担可变运行态；v0.3 新增表）。
 * 对应表 perf_cycle_window。配置单元开窗起止=单元 WINDJSON 物化值；
 * 无 WINDJSON 的单元不建行，管理员"立即开窗"时手输起止建行。
 *
 * @author farm2-perf
 */
@Data
public class PerfCycleWindow {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1；窗口态走 WSTATE） */
    private String state;
    /** 所属周期 */
    private String cycleid;
    /** 评价人单元 ID（F2c-2 起每单元一窗，新唯一键维度） */
    private String unitid;
    /** 所属评价分组 ID（冗余列，供按组折叠展示与 SQL 过滤） */
    private String groupid;
    /** 窗起（配置=WINDJSON 偏移物化当天 000000；手输=管理员指定） */
    private String winbegin;
    /** 窗止（当天 235959） */
    private String winend;
    /** 窗口态：1待开、2已开、3已关（扫描器/手动/强停全以此行为准） */
    private String wstate;
    /** 实际开窗时间 */
    private String opentime;
    /** 实际关窗时间 */
    private String closetime;
    /** 开窗者：SCANNER 或管理员 loginname */
    private String openby;
}
