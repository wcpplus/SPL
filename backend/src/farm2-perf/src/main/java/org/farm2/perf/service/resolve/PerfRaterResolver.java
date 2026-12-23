package org.farm2.perf.service.resolve;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.UpChainView;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.impl.PerfScopeResolver;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评分单元评价人解析器（F2a-2，纯只读组件）：按 EVALTYPE 1~7 把"配置型评价人规则"
 * 解析为具体登录名，失败按单元 FAILSAFE（1跳过/2回退直属/3转人工）收口。
 *
 * <p>不做任何写库；3/4 型走查链与在任任职经 {@link ResolveContext} 缓存，
 * 同一被评人多单元共享。HR 启用判定双闸：HR 状态 3/4（离职/退休）+ 账号启用闸。
 *
 * @author farm2-perf
 */
@Component
public class PerfRaterResolver {

    private final HrEmpManagerServiceInter hrEmpManagerService;
    private final HrEmpPositionServiceInter hrEmpPositionService;
    private final HrPositionServiceInter hrPositionService;
    private final PerfScopeResolver scopeResolver;

    public PerfRaterResolver(HrEmpManagerServiceInter hrEmpManagerService,
                             HrEmpPositionServiceInter hrEmpPositionService,
                             HrPositionServiceInter hrPositionService,
                             PerfScopeResolver scopeResolver) {
        this.hrEmpManagerService = hrEmpManagerService;
        this.hrEmpPositionService = hrEmpPositionService;
        this.hrPositionService = hrPositionService;
        this.scopeResolver = scopeResolver;
    }

    /** 单型原始解析 outcome（失败码与 PerfResolveFail.FAILTYPE 同口径） */
    private static final class RawOutcome {
        final List<String> keys;
        final String failType;
        final String reason;

        private RawOutcome(List<String> keys, String failType, String reason) {
            this.keys = keys;
            this.failType = failType;
            this.reason = reason;
        }

        static RawOutcome ok(Collection<String> keys) {
            return new RawOutcome(new ArrayList<>(new LinkedHashSet<>(keys)), null, null);
        }

        static RawOutcome fail(String failType, String reason) {
            return new RawOutcome(List.of(), failType, reason);
        }

        boolean ok() {
            return failType == null;
        }
    }

    /**
     * 解析入口：7 型直接 EXTRACT；1~6 型先原始解析，失败交 FAILSAFE 收口。
     */
    public RaterResolveResult resolve(Scheme.Unit unit, PerfSheet sheet, ResolveContext ctx) {
        if ("7".equals(unit.getEvaltype())) {
            return RaterResolveResult.extract();
        }
        RawOutcome raw;
        try {
            raw = switch (unit.getEvaltype()) {
                case "1" -> resolveSelf(sheet, ctx);
                case "2" -> resolveDirect(sheet, ctx);
                case "3" -> resolveChain(unit, sheet, ctx, true);
                case "4" -> resolveChain(unit, sheet, ctx, false);
                case "5" -> resolveNamed(unit, ctx);
                case "6" -> resolveRaterGroup(unit, sheet, ctx);
                default -> RawOutcome.fail(RaterResolveResult.FAIL_OTHER,
                        "评价人类型非法（1~7）：" + unit.getEvaltype());
            };
        } catch (RuntimeException e) {
            raw = RawOutcome.fail(RaterResolveResult.FAIL_OTHER, "评价人配置解析失败：" + e.getMessage());
        }
        if (raw.ok()) {
            return RaterResolveResult.build(raw.keys);
        }
        return applyFailsafe(unit, raw, sheet, ctx);
    }

    /*--------------------------------- 1 本人 / 2 直属 ---------------------------------*/

    private RawOutcome resolveSelf(PerfSheet sheet, ResolveContext ctx) {
        String self = sheet.getObjkey();
        List<String> active = activeOnly(List.of(self), ctx);
        return active.isEmpty()
                ? RawOutcome.fail(RaterResolveResult.FAIL_DISABLED, "本人账号停用或离职：" + self)
                : RawOutcome.ok(active);
    }

    /** 直属上级走活体链（非启动快照 MGRKEY；域模型两时点刻意分离），null/NONE 均判无上级 */
    private RawOutcome resolveDirect(PerfSheet sheet, ResolveContext ctx) {
        String objkey = sheet.getObjkey();
        //F2b-2：直属线并入上下文缓存（同被评人多单元/回退直属/开窗与对账共用，null 结论也缓存）
        HrEmpManager line;
        if (ctx.hasCachedManager(objkey)) {
            line = ctx.cachedManager(objkey);
        } else {
            line = hrEmpManagerService.getCurrentManager(objkey);
            ctx.putManager(objkey, line);
        }
        if (line == null || line.getManagerkey() == null
                || line.getManagerkey().isBlank() || "NONE".equals(line.getManagerkey())) {
            return RawOutcome.fail(RaterResolveResult.FAIL_NO_MANAGER, "无有效直属上级");
        }
        String mgr = line.getManagerkey();
        List<String> active = activeOnly(List.of(mgr), ctx);
        return active.isEmpty()
                ? RawOutcome.fail(RaterResolveResult.FAIL_DISABLED, "直属上级账号停用或离职：" + mgr)
                : RawOutcome.ok(active);
    }

