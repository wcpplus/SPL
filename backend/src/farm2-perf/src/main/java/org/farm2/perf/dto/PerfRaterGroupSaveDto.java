package org.farm2.perf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 360 评价人组新建/编辑入参（P4-F1，项目级资源）。
 * 编辑时 projectid 由路径 id 对应已存行决定，入参该字段忽略。
 *
 * @author farm2-perf
 */
@Data
public class PerfRaterGroupSaveDto {
    /** 所属项目（新建必填；编辑忽略） */
    @Size(max = 32)
    private String projectid;
    /** 组名（项目内唯一） */
    @NotBlank
    @Size(max = 128)
    private String name;
    /** 候选范围 JSON：{posts,orgs,roles,users} 四维并集，至少一维非空 */
    @NotBlank
    private String scopejson;
    /** 圈人模式：1直接发卷、2HR圈定；空按 1 */
    private String pickmode;
    /** 评价人数 N：空=全员；直接发卷候选>N 随机取 N；HR圈定为建议人数 */
    private Integer ratercount;
    /** 最少有效票（空=不限；给值须 ≤N） */
    private Integer minrater;
    /** 备注 */
    @Size(max = 512)
    private String note;
    /** 目标位次（1 起）；仅编辑非空时项目内重排 */
    private Integer sortcode;
}
