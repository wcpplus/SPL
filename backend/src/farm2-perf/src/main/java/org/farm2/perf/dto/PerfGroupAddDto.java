package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 新建分组入参（结构操作小窗：名/key 即时保存；权重可在弹窗顺手配置，其余属性在右侧面板随后编辑）。
 *
 * @author farm2-perf
 */
@Data
public class PerfGroupAddDto {
    /** 所属项目（必填） */
    @NotBlank
    @Size(max = 32)
    private String projectid;
    /** 父组 ID（必填；根唯一，不许挂 NONE；父必须为同项目聚合组） */
    @NotBlank
    @Size(max = 32)
    private String parentid;
    /** 分组 key（小写规则+保留词，项目内唯一，创建后锁定） */
    @NotBlank
    @Size(max = 16)  // R28 长度上限
    private String grpkey;
    /** 分组名 */
    @NotBlank
    @Size(max = 256)
    private String name;
    /** 组类型：1聚合组、2环评组、3引用组、4共评组（F7） */
    @NotBlank
    @Size(max = 1)
    private String grouptype;
    /** 在父聚合组眼中的权重（%），0~100，≤2 位小数；空=未配（按 0+warning）。根组系统内置不走本口 */
    private BigDecimal weight;
}
