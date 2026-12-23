package org.farm2.service.agent;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 智能体 HR 数据视野权限服务（M2 R1，方案《M2-业务工具包与数据权限方案设计》第二节）。
 *
 * <p>三档视野：
 * <ul>
 *   <li><b>PORTAL_HR 持有者</b>：全量直通；</li>
 *   <li><b>有职务</b>（主岗 DUTYID≠NONE 且职等已维护）：主岗机构含下级子树（TREECODE 前缀）
 *       且目标有效职等 ≤ 自己（有效职等=职务管理职等优先、岗位专业职等兜底）；</li>
 *   <li><b>无职务</b>（含无主岗、有职务但职等未维护）：仅本人。</li>
 * </ul>
 *
 * <p>fail-closed 边界：无登录态→全不可见；主岗机构被物理删除（TREECODE=null）→子树为空集；
 * 目标人职等未维护→哨兵 MAX_VALUE-1→比任何真实职等大→对非 PORTAL_HR 一律不可见。
 * 本人恒可见（与"无职务=仅本人"同口径，含职务者机构被删的极端边界）。
 *
 * <p>使用约定：明细工具一律"取候选 userkeys → {@link #filterWithSuppressed} → 计数/富化"，
 * 不写各自过滤逻辑；一轮对话内多次工具调用经 {@link #resolveScopeCached} 复用同一视野快照。
 */
@Service
public class HrAgentPermissionService {

    /** 职等未维护哨兵（与 farm2-hr 汇报推导同值：比任何真实 levelnum 大） */
    public static final int GRADE_NUM_UNKNOWN = Integer.MAX_VALUE - 1;

    /** 请求级缓存键（AiAgentToolContext.attributes） */
    private static final String SCOPE_ATTR_KEY = HrAgentPermissionService.class.getName() + ".scope";

    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private ActionPermissionFace actionPermissionFace;

    /**
     * 调用方视野快照。
     *
     * @param portalHr    持有 PORTAL_HR 权限点（全量直通，其余字段无意义）
     * @param dutyHolder  有职务档（主岗挂职务且职等已维护）；false=无职务档（仅本人）
     * @param loginname   调用方登录名（无登录态=null）
     * @param orgTreecode 主岗机构 TREECODE（机构被物理删除=null=子树空集）
     * @param levelnum    有效职等数值（未维护=哨兵 {@link #GRADE_NUM_UNKNOWN}，不落 null 三态）
     */
    public record AgentHrScope(boolean portalHr, boolean dutyHolder, String loginname,
                               String orgTreecode, int levelnum) {
    }

    /**
     * 过滤结果。
     *
     * @param visibleUserkeys 视野内 userkeys（保持候选顺序，只读）
     * @param suppressedCount 被视野挡住的人数（"另有 N 人超出可见范围"的 N 由此出；
     *                        工具不得自行前后两次计数）
     */
    public record FilterResult(Set<String> visibleUserkeys, int suppressedCount) {
    }

    /**
     * 解析调用方视野（每次调用都查库；一轮对话内请用 {@link #resolveScopeCached}）。
     * PORTAL_HR 判定走 ActionPermissionFace（当前线程登录态，Agent 运行链路与入参 user 同人）。
     */
    public AgentHrScope resolveScope(FarmUserContext user) {
        if (user == null || StringUtils.isBlank(user.getLoginname())) {
            // 无登录态：fail-closed（明细工具据 loginname=null 判拒绝执行）
            return new AgentHrScope(false, false, null, null, GRADE_NUM_UNKNOWN);
        }
        String loginname = user.getLoginname();
        if (actionPermissionFace.has("PORTAL_HR")) {
            return new AgentHrScope(true, false, loginname, null, GRADE_NUM_UNKNOWN);
        }
        List<Map<String, Object>> rows = hrEmpPositionDao.findMainGradeInfos(List.of(loginname));
        if (rows.isEmpty()) {
            // 无主岗 → 无职务档（仅本人）
            return new AgentHrScope(false, false, loginname, null, GRADE_NUM_UNKNOWN);
        }
        Map<String, Object> row = rows.get(0);
        String treecode = asString(row.get("TREECODE"));
        int levelnum = toLevelnum(row.get("LEVELNUM"));
        boolean hasDuty = "1".equals(asString(row.get("HASDUTY")));
        // 调用方职等未维护 → 视为无职务（拍板：保守默认 fail-closed）
        boolean dutyHolder = hasDuty && levelnum != GRADE_NUM_UNKNOWN;
        return new AgentHrScope(false, dutyHolder, loginname, treecode, levelnum);
    }

    /**
     * 请求级缓存版：同一 AiAgentToolContext（=同一轮 Agent 对话）内只解析一次，
     * 后续工具调用复用快照（视野在一轮对话内不变化，且避免重复 SQL）。
     */
    public AgentHrScope resolveScopeCached(AiAgentToolContext ctx) {
        Object cached = ctx.getAttribute(SCOPE_ATTR_KEY);
        if (cached instanceof AgentHrScope scope) {
            return scope;
        }
        AgentHrScope scope = resolveScope(ctx.getCurrentUser());
        ctx.setAttribute(SCOPE_ATTR_KEY, scope);
        return scope;
    }

    /** 一批 userkey 按视野过滤（明细工具统一出口；PORTAL_HR 直通） */
    public Set<String> filterVisibleUserkeys(AgentHrScope scope, Collection<String> userkeys) {
        return filterWithSuppressed(scope, userkeys).visibleUserkeys();
    }

    /**
     * 过滤 + 被挡人数。视野内计数=过滤后集合大小（不下推 SQL，与明细同一路径防口径漂移）。
     */
    public FilterResult filterWithSuppressed(AgentHrScope scope, Collection<String> userkeys) {
        Set<String> candidates = new LinkedHashSet<>();
        if (userkeys != null) {
            for (String key : userkeys) {
                if (StringUtils.isNotBlank(key)) {
                    candidates.add(key);
                }
            }
        }
        if (candidates.isEmpty()) {
            return new FilterResult(Set.of(), 0);
        }
        if (scope.portalHr()) {
            return new FilterResult(Collections.unmodifiableSet(candidates), 0);
        }
        Set<String> visible = new LinkedHashSet<>();
        // 本人恒可见（无职务档唯一可见者；职务者机构被删 fail-closed 时也保留本人）
        if (scope.loginname() != null && candidates.contains(scope.loginname())) {
            visible.add(scope.loginname());
        }
        // 有职务档：他人须"机构子树内 + 有效职等 ≤ 自己"双条件；
        // 职等哨兵/机构树码缺失任一即 fail-closed 不查他人（resolveScope 已保证，此处再防御）
        if (scope.dutyHolder() && scope.levelnum() != GRADE_NUM_UNKNOWN
                && StringUtils.isNotBlank(scope.orgTreecode())) {
            List<String> others = candidates.stream()
                    .filter(key -> !key.equals(scope.loginname()))
                    .toList();
            if (!others.isEmpty()) {
                Map<String, Map<String, Object>> rowsByUser = rowsByUserkey(
                        hrEmpPositionDao.findMainGradeInfos(others));
                for (String key : others) {
                    Map<String, Object> row = rowsByUser.get(key);
                    if (row == null) {
                        continue; // 无主岗 → 无法核验机构与职等 → 不可见
                    }
                    String tree = asString(row.get("TREECODE"));
                    if (tree == null || !tree.startsWith(scope.orgTreecode())) {
                        continue; // 机构不在调用方子树内（含目标机构被删）
                    }
                    if (toLevelnum(row.get("LEVELNUM")) > scope.levelnum()) {
                        continue; // 目标职等更高（含未维护=哨兵）→ 不可见
                    }
                    visible.add(key);
                }
            }
        }
        return new FilterResult(Collections.unmodifiableSet(visible),
                candidates.size() - visible.size());
    }

    // ============================== 内部件 ==============================

    private static Map<String, Map<String, Object>> rowsByUserkey(List<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> byUser = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            Object userkey = row.get("USERKEY");
            if (userkey != null) {
                byUser.put(asString(userkey), row);
            }
        }
        return byUser;
    }

    /** LEVELNUM 列值 → int；null（职等未维护/职等行被删）落哨兵 */
    private static int toLevelnum(Object levelnum) {
        return levelnum instanceof Number n ? n.intValue() : GRADE_NUM_UNKNOWN;
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
