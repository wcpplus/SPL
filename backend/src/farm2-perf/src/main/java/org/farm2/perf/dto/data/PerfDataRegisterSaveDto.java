package org.farm2.perf.dto.data;

import lombok.Data;

/**
 * 数据注册行保存入参（F6-1，新建/修改共用）。
 *
 * <p>坐标段（INDID/VALUEKEY/SUBJECTTYPE）与快照四列（MINVAL/MAXVAL/SCALE/OPTIONSJSON）
 * 不由前端维护：坐标段新建后锁定，快照由服务端保存时从 perf_ivalue/perf_indicator 继承，
 * 修改保存时若指标值仍存在则刷新、已删除则保留旧快照（僵尸行不阻断治理字段编辑）。
 *
 * @author farm2-perf
 */
@Data
public class PerfDataRegisterSaveDto {

    /** 注册名称（如"CRM回款金额"），必填，≤128 */
    private String regname;

    /** 指标 ID（新建必填，修改路径忽略入参以现存行为准） */
    private String indid;

    /** 指标值 key（新建必填，修改路径忽略） */
    private String valuekey;

    /** 主体类型：1人/2机构/3公司（新建必填，修改路径忽略） */
    private String subjecttype;

    /** 池数据保留天数，空=默认 365 */
    private Integer retaindays;

    /** 允许提前推送窗口天数，空=不限；非空须 ≥1 */
    private Integer pushwindowdays;

    /** 允许的接口账号 loginname JSON 数组字符串，空=任意；清空传 null */
    private String allowedusers;

    /** 绑定事件身份，空=不绑事件；清空传 null（三 param 同步归一） */
    private String eventkey;

    /** 事件参数→值字段名映射 */
    private String valueparam;

    /** 事件参数→主体字段名映射 */
    private String subjectparam;

    /** 事件参数→发生日期字段名映射 */
    private String dateparam;

    /** 备注，≤512 */
    private String note;

    /** 状态：1 启用/0 停用（9 删除只能走删除端点）；空=默认 1 */
    private String state;

    /** 指定位次（≥1 有效），0/空=追加全表末尾；作用域=全表 */
    private Integer sortcode;
}
