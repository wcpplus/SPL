package org.farm2.perf.dto.interview;

import lombok.Data;

/**
 * P6-9 门户员工待办·点评面谈条目（我作为点评人、尚未提交完成）。
 * 不带富文本正文，只承载待办列表展示与办结窗开窗定位键。
 *
 * @author farm2-perf
 */
@Data
public class InterviewTodoItemView {

    /** 点评面谈记录 ID（门户办结窗 openInterview 定位键） */
    private String interviewId;

    /** 周期 ID */
    private String cycleId;

    /** 考核表 ID */
    private String sheetId;

    /** 周期名称（待办行副行展示） */
    private String cycleName;

    /** 考核项目（方案）名称，待办行首标题；项目软删时为 null，前端回退周期名 */
    private String projectName;

    /** 被点评人登录名 */
    private String objKey;

    /** 被点评人姓名 */
    private String objName;
}
