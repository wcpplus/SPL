package org.farm2.external.channel;

import org.farm2.external.channel.dto.ExternalOrg;

import java.util.List;

/**
 * 外部系统组织（部门）Channel 接口
 *
 * @author wecom-integration 2026-08-29
 */
public interface OrgChannel {

    /**
     * 拉取指定父部门下的子部门列表
     *
     * @param parentExdeptid 父部门外部 ID（null = 根）
     */
    List<ExternalOrg> listSubOrgs(String parentExdeptid);

    /**
     * 按外部部门 ID 查详情
     */
    ExternalOrg getOrg(String exdeptid);
}
