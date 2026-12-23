package org.farm2.perf.dto.interview;

import lombok.Data;

/**
 * 考核结果窗口·点评面谈卡片只读视图（P6-8）。
 *
 * <p>仅在点评面谈已完成（FINISHTIME 非空）时返回；无记录或未完成返回 null，前端不渲染卡片。
 * 本人查看走 perfResult.mine（126）零门槛，他人查看须 perfAnalysis.view（147），服务层另有归属硬闸。
 *
 * @author farm2-perf
 */
@Data
public class InterviewResultCardView {
    /** 点评面谈记录 ID */
    private String id;
    /** 周期 ID */
    private String cycleId;
    /** 考核表 ID */
    private String sheetId;
    /** 点评人登录名 */
    private String interviewerKey;
    /** 点评人姓名快照 */
    private String interviewerName;
    /** 点评面谈日期 yyyyMMdd */
    private String intvDate;
    /** 点评富文本正文（已白名单消毒） */
    private String raterContent;
    /** 完成时间 yyyyMMddHHmmss */
    private String finishTime;
}
