package org.farm2.perf.dto.interview;

import lombok.Data;

/**
 * 门户 E2 点评面谈办理摘要：当前登录人作为点评人的记录定位键。
 *
 * <p>P6-8 收口后参与查询只认 INTERVIEWERKEY，被点评人不再有菜单/门户办理入口，
 * 员工只读查看改由考核结果窗口的点评卡片承载。
 *
 * @author farm2-perf
 */
@Data
public class InterviewParticipantBrief {

    /** 点评面谈记录 ID（perfinterview_edit_win 开窗定位键） */
    private String interviewId;

    /** 周期 ID */
    private String cycleId;

    /** 考核表 ID */
    private String sheetId;
}
