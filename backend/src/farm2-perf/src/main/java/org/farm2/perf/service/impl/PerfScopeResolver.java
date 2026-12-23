package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.OrgTreeCode;
import org.farm2.perf.utils.PerfScopeJsonUtils;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 考核范围解析器（P4-F1-3，详设 §5.1 D-1）。
 *
 * <p>四维并集去重：岗位（主兼岗在任）∪ 机构（treecode 子树在任主岗）∪ 角色（KEYID 成员）∪ 指定人。
 * 全部查询在 SQL 层带账号闸（STATE=1 且 TYPE≠9），本类只做分批、并集与交集。
 * <ul>
 *   <li>POSTSCOPE（项目考核范围）：四维并集后，再与"当前在任主岗"全员取交集——
 *       试用在名单、离职/无主岗不进考核；空范围=全员在任主岗。</li>
 *   <li>SCOPEJSON（360 候选范围）：四维并集即结果，不做主岗交集（兼岗人员也可作为评价人），
 *       空范围按业务保存期已拦截（F1-2），此处空集返回空集。</li>
 * </ul>
 * 分批 500（详设 IN 查询防 IN 列表过长）。
 *
 * @author farm2-perf
 */
@Component
public class PerfScopeResolver {

    /** IN 查询单批上限（详设 §5.1） */
    private static final int BATCH = 500;

    @Resource
    private PerfScopeMapper scopeMapper;

    /**
     * 解析项目考核范围 POSTSCOPE（旧裸数组兼容=posts 维）；null/全空=全员在任主岗。
     *
     * @return 去重后的 loginname 集合
     */
    public Set<String> resolveProjectScope(String scopeJson) {
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(
                scopeJson == null ? null
                        : PerfScopeJsonUtils.normalizeScope(scopeJson, "考核范围", false));
        Set<String> all = union(parts);
        //空范围=全员：直接取在任主岗全集；非空=并集∩在任主岗（交集闸排除离职/试用/无主岗）
        if (all.isEmpty()) {
            return new LinkedHashSet<>(scopeMapper.findAllCurrentMainUsers());
        }
        all.retainAll(scopeMapper.findAllCurrentMainUsers());
        return all;
    }

    /**
     * 解析 360 组候选范围（含 users 指定人维）；不做主岗交集。
     */
    public Set<String> resolveRaterScope(String scopeJson) {
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(
                PerfScopeJsonUtils.normalizeScope(scopeJson, "候选范围", true));
        return union(parts);
    }

    /** 四维并集（LinkedHashSet 保序去重） */
    private Set<String> union(PerfScopeJsonUtils.ScopeParts parts) {
        Set<String> result = new LinkedHashSet<>();
        for (List<String> batch : partition(parts.posts())) {
            result.addAll(scopeMapper.findUsersByPositionIds(batch));
        }
        if (!parts.orgs().isEmpty()) {
            List<String> treeCodes = new ArrayList<>();
            for (List<String> batch : partition(parts.orgs())) {
                for (OrgTreeCode o : scopeMapper.findOrgTreeCodes(batch)) {
                    treeCodes.add(o.getTreecode());
                }
            }
            //treecode 数量=选中机构数，仍按 BATCH 分批防超长 OR LIKE
            for (List<String> batch : partition(treeCodes)) {
                result.addAll(scopeMapper.findMainUsersByOrgTreeCodes(batch));
            }
        }
        for (List<String> batch : partition(parts.roles())) {
            result.addAll(scopeMapper.findUsersByRoleKeys(batch));
        }
        for (List<String> batch : partition(parts.users())) {
            result.addAll(scopeMapper.filterEnabledLoginnames(batch));
        }
        return result;
    }

    /** 测试/后续切片可复用：仅过启用账号闸 */
    public Set<String> enabledOnly(Collection<String> loginnames) {
        Set<String> result = new LinkedHashSet<>();
        for (List<String> batch : partition(new ArrayList<>(loginnames))) {
            result.addAll(scopeMapper.filterEnabledLoginnames(batch));
        }
        return result;
    }

    /**
     * F1b 知情卡评价人姓名解析：loginname → 姓名 批量投影（只过启用账号闸），
     * 查不到的登录名不在 Map 中，由调用方回退显示登录名。
     */
    public java.util.Map<String, String> nameMap(Collection<String> loginnames) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        if (loginnames == null || loginnames.isEmpty()) {
            return out;
        }
        for (List<String> batch : partition(new ArrayList<>(new LinkedHashSet<>(loginnames)))) {
            for (org.farm2.perf.domain.NameRow row : scopeMapper.findNameRows(batch)) {
                out.putIfAbsent(row.getUserkey(), row.getName());
            }
        }
        return out;
    }

    /** 固定大小分批（subList 视图，只读传给 MyBatis；空列表返回空） */
    private List<List<String>> partition(List<String> all) {
        List<List<String>> batches = new ArrayList<>();
        for (int from = 0; from < all.size(); from += BATCH) {
            batches.add(all.subList(from, Math.min(from + BATCH, all.size())));
        }
        return batches;
    }
}
