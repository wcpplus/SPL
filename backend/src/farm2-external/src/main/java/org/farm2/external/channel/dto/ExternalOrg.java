package org.farm2.external.channel.dto;

import lombok.Data;

/**
 * 外部系统部门数据模型（Channel 层）
 * <p>
 * 表示一个外部系统（如企微）的部门，映射到 SKC 的 {@code LocalOrg}。
 * 关联通过 {@code LocalOrg.CODE = "WECOM_<exdeptid>"} 标识（v0.4.1 ADR D6）。
 *
 * @author wecom-integration 2026-08-29
 */
@Data
public class ExternalOrg {
    private String exdeptid;
    private String name;
    /** 父部门外部 ID（null = 根） */
    private String parentExdeptid;
    /** 排序 */
    private Integer order;
}
