package org.farm2.perf.domain;

import lombok.Data;

/**
 * 共评组当前值（F7 共评组，GROUPTYPE=4）：全组共填一张表的唯一事实源。
 * 对应表 perf_shared_score；业务键 (SHEETID,GROUPID,INDKEY,DYNID)，不含 UNITID/RATERKEY——
 * 同格多人后保存覆盖先保存，每次覆盖的最后修改人/时间留 {@link #modjson}，历史旧值查 perf_audit。
 *
 * <p>S1 仅交付表/实体/Mapper/Dao 定义层骨架，读写端点在 S3 运行时共填切片落地。
 * 物理列名无下划线，ORM 驼峰直接大写映射；SRCTYPE/SRCIDS 为 S4 数据提取预留。
 *
 * @author farm2-perf
 */
@Data
public class PerfSharedScore {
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
    /** 所属共评组（perf_group GROUPTYPE=4） */
    private String groupid;
    /** 指标 key */
    private String indkey;
    /** 动态行 ID，静态指标恒 NONE */
    private String dynid;
    /** 按 VALUEKEY 存多通道合并后的当前值，唯一事实源 */
    private String valuesjson;
    /** 值槽级最后修改痕迹：{valuekey:{unitId,loginname,name,time}} */
    private String modjson;
    /** 定格标记：1=末窗/强停/手动关闭冻结，0=在填 */
    private String frozen;
    /** 冻结时间（14 位时间串） */
    private String freezetime;
    /** 来源：1 人工（默认）；2 系统提取（S4 预留） */
    private String srctype;
    /** 系统来源数据池行 ID（S4 预留） */
    private String srcids;
}
