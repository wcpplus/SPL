package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 本月人事变动四格。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMonthlyChangesDto {

    /** 本月入职人数（事件口径） */
    private int entry;
    /** 本月转正人数（事件口径） */
    private int regular;
    /** 本月调岗人数（任职台账 CHANGETYPE=2，按人去重） */
    private int transfer;
    /** 本月离职/退休人数（事件口径，3+4 合并） */
    private int leave;
}
