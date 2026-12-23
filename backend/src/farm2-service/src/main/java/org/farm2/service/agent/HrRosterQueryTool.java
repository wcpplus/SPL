package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：员工花名册查询（hr_roster_query）。
 *
 * <p>searchRoster 的 limitUserkeys 交集收敛原生契合三档视野：非 PORTAL_HR 先把视野内
 * userkeys 算出来（filterWithSuppressed 统一出口）再作为 limit 传入，count 与数据共用
 * 同一 WHERE——<b>返回的视野内总数即部门级计数载体</b>（"我们部门多少人/试用几个"）。
 * profileFields 固定传空集（防动态档案列把未打码身份证等塞进结果行，脱敏拍板破功）。
 * 默认 HR_STATUS=0,1,2（离职/退休默认不可见，模型可显式传状态码）。
 */
public class HrRosterQueryTool implements AiAgentTool {

    private static final Set<String> VALID_STATUS = Set.of("0", "1", "2", "3", "4");

    private final HrEmpRosterServiceInter rosterService;
    private final HrEmpStatusClassifier classifier;
    private final HrAgentPermissionService permissionService;
    private final HrPositionDao hrPositionDao;
    private final HrEmpPositionDao hrEmpPositionDao;
    private final LocalOrgServiceInter localOrgService;

    public HrRosterQueryTool(HrEmpRosterServiceInter rosterService,
                             HrEmpStatusClassifier classifier,
                             HrAgentPermissionService permissionService,
                             HrPositionDao hrPositionDao,
                             HrEmpPositionDao hrEmpPositionDao,
                             LocalOrgServiceInter localOrgService) {
        this.rosterService = rosterService;
        this.classifier = classifier;
        this.permissionService = permissionService;
        this.hrPositionDao = hrPositionDao;
        this.hrEmpPositionDao = hrEmpPositionDao;
        this.localOrgService = localOrgService;
    }

    @Override
    public String name() {
        return "hr_roster_query";
    }

    @Override
    public String displayName() {
        return "花名册查询";
    }

