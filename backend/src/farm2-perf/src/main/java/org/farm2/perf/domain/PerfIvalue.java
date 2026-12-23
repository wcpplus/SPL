package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 指标值（R23 平权重构：主值与附加值同构，废弃 perf_ifield 附加字段模型）
 * 对应表 perf_ivalue；随指标整体保存（同事务删旧插新，uk 不含 STATE），不设独立维护端点。
 *
 * @author farm2-perf
 */
@Data
public class PerfIvalue {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    /** 1开放、0禁用、9删除（随指标重写恒物理删插，恒为 1） */
    private String state;
    private String note;
    /** 所属指标 */
    private String indid;
    /** 值 key（小写字母开头；同指标唯一；公式第五段/AI 占位符；单值指标默认 value） */
    private String valuekey;
    /** 值名称（如"季度新签额""客户满意度档""完成证据"） */
    private String name;
    /** 3数字/11选项单选/1文本/2长文本/4日期/7附件（编码同 farm2-form FormFieldType） */
    private String valuetype;
    /** 数字型下限，NULL=不限 */
    private BigDecimal minval;
    /** 数字型上限，NULL=不限 */
    private BigDecimal maxval;
    /** 数字型小数位数（0=整数，0~6，默认2；录入/展示精度约束，其他型强制 NULL） */
    private Integer scale;
    /** 数字型计量单位 */
    private String unit;
    /** 选项型(11)清单 JSON：[{label,value,score}]，其他型为 NULL */
    private String options;
    /** 附件型(7)扩展名白名单（逗号分隔，命名同 form_field.EXNAMES；空=全局白名单） */
    private String exnames;
    /** 1必填、0非必填（评价录入校验；作用域按评价任务类型，P4 定义） */
    private String isrequired;
    /**
     * 1佐证值、0计分值（R27：仅数字/选项型可标）。佐证=照常录入留痕但不参与得分：
     * 不计入"多计分值须配公式"判定、得分公式不得引用、残票判定与无公式单值直取均排除。
     */
    private String isassist;
    /** 填写提示（纯文本≤200，评价人录入控件下方可见；空白归一 NULL；全类型通用，P2 挂接可覆盖） */
    private String inputtip;
    /** 文本族(1/2)值最大长度，NULL=不限制 */
    private Integer validlen;
    /** 位次（作用域=INDID，随保存按数组顺序重排） */
    private Integer sortcode;
}
