package org.farm2.service.agent.perf;

import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Set;

/**
 * 绩效 Agent 数据视野（P7-3 D4/D10）。
 *
 * <p>三档：
 * <ul>
 *   <li>管理档：持有 147（perfAnalysis.view），#6 可查全员；PORTAL_PERF 不解锁个人明细；</li>
 *   <li>主管档：无 147 但汇报线下链非空，可见下属+本人；</li>
 *   <li>员工档：仅本人。</li>
 * </ul>
 *
 * <p>fail-closed：无登录态拒绝；下属查询异常/空集一律按"无下属"处理，绝不解释成全员。
 * 一轮对话内 scope 与下属集合缓存在 {@link AiAgentToolContext#attributes}，
 * 下属缓存 key 区分 directOnly，防止直接/全层级两种口径串用。
 */
@Service
public class PerfAgentPermissionService {

    private static final Logger log = LoggerFactory.getLogger(PerfAgentPermissionService.class);

    private static final String SCOPE_KEY = PerfAgentPermissionService.class.getName() + ".scope";
    private static final String SUB_KEY_PREFIX = PerfAgentPermissionService.class.getName() + ".subs.";
    private static final String SUB_DEGRADED_KEY = PerfAgentPermissionService.class.getName() + ".subs.degraded";

    /** 147 分析查看权（他人结果/全员明细的唯一管理档依据） */
    public static final String PERF_ANALYSIS_VIEW = "perfAnalysis.view";

    @Autowired
    private ActionPermissionFace actionPermissionFace;
    @Autowired
    private HrEmpManagerServiceInter managerService;

    public record PerfScope(boolean analysisAll, String loginname) {
        public boolean loggedIn() {
            return StringUtils.isNotBlank(loginname);
        }
    }

    public PerfScope resolveCached(AiAgentToolContext ctx) {
        if (ctx != null) {
            Object cached = ctx.getAttribute(SCOPE_KEY);
            if (cached instanceof PerfScope scope) {
                return scope;
            }
        }
        String login = PerfAgentToolSupport.loginname(ctx);
        if (login == null) {
            return new PerfScope(false, null);
        }
        boolean analysisAll = false;
        try {
            analysisAll = actionPermissionFace.has(PERF_ANALYSIS_VIEW);
        } catch (Exception e) {
            // 权限判定异常按无管理档处理（fail-closed），不影响本人查询
            log.warn("绩效 Agent 权限判定失败，按无 147 处理: {}", e.getClass().getSimpleName());
        }
        PerfScope scope = new PerfScope(analysisAll, login);
        if (ctx != null) {
            ctx.setAttribute(SCOPE_KEY, scope);
        }
        return scope;
    }

    /**
     * 主管汇报线下属集合（不含本人）。directOnly=true 仅直接下属，false 全层级。
     * 查询失败返回空集（=没有可见下属），调用方必须再并上本人，不得放大为全员。
     */
    public Set<String> subordinateKeys(AiAgentToolContext ctx, String loginname, boolean directOnly) {
        if (StringUtils.isBlank(loginname)) {
            return Set.of();
        }
        String cacheKey = SUB_KEY_PREFIX + directOnly;
        if (ctx != null) {
            Object cached = ctx.getAttribute(cacheKey);
            if (cached instanceof Set<?> set) {
                @SuppressWarnings("unchecked")
                Set<String> keys = (Set<String>) set;
                return keys;
            }
        }
        Set<String> keys;
        boolean degraded = false;
        try {
            Set<String> result = managerService.findSubChain(loginname, directOnly);
            keys = result == null ? Set.of() : result;
        } catch (Exception e) {
            log.warn("绩效 Agent 汇报线下链查询失败，按仅本人降级: {}", e.getClass().getSimpleName());
            keys = Set.of();
            degraded = true;
        }
        if (ctx != null) {
            ctx.setAttribute(cacheKey, keys);
            if (degraded) {
                ctx.setAttribute(SUB_DEGRADED_KEY, Boolean.TRUE);
            }
        }
        return Collections.unmodifiableSet(keys);
    }

    /** 本轮汇报线查询是否发生异常（区分"真无下属"与"暂时查不到"）。 */
    public boolean isSubordinateQueryDegraded(AiAgentToolContext ctx) {
        return ctx != null && Boolean.TRUE.equals(ctx.getAttribute(SUB_DEGRADED_KEY));
    }
}
