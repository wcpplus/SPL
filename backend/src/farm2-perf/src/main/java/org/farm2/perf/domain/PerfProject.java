package org.farm2.perf.domain;

import lombok.Data;

/**
 * 考核项目（考核方案）：P2 考核项目定义层主表。
 * 对应表 perf_project；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 * 建项目同事务生成唯一根组（perf_group，见 PerfProjectServiceImpl）。
 *
 * @author farm2-perf
 */
@Data
public class PerfProject {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    /** 发布状态：0 草稿、1 已发布；仅已发布可启动周期，方案配置保存后自动回 0（PUB-1/PUB-2） */
    private String pubstate;
    private String note;
    /** 项目 key（小写规则+保留词），全局 uk，创建后锁定；复制重新生成 */
    private String prokey;
    /** 项目（方案）名称 */
    private String name;
    /** 项目分类 perf_ptype.ID，未分类=NONE */
    private String categoryid;
    /** 适用岗位 JSON [{id,name}]，NULL/空数组=全员 */
    private String postscope;
    /** 周期节奏：0周、1月、2季、3半年、4年、5不定期（不规则周期，实例手工建档 P4） */
    private String cycletype;
    /** 周期锚点（P2-19，NULL=默认锚：周一/1日/1月1日）：0周存1~7(周一~周日)、1月存1~31(每月几日)、
     *  2季/3半年/4年存MM-dd(几月几日)；5不定期恒NULL；实例名按窗口结束日所在自然周期 */
    private String cycleanchor;
    /** 不定档：1=不定档（无等级，GRADEJSON 存空信封），0=正常定档 */
    private String nograde;
    /** 目标确认：1=周期启动后进目标确认（绩效域自管），0=免确认 */
    private String needconfirm;
    /** 需要上级复核（F1b 二级开关）：1=本人+上级双签，0=仅本人确认；
     *  仅 NEEDCONFIRM=1 有意义；NOT NULL DEFAULT '1'，空值服务层归一保双签老语义 */
    private String needmgrconfirm;
    /** 目标确认期限（工作日，-365~365；负=周期开始前、0=起始日当天截止；NULL=不限期；
     *  起算=周期起始日（不定期=实例起始日/建档日）；NEEDCONFIRM=0 恒 NULL；P4 消费 */
    private Integer confirmdays;
    /** 等次配置信封 JSON（grades/distScope 为 P2 子集，其余键信封冻结随 P3） */
    private String gradejson;
    /** 结果公示工作日 */
    private Integer publishdays;
    /** 申诉工作日 */
    private Integer appealdays;
    /** 自动安排点评人：0不安排/1按冻结直接上级/2统一指定人员 */
    private String interviewmode;
    /** INTERVIEWMODE=2 时指定的点评人登录名，其他模式恒NULL */
    private String interviewkey;
    private String interviewname;
    /** 催办配置 JSON，P4，本批恒 NULL */
    private String warnjson;
}
