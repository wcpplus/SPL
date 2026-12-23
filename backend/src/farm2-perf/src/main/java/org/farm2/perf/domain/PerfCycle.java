package org.farm2.perf.domain;

import lombok.Data;

/**
 * 考核周期实例：P4 运行时主表。
 * 对应表 perf_cycle；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 * 生命周期见 P4-详设 §2.2 / 域模型 §7.1（CSTATE 迁移表）。
 *
 * @author farm2-perf
 */
@Data
public class PerfCycle {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 骨架状态（恒 1；周期无删除，终态走 CSTATE=7/8） */
    private String state;
    private String note;
    /** 所属考核项目 */
    private String projectid;
    /** 周期名（活动期同项目同名互斥，终态可共存——uk 三列含 ACTIVEGUARD） */
    private String name;
    /** 考核数据期间起（yyyyMMdd） */
    private String begindate;
    /** 考核数据期间止（yyyyMMdd） */
    private String enddate;
    /** 结构快照 v4（含 P5 公示申诉天数、结果规则、机构分段成员），启动冻结，mediumtext */
    private String confjson;
    /** 周期态：1待启动、2确认中、3执行中、4评价中、5校准中、6公示中、7已发布、8已停止 */
    private String cstate;
    /** 目标确认截止日（F1b）：yyyyMMdd；启动按 CONFIRMDAYS 工作日推算落值，NULL=不限期；
     *  管理员可在周期详情确认窗口卡片改期，只改本周期不回写项目模板 */
    private String confirmdeadline;
    /** 本人反馈与公示开始时刻 yyyyMMddHHmmss（P5-R2a，开始公示时冻结） */
    private String publishbegin;
    /** 公示截止时间（P5）：yyyyMMddHHmmss，同时是最短公示等待与名单编辑截止 */
    private String publishend;
    /** 新申诉受理截止时刻 yyyyMMddHHmmss（P5-R2a，开始公示时冻结） */
    private String appealend;
    /** 正式发布时刻 yyyyMMddHHmmss（P5） */
    private String publishtime;
    /** 评价收口冻结的外部引用实例与逐人历史参数事实（P5） */
    private String resultextjson;
    /** 完成校准时刻；非空后锁直接校准入口 */
    private String calibtime;
    /** 全场结果版本，评价收口置 1，后续有效提交递增 */
    private Integer resultrev;
    /** 并发启动守卫：活动周期=1，终态 7/8 置 NULL（代码维护，禁生成列） */
    private String activeguard;
    /** 1最新周期、0历史（新周期启动时旧周期置 0；强停保留） */
    private String islatest;
    /** 归档状态：0非归档、1已归档；业务主状态仍保持 CSTATE=7 */
    private String archstate;
    /** 归档完成时刻 yyyyMMddHHmmss */
    private String archtime;
    /** 执行归档的管理员 loginname */
    private String archuserkey;
    /** 离线格式与在线统计摘要规则版本；非归档为 0 */
    private Integer archrev;
    /** 归档包逻辑标识，用于清单和审计关联 */
    private String archpackid;
    /** 归档包最终绝对路径，仅后端内部使用，禁止进入前端响应 */
    private String archpackpath;
    /** 完整归档包 SHA-256 */
    private String archhash;
    /** 周期级轻量统计与导出/清理计数；列表查询不得携带 */
    private String archsummaryjson;
}
