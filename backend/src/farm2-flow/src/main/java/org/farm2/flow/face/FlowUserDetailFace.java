package org.farm2.flow.face;

import org.farm2.flow.dto.FlowUserDetailDto;

/**
 * 用户只读详情聚合 SPI（人工表单「用户详情」字段用），由 farm2-hr 实现。
 *
 * <p>在 farm2-flow 域内收口，使免管理权限的表单详情端点能取到 HR 数据，
 * 同时保持 flow→hr 的零编译依赖。
 *
 * @author SPL
 */
public interface FlowUserDetailFace {

    /**
     * 按登录名聚合用户只读详情（基础信息 + 当前任职 + 员工档案）。
     *
     * @param loginname 用户登录名
     * @return 只读详情；用户不存在返回 null
     */
    FlowUserDetailDto load(String loginname);
}
