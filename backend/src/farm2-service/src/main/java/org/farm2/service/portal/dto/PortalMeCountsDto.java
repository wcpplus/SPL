package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 员工自助三砖：我的待办 / 我的申请（全部）/ 审批中（运行中实例）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalMeCountsDto {

    /** P6-9：原 myTodo（仅流程待办）下线——员工待办合计统一由前端 usePortalTodoBadge 单例
     * （流程+绩效四类）承载，hero 待办砖与顶栏角标同源，避免两个口径漂移。 */
    /** 全部申请总数（含已完成）；2026-12-03 起顶部 hero 大数字改用 myApplying，本字段保留给全部口径/兼容 */
    private int myApply;
    /** 进行中（STATE=1）申请数，顶部 hero 与移动卡片主数字使用 */
    private int myApplying;
}