    @Override
    public String description() {
        return "查询员工花名册：按机构、姓名/登录名关键字、岗位名称、任职状态统计与列出"
                + "视野内人员（姓名+机构+岗位+状态+入职日期），并返回视野内总人数。"
                + "当用户询问某部门/团队有哪些人、多少人、某状态（如试用期）有几个人，"
                + "或\"公司有没有某岗位的人/某岗位有多少人\"时使用。"
                + "参数 org：机构名称（可选，精确优先、模糊兜底——问\"某部门/项目组有哪些人、多少人\"用此参数，"
                + "含下级机构，如\"WCP项目组\"\"研发部\"）；"
                + "keyword：姓名或登录名关键字（可选，只匹配姓名/登录名，不匹配岗位名）；"
                + "position：岗位名称关键字（可选，模糊匹配当前主岗岗位名——问岗位有没有人用此参数，"
                + "如\"软件研发工程师\"，不要用 keyword 搜岗位名）；"
                + "status：任职状态码逗号串（0未入职/1试用/2正式/3离职/4退休，默认 0,1,2 即不含离职退休）。"
                + "结果按调用方职务范围过滤，名单最多列 20 人。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"org\":{\"type\":\"string\",\"description\":\"机构名称（可选，含下级机构）\"},"
                + "\"keyword\":{\"type\":\"string\",\"description\":\"姓名或登录名关键字（可选，不匹配岗位名）\"},"
                + "\"position\":{\"type\":\"string\",\"description\":\"岗位名称关键字（可选，模糊匹配岗位名）\"},"
                + "\"status\":{\"type\":\"string\",\"description\":\"任职状态码逗号串，如 1,2；默认 0,1,2\"}"
                + "}}";
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        HrAgentPermissionService.AgentHrScope scope = permissionService.resolveScopeCached(ctx);
        if (scope.loginname() == null) {
            return HrAgentToolSupport.NEED_LOGIN;
        }
        String keyword = HrAgentToolSupport.argString(argsJson, "keyword");
        String positionKw = HrAgentToolSupport.argString(argsJson, "position");
        String orgKw = HrAgentToolSupport.argString(argsJson, "org");
        String statusCsv = normalizeStatus(HrAgentToolSupport.argString(argsJson, "status"));
        // 机构名 → orgid（先精确后包含、多候选报歧义——与 org_tree_query 同策略）；
        // 服务端按机构过滤（含下级子树，员工管理列表同口径），不再让模型从 20 人名单自行按机构归类
        String orgid = null;
        if (StringUtils.isNotBlank(orgKw)) {
            List<LocalOrg> matches = OrgTreeQueryTool.findMatches(
                    localOrgService.getLocalOrgs(DataQuery.getInstance().setCount(false)), orgKw);
            if (matches.isEmpty()) {
                return "未找到名称包含「" + orgKw + "」的机构。可换一个关键词重试。";
            }
            if (matches.size() > 1) {
                List<String> names = new ArrayList<>();
                int limit = Math.min(matches.size(), HrAgentToolSupport.LIST_LIMIT);
                for (int i = 0; i < limit; i++) {
                    names.add(matches.get(i).getName());
                }
                return "名称包含「" + orgKw + "」的机构共 " + matches.size() + " 个，请明确要查哪一个："
                        + String.join("、", names) + "。";
            }
            orgid = matches.get(0).getId();
            orgKw = matches.get(0).getName(); // 口径行展示规范名（用户可能给的模糊词）
        }
        // 岗位名模糊 → 岗位主数据命中 → 当前主岗人集（联调实踩：keyword 只配姓名/登录名，
        // "有没有软件研发工程师"拿 keyword 搜永远 0 命中——岗位查人必须走独立通道）
        java.util.Set<String> positionUserkeys = null;
        int matchedPositionCount = 0;
        if (StringUtils.isNotBlank(positionKw)) {
            List<String> positionIds = findPositionIdsByName(positionKw);
            if (positionIds.isEmpty()) {
                return "未找到名称包含「" + positionKw + "」的岗位"
                        + "（口径：岗位主数据当前名称模糊匹配，不含已删除岗位）。";
            }
            matchedPositionCount = positionIds.size();
            positionUserkeys = new java.util.HashSet<>();
            for (String positionId : positionIds) {
                positionUserkeys.addAll(hrEmpPositionDao.findUserKeysByPositionId(positionId));
            }
        }
        // 视野收敛：PORTAL_HR 不限；其余档位以全量用户为候选过滤（可见覆盖面供文案）
        List<String> limitUserkeys = null;
        int visibleCoverage = -1;
        int universeSize = -1;
        if (!scope.portalHr()) {
            java.util.Set<String> universe = HrAgentToolSupport.loadSnapshot(ctx, classifier).universe();
            HrAgentPermissionService.FilterResult fr = permissionService.filterWithSuppressed(scope, universe);
            // 拷贝可变副本再求交集（fr.visibleUserkeys() 为不可变 Set，直接 retainAll 抛 UOE——联调实踩）
            java.util.Set<String> scopeVisible = new java.util.HashSet<>(fr.visibleUserkeys());
            if (positionUserkeys != null) {
                scopeVisible.retainAll(positionUserkeys);
            }
            limitUserkeys = new ArrayList<>(scopeVisible);
            visibleCoverage = fr.visibleUserkeys().size();
            universeSize = universe.size();
        } else if (positionUserkeys != null) {
            limitUserkeys = new ArrayList<>(positionUserkeys);
        }
        DataQuery query = new DataQuery().setPage(1).setPageSize(HrAgentToolSupport.LIST_LIMIT);
        query.addRule(new DBRule("HR_STATUS", statusCsv, "="));
        if (orgid != null) {
            // ORGID 规则由 roster 共享装配器转机构子树（TREECODE 前缀，员工管理列表机构过滤同口径）
            query.addRule(new DBRule("ORGID", orgid, "="));
        }
        if (StringUtils.isNotBlank(keyword)) {
            // default 规则由 roster 共享装配器统一转 NAME/LOGINNAME like（门户同款）
            query.addRule(new DBRule("default", keyword, "="));
        }
        DataResult result = rosterService.searchRoster(query, List.of(), limitUserkeys);
        return render(result, visibleCoverage, universeSize, scope, keyword, positionKw, matchedPositionCount, orgKw);
    }

