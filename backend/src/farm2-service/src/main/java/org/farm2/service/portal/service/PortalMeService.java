package org.farm2.service.portal.service;

import org.farm2.service.portal.dto.PortalMeSummaryDto;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.dto.PortalPerfTodoDto;

import java.util.List;

/**
 * 员工自助聚合（SYS.login；服务端强制当前登录人收口，零他人标识入参）。
 *
 * @author SPL
 */
public interface PortalMeService {

    PortalMeSummaryDto buildSummary();

    /**
     * P6-4 E1：员工绩效待办（待确认两态计数＋待评票数，含直达开窗条目）。
     */
    PortalPerfTodoDto buildPerfTodos();

    /**
     * P6-4 E2：我参与的非归档周期列表（含五入口/公示布尔标志）。
     */
    List<PortalMyPerfCycleDto> buildMyPerfCycles();
}
