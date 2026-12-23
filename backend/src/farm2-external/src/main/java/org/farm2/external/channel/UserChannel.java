package org.farm2.external.channel;

import org.farm2.external.channel.dto.ExternalUser;
import org.farm2.external.channel.dto.PageResult;

/**
 * 外部系统用户 Channel 接口
 * <p>
 * v0.4.1 ADR D3：按"能力维度"拆 4 个 Channel 接口（User / Org / Auth / Message）。
 * 每个外部系统（企微 / 钉钉 / 飞书）提供独立实现。
 * <p>
 * 调用方（Service）按 {@link org.farm2.external.enums.ExternalSource} 路由到对应实现。
 *
 * @author wecom-integration 2026-08-29
 */
public interface UserChannel {

    /**
     * 拉取指定外部部门下的用户列表（分页）
     *
     * @param exdeptid 外部部门 ID（null = 全员）
     * @param offset 起始位置
     * @param limit 单页条数
     */
    PageResult<ExternalUser> listUsers(String exdeptid, int offset, int limit);

    /**
     * 按外部用户 ID 查详情
     */
    ExternalUser getUser(String exuserid);
}
