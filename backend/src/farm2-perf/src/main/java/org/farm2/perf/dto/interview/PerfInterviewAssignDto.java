package org.farm2.perf.dto.interview;

import lombok.Data;

import java.util.List;

/** 单条/批量添加与缺失补齐共用；已有不同点评人必须先删除旧记录。 */
@Data
public class PerfInterviewAssignDto {
    private List<String> sheetIds;
    private String interviewerKey;
}
