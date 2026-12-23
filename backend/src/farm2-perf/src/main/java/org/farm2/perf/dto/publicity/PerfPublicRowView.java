package org.farm2.perf.dto.publicity;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 绩效公示跨周期列表白名单行。
 * 只暴露列表展示需要的字段，不返回 OBJKEY、CYCLEID、CONFJSON、排名、系数、
 * 评价意见、匿名身份、校准原因、申诉内容或结果版本。
 *
 * <p>最终等次按对应周期冻结快照翻译：已定档=等次名；不定档项目=“不定档”；
 * 特殊处理无档=null；信封外异常 key 回落原值。</p>
 *
 * <p>总分 {@link #totalScore} 仅在不定档项目（项目 NO_GRADE=1）回填，定档项目恒为 null——
 * 对外名单维持“定档只公示等次、不公开精确分数”的口径，只有无等次可展示的不定档项目
 * 才用总分补足信息量；无总分（特殊处理/纯记录）同样为 null，前端显“—”。</p>
 */
@Data
public class PerfPublicRowView {
    /** 考核周期名 */
    private String cycleName;
    /** 姓名 */
    private String objname;
    /** 公示名单保存时的机构名快照 */
    private String orgname;
    /** 最终等次展示值（非原始 key；无档为 null） */
    private String grade;
    /**
     * 综合得分（4 位小数，直读 sheet.TOTALSCORE）。
     * 仅不定档项目有值；定档项目与无总分人员为 null。
     */
    private BigDecimal totalScore;
    /** 公示开始时刻 yyyyMMddHHmmss */
    private String publishBegin;
    /** 公示截止时刻 yyyyMMddHHmmss */
    private String publishEnd;
}