    /*--------------------------------- 3 岗位 / 4 职务（链上匹配） ---------------------------------*/

    private RawOutcome resolveChain(Scheme.Unit unit, PerfSheet sheet, ResolveContext ctx,
                                    boolean byPost) {
        String label = byPost ? "岗位" : "职务";
        UpChainView chain = upChain(sheet.getObjkey(), ctx);
        switch (chain.getReason()) {
            case UpChainView.REASON_NO_MANAGER:
                return RawOutcome.fail(RaterResolveResult.FAIL_NO_MANAGER,
                        "无直属上级，无法沿汇报链匹配" + label);
            case UpChainView.REASON_RING, UpChainView.REASON_BROKEN, UpChainView.REASON_MAX_DEPTH:
                return RawOutcome.fail(RaterResolveResult.FAIL_CHAIN,
                        "汇报链异常（" + chainReasonText(chain.getReason()) + "），无法匹配" + label);
            default:
                break;//REASON_TOP：chain 非空，继续匹配
        }
        if (chain.getChain().isEmpty()) {
            return RawOutcome.fail(RaterResolveResult.FAIL_NO_MANAGER, "汇报链为空，无法匹配" + label);
        }

        Set<String> wanted = wantedIds(unit.getEvalref(), byPost ? "posts" : "duties");
        Map<String, List<HrEmpPosition>> postsOf = loadChainPosts(chain.getChain(), ctx);

        Set<String> hits = new LinkedHashSet<>();
        if (byPost) {
            for (List<HrEmpPosition> posts : postsOf.values()) {
                for (HrEmpPosition p : posts) {
                    if (wanted.contains(p.getPositionid())) {
                        hits.add(p.getUserkey());
                    }
                }
            }
        } else {
            //职务挂在岗位 DUTYID 上：先批量取链上岗位，再按职务 ID 匹配（避免逐岗位 N+1）
            Set<String> positionIds = new LinkedHashSet<>();
            for (List<HrEmpPosition> posts : postsOf.values()) {
                for (HrEmpPosition p : posts) {
                    positionIds.add(p.getPositionid());
                }
            }
            Map<String, HrPosition> positionMap = hrPositionService.findPositionsByIds(positionIds);
            for (List<HrEmpPosition> posts : postsOf.values()) {
                for (HrEmpPosition p : posts) {
                    HrPosition position = positionMap.get(p.getPositionid());
                    if (position != null && wanted.contains(position.getDutyid())) {
                        hits.add(p.getUserkey());
                    }
                }
            }
        }

        if (hits.isEmpty()) {
            return RawOutcome.fail(RaterResolveResult.FAIL_VACANCY,
                    "上级汇报链上无人在任配置的" + label);
        }
        List<String> active = activeOnly(hits, ctx);
        return active.isEmpty()
                ? RawOutcome.fail(RaterResolveResult.FAIL_DISABLED,
                        "链上匹配到的" + label + "人员账号均停用或离职")
                : RawOutcome.ok(active);
    }

    /** 链上人员在任任职批量装载（逐人缓存，未命中者一次批量查回填） */
    private Map<String, List<HrEmpPosition>> loadChainPosts(List<String> chain, ResolveContext ctx) {
        List<String> missing = new ArrayList<>();
        Map<String, List<HrEmpPosition>> out = new LinkedHashMap<>();
        for (String login : chain) {
            List<HrEmpPosition> cached = ctx.cachedPosts(login);
            if (cached != null) {
                out.put(login, cached);
            } else {
                missing.add(login);
            }
        }
        if (!missing.isEmpty()) {
            Map<String, List<HrEmpPosition>> loaded =
                    hrEmpPositionService.findCurrentPostsByUserKeys(missing);
            for (String login : missing) {
                List<HrEmpPosition> posts = loaded.getOrDefault(login, List.of());
                ctx.putPosts(login, posts);
                out.put(login, posts);
            }
        }
        return out;
    }

    private UpChainView upChain(String objkey, ResolveContext ctx) {
        UpChainView cached = ctx.cachedChain(objkey);
        if (cached != null) {
            return cached;
        }
        UpChainView view = hrEmpManagerService.findFirstUpChain(objkey);
        ctx.putChain(objkey, view);
        return view;
    }

