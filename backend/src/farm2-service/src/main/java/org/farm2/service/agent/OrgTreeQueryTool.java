package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.tools.db.DataQuery;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 工具：组织机构结构与人数查询（org_tree_query）。
 *
 * <p>机构树取 LocalOrg 全量；人数=当前在任主岗（ISMAIN=1/STATE=1/ENDDATE=NONE）按机构计，
 * 子树人数按 TREECODE 前缀汇总——与员工管理列表机构过滤同口径
 * （门户无机构人数视图，不与门户对账）。
 */
public class OrgTreeQueryTool implements AiAgentTool {

    private final LocalOrgServiceInter localOrgService;
    private final HrEmpPositionDao hrEmpPositionDao;

    public OrgTreeQueryTool(LocalOrgServiceInter localOrgService, HrEmpPositionDao hrEmpPositionDao) {
        this.localOrgService = localOrgService;
        this.hrEmpPositionDao = hrEmpPositionDao;
    }

    @Override
    public String name() {
        return "org_tree_query";
    }

    @Override
    public String displayName() {
        return "组织机构查询";
    }

    @Override
    public String description() {
        return "查询公司组织机构结构与人数：顶级机构列表、某个机构的直接下级、某机构人数。"
                + "当用户询问公司有哪些部门、某部门下级机构、某机构/部门有多少人时使用。"
                + "参数 org_name：机构名称（不传=返回顶级机构列表；支持精确或模糊匹配）。"
                + "口径：人数按员工当前在任主岗所在机构统计，机构人数含下级子树（与员工管理列表机构过滤同口径）。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"org_name\":{\"type\":\"string\",\"description\":\"机构名称（可选；不传返回顶级机构列表）\"}"
                + "}}";
    }

    @Override
    public String visibleActionKey() {
        return HrAgentToolSupport.VISIBLE_PORTAL_HR;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        List<LocalOrg> orgs = localOrgService.getLocalOrgs(DataQuery.getInstance().setCount(false));
        Map<String, Integer> directCounts = countByOrg(
                hrEmpPositionDao.findMainGradeInfos(hrEmpPositionDao.findCurrentMainUserKeys()));
        String orgName = HrAgentToolSupport.argString(argsJson, "org_name");
        if (StringUtils.isBlank(orgName)) {
            return renderRootsWithChildren(rootsOf(orgs), orgs, directCounts);
        }
        List<LocalOrg> matches = findMatches(orgs, orgName);
        if (matches.isEmpty()) {
            return "未找到名称包含「" + orgName + "」的机构。可换一个关键词重试，"
                    + "或不传 org_name 查询顶级机构列表。";
        }
        if (matches.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append("名称包含「").append(orgName).append("」的机构共 ").append(matches.size())
                    .append(" 个，请明确要查哪一个：");
            int limit = Math.min(matches.size(), HrAgentToolSupport.LIST_LIMIT);
            for (int i = 0; i < limit; i++) {
                sb.append(i > 0 ? "、" : "").append(matches.get(i).getName());
            }
            if (matches.size() > limit) {
                sb.append("……（仅列前 ").append(limit).append(" 个）");
            }
            return sb.toString();
        }
        return renderOrgDetail(matches.get(0), orgs, directCounts);
    }

    /** 主岗行（findMainGradeInfos 结果）按 ORGID 计数 */
    static Map<String, Integer> countByOrg(List<Map<String, Object>> mainRows) {
        Map<String, Integer> counts = new HashMap<>();
        for (Map<String, Object> row : mainRows) {
            Object orgid = row.get("ORGID");
            if (orgid != null) {
                counts.merge(String.valueOf(orgid), 1, Integer::sum);
            }
        }
        return counts;
    }

    /** 机构名匹配：先精确后包含（保持入参顺序，结果确定） */
    static List<LocalOrg> findMatches(List<LocalOrg> orgs, String name) {
        List<LocalOrg> exact = new ArrayList<>();
        List<LocalOrg> like = new ArrayList<>();
        for (LocalOrg org : orgs) {
            if (org.getName() == null) {
                continue;
            }
            if (org.getName().equals(name)) {
                exact.add(org);
            } else if (org.getName().contains(name)) {
                like.add(org);
            }
        }
        return exact.isEmpty() ? like : exact;
    }

