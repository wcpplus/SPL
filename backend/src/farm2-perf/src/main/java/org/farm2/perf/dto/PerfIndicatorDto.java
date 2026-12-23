package org.farm2.perf.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 指标 DTO（入参/详情 VO）。
 * typeIds 为非表列（分类归属 rel，随指标同事务删旧插新）；
 * values 为非表列（指标值 perf_ivalue，R23 随指标同事务删旧插新，数组顺序=位次）。
 *
 * @author farm2-perf
 */
@Data
public class PerfIndicatorDto {
    private String id;
    /** 创建必填且全局唯一，编辑时后端锁定忽略 */
    @NotBlank
    @Size(max = 64)
    private String indkey;
    @NotBlank
    @Size(max = 256)
    private String name;
    /** 不绑传 NONE（空也归一 NONE） */
    private String targetid;
    /** 得分公式（可空=按值得分四态；坐标五段式 {grp.unit.item.INDKEY.VALUEKEY}）；本批只存储，P3 执行 */
    @Size(max = 2048)
    private String scoreformula;
    @Size(max = 512)
    private String tags;
    private String content;
    @Size(max = 512)
    private String note;
    /** 分类归属（非表列，rel 多对多） */
    private List<String> typeIds;
    /** 指标值（非表列，perf_ivalue 随指标同事务删旧插新，至少 1 个，数组顺序=位次） */
    @Valid
    private List<PerfIvalueDto> values;
}
