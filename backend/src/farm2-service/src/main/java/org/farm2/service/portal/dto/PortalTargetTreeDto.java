package org.farm2.service.portal.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * HR 门户"目标分解"嵌套树节点（POST /api/portal/hr/target-tree）。
 * 四级目标树（1企业/2部门/3岗位/4个人，可跳层挂载）按 PARENTID 嵌套组树，支持森林（多根）；
 * 结构与具体图表形态无关，矩形树图/旭日图均可直接消费。
 * 面积口径=目标数量：叶子 value=1，父节点 value=所有叶子后代累计（图表父块角度/面积由孩子 value 之和决定）；
 * totalCount=子树全部节点数（含自身），供提示语展示"下属目标 N 个"（=totalCount-1）。
 *
 * @author SPL
 */
@Data
@NoArgsConstructor
public class PortalTargetTreeDto {

    /** 目标 ID（perf_target.ID） */
    private String id;
    /** 目标名称 */
    private String name;
    /** 层级码：1企业/2部门/3岗位/4个人 */
    private String tgtlevel;
    /** 状态：1启用/0禁用（删除态 9 不下发）；禁用由前端灰显 */
    private String state;
    /** 扇区/块面积值：叶子=1，父=叶子后代累计数 */
    private int value;
    /** 子树节点总数（含自身） */
    private int totalCount;
    /** 直接子节点（SORTCODE 升序；叶子为空集合） */
    private List<PortalTargetTreeDto> children = new ArrayList<>();

    public PortalTargetTreeDto(String id, String name, String tgtlevel, String state) {
        this.id = id;
        this.name = name;
        this.tgtlevel = tgtlevel;
        this.state = state;
    }
}