    /** 顶级机构：parentid 为空/NONE，或父机构已不存在（悬空按顶级展示） */
    static List<LocalOrg> rootsOf(List<LocalOrg> orgs) {
        Map<String, LocalOrg> byId = byId(orgs);
        List<LocalOrg> roots = new ArrayList<>();
        for (LocalOrg org : orgs) {
            String parentid = org.getParentid();
            if (StringUtils.isBlank(parentid) || "NONE".equals(parentid) || !byId.containsKey(parentid)) {
                roots.add(org);
            }
        }
        return roots;
    }

    /** 直接下级（保持入参顺序） */
    static List<LocalOrg> childrenOf(List<LocalOrg> orgs, String parentId) {
        List<LocalOrg> children = new ArrayList<>();
        for (LocalOrg org : orgs) {
            if (parentId.equals(org.getParentid())) {
                children.add(org);
            }
        }
        return children;
    }

    /** 子树人数（含本机构）：TREECODE 前缀汇总；目标 TREECODE 缺失时只计本机构 */
    static int subtreeCount(LocalOrg target, List<LocalOrg> orgs, Map<String, Integer> directCounts) {
        String prefix = target.getTreecode();
        int sum = 0;
        for (LocalOrg org : orgs) {
            if (org.getId().equals(target.getId())
                    || (StringUtils.isNotBlank(prefix) && org.getTreecode() != null
                    && org.getTreecode().startsWith(prefix))) {
                sum += directCounts.getOrDefault(org.getId(), 0);
            }
        }
        return sum;
    }

    private static Map<String, LocalOrg> byId(List<LocalOrg> orgs) {
        Map<String, LocalOrg> byId = new LinkedHashMap<>();
        for (LocalOrg org : orgs) {
            byId.put(org.getId(), org);
        }
        return byId;
    }

    /** 顶级机构渲染（联调修订：顺带列一级部门——"公司有哪些部门"才有用） */
    private static String renderRootsWithChildren(List<LocalOrg> roots, List<LocalOrg> orgs,
                                                  Map<String, Integer> directCounts) {
        if (roots.isEmpty()) {
            return "系统中未维护任何组织机构。";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("公司顶级机构：");
        int limit = Math.min(roots.size(), HrAgentToolSupport.LIST_LIMIT);
        for (int i = 0; i < limit; i++) {
            LocalOrg root = roots.get(i);
            if (i > 0) {
                sb.append("；");
            }
            sb.append(root.getName()).append("（含下级共 ")
                    .append(subtreeCount(root, orgs, directCounts)).append(" 人）");
            List<LocalOrg> children = childrenOf(orgs, root.getId());
            if (!children.isEmpty()) {
                sb.append("，其下共设 ").append(children.size()).append(" 个一级部门：");
                int climit = Math.min(children.size(), HrAgentToolSupport.LIST_LIMIT);
                for (int j = 0; j < climit; j++) {
                    LocalOrg child = children.get(j);
                    if (j > 0) {
                        sb.append("、");
                    }
                    sb.append(child.getName()).append("（含下级共 ")
                            .append(subtreeCount(child, orgs, directCounts)).append(" 人）");
                }
                if (children.size() > climit) {
                    sb.append("……（仅列前 ").append(climit).append(" 个）");
                }
            }
        }
        sb.append("。可用 org_name 参数查询某个机构的下级与人数。"
                + "（口径：人数按员工当前在任主岗所在机构统计，含下级子树）");
        return sb.toString();
    }

    private static String renderOrgDetail(LocalOrg target, List<LocalOrg> orgs,
                                          Map<String, Integer> directCounts) {
        StringBuilder sb = new StringBuilder();
        sb.append("机构「").append(target.getName()).append("」：本机构在编 ")
                .append(directCounts.getOrDefault(target.getId(), 0)).append(" 人，含下级共 ")
                .append(subtreeCount(target, orgs, directCounts)).append(" 人。");
        List<LocalOrg> children = childrenOf(orgs, target.getId());
        if (children.isEmpty()) {
            sb.append("无下级机构。");
        } else {
            sb.append("直接下级 ").append(children.size()).append(" 个：");
            int limit = Math.min(children.size(), HrAgentToolSupport.LIST_LIMIT);
            for (int i = 0; i < limit; i++) {
                LocalOrg child = children.get(i);
                if (i > 0) {
                    sb.append("；");
                }
                sb.append(child.getName()).append("（含下级共 ")
                        .append(subtreeCount(child, orgs, directCounts)).append(" 人）");
            }
            if (children.size() > limit) {
                sb.append("……（仅列前 ").append(limit).append(" 个）");
            }
            sb.append("。");
        }
        sb.append("（口径：人数按员工当前在任主岗所在机构统计，含下级子树；与员工管理列表机构过滤同口径）");
        return sb.toString();
    }
}
