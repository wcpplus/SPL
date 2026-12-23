package org.farm2.flow.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 流程发布结果
 *
 * @author SPL
 */
@Data
public class FlowPublishResultDto {
    /** 新发布版本行 ID */
    private String versionid;
    /** 新发布版本号 */
    private Integer version;
    /** 非阻断警告（发布已完成；如 ROLE 规则候选人数超阈值的扇出提醒） */
    private List<String> warnings = new ArrayList<>();

    public FlowPublishResultDto(String versionid, Integer version) {
        this.versionid = versionid;
        this.version = version;
    }
}
