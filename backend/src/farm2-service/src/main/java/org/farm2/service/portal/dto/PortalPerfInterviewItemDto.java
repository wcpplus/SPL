package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * P6-9 门户 E1 待办条目·点评面谈：当前登录人作为点评人、尚未提交完成的记录。
 * 点击后由前端按 interviewId 直开点评面谈办结窗，不经过列表页。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalPerfInterviewItemDto {

    /** 点评面谈记录 ID（办结窗开窗定位键） */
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
