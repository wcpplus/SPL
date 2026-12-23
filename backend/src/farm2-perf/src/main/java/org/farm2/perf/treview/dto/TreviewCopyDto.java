package org.farm2.perf.treview.dto;

import lombok.Data;

/**
 * 盘点项目复制入参（TR-19 复议，做法 A）：只复制规则不复制名单与运行结果。
 *
 * @author farm2-perf
 */
@Data
public class TreviewCopyDto {
    /** 源盘点项目 ID（作废项目不可复制） */
    private String sourceId;
    /** 新项目名称，空则后端用"源名-副本" */
    private String newName;
}