    /** 岗位主数据按名称模糊查 id（仅有效岗位；别名 A. 前缀与联查装配一致） */
    private List<String> findPositionIdsByName(String positionKw) {
        DataResult result = hrPositionDao.queryData(DataQuery.getInstance()
                .addRule(new DBRule("A.NAME", positionKw, "like"))
                .addRule(new DBRule("A.STATE", "1", "="))
                .setCount(false).setPageSizeAll());
        List<String> ids = new ArrayList<>();
        for (org.farm2.hr.domain.HrPosition position : result.getData(org.farm2.hr.domain.HrPosition.class)) {
            ids.add(position.getId());
        }
        return ids;
    }

    /** 状态码归一：非法码剔除；全非法/缺省回落 0,1,2（离职/退休默认不可见） */
    static String normalizeStatus(String raw) {
        if (StringUtils.isBlank(raw)) {
            return "0,1,2";
        }
        Set<String> valid = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String code = part.trim();
            if (VALID_STATUS.contains(code)) {
                valid.add(code);
            }
        }
        return valid.isEmpty() ? "0,1,2" : String.join(",", valid);
    }

    /**
     * 渲染（审查 L2：suppressed 候选为全员 universe，与查询条件无关，"另有 N 人未列出"易误导——
     * 改用"可见范围覆盖面"中性表述；与 profile_query 的"条件命中被挡"语义显式区分）。
     */
    static String render(DataResult result, int visibleCoverage, int universeSize,
                         HrAgentPermissionService.AgentHrScope scope, String keyword,
                         String positionKw, int matchedPositionCount, String orgName) {
        StringBuilder sb = new StringBuilder();
        sb.append("视野内共 ").append(result.getTotalSize()).append(" 人");
        if (StringUtils.isNotBlank(orgName)) {
            sb.append("（机构「").append(orgName).append("」含下级）");
        }
        if (StringUtils.isNotBlank(keyword)) {
            sb.append("（关键字：").append(keyword).append("）");
        }
        if (StringUtils.isNotBlank(positionKw)) {
            sb.append("（岗位名包含「").append(positionKw).append("」");
            if (matchedPositionCount > 1) {
                sb.append("，匹配 ").append(matchedPositionCount).append(" 个岗位");
            }
            sb.append("）");
        }
        sb.append("。");
        List<Map<String, Object>> rows = result.getData();
        if (!rows.isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                String org = str(r.get("ORGNAME"));
                String position = str(r.get("POSITIONNAME"));
                String entry = HrAgentToolSupport.isoDate(str(r.get("ENTRYDATE")));
                lines.add(str(r.get("NAME"))
                        + "（" + (org == null ? "未分配机构" : org)
                        + (position == null || "—".equals(position) ? "" : "，" + position)
                        + "，" + HrAgentToolSupport.statusName(str(r.get("STATUSCODE")))
                        + (entry == null ? "" : "，" + entry + " 入职") + "）");
            }
            if (result.getTotalSize() > rows.size()) {
                sb.append("仅列前 ").append(rows.size()).append(" 人：");
            }
            sb.append(String.join("；", lines)).append("。");
        }
        if (!scope.portalHr() && visibleCoverage >= 0) {
            sb.append("您的可见范围共覆盖全公司 ").append(visibleCoverage)
                    .append("/").append(universeSize).append(" 人。");
        }
        sb.append("（口径：总数=视野内满足条件人数；视野：")
                .append(HrAgentToolSupport.scopeLabel(scope)).append("）");
        return sb.toString();
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
