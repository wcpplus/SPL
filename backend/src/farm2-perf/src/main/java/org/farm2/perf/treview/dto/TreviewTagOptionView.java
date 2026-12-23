package org.farm2.perf.treview.dto;

import lombok.Data;

/** 人才标签启用字典项的窄视图，供贴标窗和矩阵筛选使用。 */
@Data
public class TreviewTagOptionView {
    private String keyid;
    private String name;
    private String state;
    private Integer sortcode;
}
