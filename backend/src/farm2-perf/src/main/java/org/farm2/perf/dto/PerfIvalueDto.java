package org.farm2.perf.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 指标值 DTO（R23：随指标整体保存删旧插新）。
 * 不带 indid/审计列/id——位次由数组顺序决定，无独立生命周期。
 *
 * @author farm2-perf
 */
@Data
public class PerfIvalueDto {
    /** 值 key（小写字母开头的小写字母/数字/下划线 2~64 位；公式第五段；同指标唯一；新建可改、保存后锁定） */
    @NotBlank
    @Size(max = 64)
    private String valuekey;
    @NotBlank
    @Size(max = 128)
    private String name;
    /** 3数字/11选项单选/1文本/2长文本/4日期/7附件（编码同 FormFieldType） */
    @NotBlank
    private String valuetype;
    /** 数字型下限（其他型强制清空） */
    private BigDecimal minval;
    /** 数字型上限（其他型强制清空） */
    private BigDecimal maxval;
    /** 数字型小数位数（0=整数，0~6，空按默认 2；其他型强制清空） */
    private Integer scale;
    /** 数字型计量单位（其他型强制清空） */
    @Size(max = 32)
    private String unit;
    /** 选项型(11)选项清单（≥2 项；其他型强制清空） */
    @Valid
    private List<PerfOptionItem> options;
    /** 附件型(7)扩展名白名单（逗号分隔；空=全局白名单；其他型强制清空） */
    @Size(max = 256)
    private String exnames;
    /** 1必填、0非必填 */
    private String isrequired;
    /** 1佐证值、0计分值（R27：仅数字/选项型生效，他型归一 0；佐证=录入留痕不参与得分） */
    private String isassist;
    /** 填写提示（纯文本≤200；评价人录入控件下方展示；空白归一 null；全类型通用） */
    @Size(max = 200)
    private String inputtip;
    /** 文本族(1/2)值最大长度，空=不限制（其他型强制清空） */
    private Integer validlen;
}
