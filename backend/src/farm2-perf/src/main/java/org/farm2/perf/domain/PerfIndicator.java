package org.farm2.perf.domain;

import lombok.Data;

/**
 * 指标库（指标定义）
 * 对应表 perf_indicator；字段名小驼峰转大写即为列名（框架不做驼峰转下划线）。
 * R23 平权重构：VALUETYPE/MINVAL/MAXVAL/UNIT 已迁至 perf_ivalue；
 * 指标经 perf_itype_rel 与指标分类多对多，指标值见 perf_ivalue。
 *
 * @author farm2-perf
 */
@Data
public class PerfIndicator {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1开放、0禁用、9删除（F6 无启停 UI，恒为 1） */
    private String state;
    private String note;
    /** 指标唯一 key（全局锚点：挂接/复用识别；R23 起不进公式，公式第四段固定 INDKEY、第五段 VALUEKEY），创建后锁定 */
    private String indkey;
    /** 指标名称 */
    private String name;
    /** 绑定目标（OKR 的 KR 挂到 O），不绑填 NONE */
    private String targetid;
    /**
     * 指标级得分公式（R23 平权模型）。空=按值得分四态：单数字值录入即得分/单枚举值选中档分/
     * 多计分值必须配公式（保存即拒）/纯佐证指标不计分；非空=公式输出唯一得分。
     * 坐标 {grp.unit.item.INDKEY.VALUEKEY[.targetval|baseval|stretchval|unit]}；本批只存储，P3 执行。
     */
    private String scoreformula;
    /** 自由标签文本，逗号分隔（LIKE 模糊检索；区别于 perf_target.TAGS 的受维护 key 串） */
    private String tags;
    /** 指标说明（富文本，不含图片附件） */
    private String content;
}
