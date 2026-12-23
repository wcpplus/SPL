package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 数据注册：外部客观指标数据的白名单+治理配置（F6 切片消费，P4-F1 只建表与实体）。
 * 对应表 perf_data_register。注册不绑消费项目；四通道（HTTP/Excel/事件/手工录入）一池。
 *
 * @author farm2-perf
 */
@Data
public class PerfDataRegister {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1开放、0禁用、9删除 */
    private String state;
    private String note;
    /** 注册名称（如"CRM回款金额"） */
    private String regname;
    /** 对外统一注册 key（主体前缀-INDKEY-VALUEKEY，如 P-i011-value），唯一，创建后不可变；HTTP/Excel 单字段定位用 */
    private String regkey;
    /** 指标 ID（注册时自指标值定义继承快照） */
    private String indid;
    /** 指标 key 冗余 */
    private String indkey;
    /** 指标值 key */
    private String valuekey;
    /** 值类型快照：仅 3 数字、11 选项单选 */
    private String valuetype;
    /** 区间下限快照（同 perf_ivalue 型；推送越界校验依据，NULL=不限） */
    private BigDecimal minval;
    /** 区间上限快照（NULL=不限）；count_ratio 数字达标判据=行值≥MAXVAL×rate，空则该聚合保存拒绝 */
    private BigDecimal maxval;
    /** 小数位快照（0~6）；NUMVAL 入池按此 setScale(HALF_UP)，超精度拒，NULL=按默认2位 */
    private Integer scale;
    /** 选项快照 JSON：[{label,value,score}]；选项推送校验 opt 存在性 */
    private String optionsjson;
    /** 主体类型：1人、2机构、3公司（同指标值按主体各注册一行） */
    private String subjecttype;
    /** 池数据保留天数（按 RECEIVETIME 物理清理） */
    private Integer retaindays;
    /** 允许提前推送窗口天数（NULL=不限） */
    private Integer pushwindowdays;
    /** 允许的接口账号 loginname JSON 数组，空=任意 */
    private String allowedusers;
    /** 绑定事件身份（事件通配推送入口） */
    private String eventkey;
    /** 事件参数→值字段名映射 */
    private String valueparam;
    /** 事件参数→主体字段名映射 */
    private String subjectparam;
    /** 事件参数→发生日期字段名映射 */
    private String dateparam;
    /** 位次（作用域=全表，FarmSortUtils 全局位次） */
    private Integer sortcode;
}
