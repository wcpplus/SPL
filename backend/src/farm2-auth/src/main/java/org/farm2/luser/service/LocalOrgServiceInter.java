package org.farm2.luser.service;

import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiOrgsDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Map;

/**
 * 组织机构
 *
 * @author cbtg自动生成  2025-1-2 22:01:57
 */
public interface LocalOrgServiceInter {

    public LocalOrg insertLocalOrgEntity(LocalOrg localOrg);

    public LocalOrg editLocalOrgEntity(LocalOrg localOrg);

    public void delLocalOrg(String id);

    public LocalOrg getLocalOrgById(String id);

    /**
     * 按 code 查 LocalOrg（v0.4.1 企微对接：查同步时是否已存在）
     *
     * @param code 组织机构编码
     * @return LocalOrg 或 null（不存在）
     */
    public LocalOrg getLocalOrgByCode(String code);

    public List<LocalOrg> getLocalOrgs(DataQuery query);

    public DataResult searchLocalOrg(DataQuery query);

    public int getLocalOrgNum(DataQuery query);

    /**
     * 批量统计机构人员数量（直属人数 + 含下级累计人数），排除逻辑删除(STATE=9)的用户。
     * 一次 SQL 按 ORGID 分组取直属人数，再按 TREECODE 前缀内存汇总，避免逐机构 count 的 N+1。
     *
     * @param orgRows 机构行（Map 需含 ID；TREECODE 缺失时视为根，累计为全部人数）
     * @return key=机构ID，value=[直属人数, 含下级累计人数]
     */
    Map<String, int[]> getOrgUserCounts(List<Map<String, Object>> orgRows);

    /**
     * 移动树节点
     *
     * @param ids
     * @param id
     */
    void moveLocalOrgs(List<String> ids, String id);

    /**
     * 自动设置排序号
     *
     * @param ids
     */
    void autoSort(List<String> ids);

    public List<LocalOrg> getOrgPath(String orgid);

    /**
     * 从外部同步全部机构
     *
     * @param orgs
     */
    public void syncOrgs(ApiOrgsDto orgs, LocalUser apiUser);

    /**
     * 重新计算 treecode 字段（v0.4.2 D 企微多级同步专用）
     * <p>
     * 场景：企微多级部门同步时，{@code editLocalOrgEntity} 不会自动重算 treecode。
     * 在回写 parentid 后必须显式调本方法刷新 treecode，否则 {@code getOrgPath}、
     * LIKE 查祖先等依赖 treecode 的场景会失准。
     * <p>
     * 实现：内部调 {@code initTreeCode}（私有方法，递归算父→子的 treecode 拼接）。
     *
     * @param orgId 要重算的机构 ID
     */
    void rebuildTreeCode(String orgId);
}