    /*--------------------------------- 5 指定人 / 6 360 组 ---------------------------------*/

    private RawOutcome resolveNamed(Scheme.Unit unit, ResolveContext ctx) {
        JSONArray users = JSON.parseObject(unit.getEvalref()).getJSONArray("users");
        List<String> all = users == null ? List.of() : users.toList(String.class);
        List<String> active = activeOnly(all, ctx);
        return active.isEmpty()
                ? RawOutcome.fail(RaterResolveResult.FAIL_DISABLED, "指定人全部停用或离职")
                : RawOutcome.ok(active);
    }

    private RawOutcome resolveRaterGroup(Scheme.Unit unit, PerfSheet sheet, ResolveContext ctx) {
        String rgid = PerfEvalRefUtils.raterGroupIdOf(unit.getEvalref());
        List<PerfRaterList> rows = ctx.selectedOf(sheet.getId(), rgid);
        if (rows.isEmpty()) {
            return RawOutcome.fail(RaterResolveResult.FAIL_NOT_ENOUGH,
                    "360 评价人组无选中评价人（未中签/未圈定或候选不足下限）");
        }
        List<String> keys = new ArrayList<>();
        for (PerfRaterList row : rows) {
            keys.add(row.getCandidatekey());
        }
        List<String> active = activeOnly(keys, ctx);
        return active.isEmpty()
                ? RawOutcome.fail(RaterResolveResult.FAIL_DISABLED, "选中评价人账号均停用或离职")
                : RawOutcome.ok(active);
    }

    /*--------------------------------- FAILSAFE 收口 ---------------------------------*/

    /**
     * 失败三档：1 跳过（开窗服务建 NONE 占位任务+自动台账）；3 转人工（只建台账）；
     * 2/空 回退直属（再败转人工）。6/7 型配置期已禁止 2 档（PerfEvalRefUtils.checkFailsafe）。
     */
    private RaterResolveResult applyFailsafe(Scheme.Unit unit, RawOutcome raw,
                                             PerfSheet sheet, ResolveContext ctx) {
        String failsafe = unit.getFailsafe();
        if (failsafe == null || failsafe.isBlank()) {
            failsafe = "2";
        }
        if ("1".equals(failsafe)) {
            return RaterResolveResult.failed(RaterResolveResult.Action.SKIP, raw.failType, raw.reason);
        }
        if ("3".equals(failsafe)) {
            return RaterResolveResult.failed(RaterResolveResult.Action.MANUAL, raw.failType, raw.reason);
        }
        RawOutcome direct = resolveDirect(sheet, ctx);
        if (direct.ok()) {
            RaterResolveResult r = RaterResolveResult.build(direct.keys);
            r.setFallbackDirect(true);
            r.setReason("原评价人解析失败（" + raw.reason + "），按失败策略回退直属上级");
            return r;
        }
        return RaterResolveResult.failed(RaterResolveResult.Action.MANUAL, raw.failType,
                raw.reason + "；回退直属上级也失败：" + direct.reason);
    }

    /*--------------------------------- 工具 ---------------------------------*/

    /** 启用双闸：先滤 HR 离职/退休（3/4），再过账号启用闸（停用/删除/接口账号） */
    private List<String> activeOnly(Collection<String> logins, ResolveContext ctx) {
        if (logins == null || logins.isEmpty()) {
            return List.of();
        }
        Map<String, String> hrStatus = ctx.getHrSnapshot().statusCodes();
        List<String> hrOk = new ArrayList<>();
        for (String login : logins) {
            if (login == null || login.isBlank()) {
                continue;
            }
            String code = hrStatus.get(login);
            if (!"3".equals(code) && !"4".equals(code)) {
                hrOk.add(login);
            }
        }
        if (hrOk.isEmpty()) {
            return List.of();
        }
        return new ArrayList<>(scopeResolver.enabledOnly(hrOk));
    }

    private Set<String> wantedIds(String evalref, String key) {
        JSONArray arr = JSON.parseObject(evalref).getJSONArray(key);
        Set<String> ids = new LinkedHashSet<>();
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                String id = arr.getJSONObject(i).getString("id");
                if (id != null && !id.isBlank()) {
                    ids.add(id.trim());
                }
            }
        }
        return ids;
    }

    private String chainReasonText(String reason) {
        return switch (reason) {
            case UpChainView.REASON_RING -> "检测到汇报环";
            case UpChainView.REASON_BROKEN -> "汇报链断裂";
            case UpChainView.REASON_MAX_DEPTH -> "汇报链超过深度上限";
            default -> "终止码 " + reason;
        };
    }
}
