package org.farm2.perf.domain;

import lombok.Data;

/**
 * 关键事件：平时的"功过账"（救火立功/客户表扬/重大失误/投诉），F4 切片消费。
 * 对应表 perf_keyevent；只追加（无 PUT；删除需 del 点码+audit）。
 * EVENTTYPE 统一大写口径 {@code ^[A-Z][A-Z0-9_]{0,31}$}，与公式世界 'PUNISH' 一致；
 * NONE=普通功过不进 has_event 条件。
 *
 * @author farm2-perf
 */
@Data
public class PerfKeyevent {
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
    /** 事件发生日（yyyyMMdd） */
    private String eventdate;
    /** 极性：1正向（功）、2负向（过） */
    private String polarity;
    /** 事件类型码（如 PUNISH），NONE=普通功过 */
    private String eventtype;
    /** 事件分类/外部台账关联 key，NONE=无 */
    private String eventkey;
    /** 事件等级（默认 1，越大越重） */
    private Integer eventlevel;
    /** 事件内容 */
    private String content;
}
