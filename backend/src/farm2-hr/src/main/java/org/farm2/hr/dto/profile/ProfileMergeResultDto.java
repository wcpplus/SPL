package org.farm2.hr.dto.profile;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 档案字段合并写入结果（流程业务动作 HR_PROFILE_SAVE 的完成度输出口径）。
 *
 * @author SPL
 */
@Data
@AllArgsConstructor
public class ProfileMergeResultDto {
    /** 必填完成率：已填必填项/必填项总数（0~100；无必填项=100） */
    private int percent;
    /** 全部字段完成率：已填项/可填项总数（0~100；无可填项=100） */
    private int percentAll;
}
