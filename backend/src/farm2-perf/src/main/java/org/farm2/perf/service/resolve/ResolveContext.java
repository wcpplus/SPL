package org.farm2.perf.service.resolve;

import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.dto.UpChainView;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.dto.cycle.ConfSnapshot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 一次开窗（一个评价组）内全部单元共享的解析上下文（F2a-2）：
 * HR 状态快照、6 型名单分组与 360 组配置、走查链与在任任职缓存，杜绝同被评人多单元重复查库。
 * 由开窗服务在事务开始时一次性预载，解析器只读写本对象与 HR 只读服务。
 *
 * @author farm2-perf
 */
public class ResolveContext {

    private final String cycleId;
    private final HrEmpStatusClassifier.Snapshot hrSnapshot;
    /** key=sheetId|raterGroupId → 候选/选中名单（LSTATE 1/2，回避 3 已在 SQL 排除） */
    private final Map<String, List<PerfRaterList>> selectedRaters;
    /** 360 组冻结配置（判定直发档：PICKMODE=1，含全员/抽样两形态） */
    private final Map<String, ConfSnapshot.RaterGroup> raterGroupCfg;
    /** 被评人 → 汇报链走查结果（3/4 型与回退直属共享） */
    private final Map<String, UpChainView> chainCache = new HashMap<>();
    /** 被评人/链上人员 → 当前在任任职列表（主兼岗全含） */
    private final Map<String, List<HrEmpPosition>> postCache = new HashMap<>();
    /** 被评人 → 直属上级活体线（F2b-2：2 型与回退直属共享，null 也缓存防重复查库） */
    private final Map<String, HrEmpManager> managerCache = new HashMap<>();

    public ResolveContext(String cycleId, HrEmpStatusClassifier.Snapshot hrSnapshot,
                          Map<String, List<PerfRaterList>> selectedRaters,
                          Map<String, ConfSnapshot.RaterGroup> raterGroupCfg) {
        this.cycleId = cycleId;
        this.hrSnapshot = hrSnapshot;
        this.selectedRaters = selectedRaters;
        this.raterGroupCfg = raterGroupCfg;
    }

    public String getCycleId() {
        return cycleId;
    }

    public HrEmpStatusClassifier.Snapshot getHrSnapshot() {
        return hrSnapshot;
    }

    public static String raterKey(String sheetId, String raterGroupId) {
        return sheetId + "|" + raterGroupId;
    }

    /**
     * 该考核表在指定 360 组的有效评价人名单（详设 §6.3.1 状态机口径，2026-11-06 对齐）：
     * 中签/圈定（LSTATE=2）恒取；直发档（PICKMODE=1，含全员/抽样两形态）的 LSTATE=1=待发卷，
     * 非回避即入选发卷——覆盖抽样候选≤N 未抽签与撤销回避回退两类态 1；
     * HR 圈定档（PICKMODE=2）的 LSTATE=1=未圈定候选，不发卷；回避/未中签（LSTATE=3）已在 SQL 层排除。
     */
    public List<PerfRaterList> selectedOf(String sheetId, String raterGroupId) {
        List<PerfRaterList> rows = selectedRaters.getOrDefault(raterKey(sheetId, raterGroupId), List.of());
        ConfSnapshot.RaterGroup cfg = raterGroupCfg.get(raterGroupId);
        boolean directIssue = cfg != null && "1".equals(cfg.getPickMode());
        return rows.stream()
                .filter(r -> "2".equals(r.getLstate()) || (directIssue && "1".equals(r.getLstate())))
                .toList();
    }

    public UpChainView cachedChain(String objkey) {
        return chainCache.get(objkey);
    }

    public void putChain(String objkey, UpChainView view) {
        chainCache.put(objkey, view);
    }

    public List<HrEmpPosition> cachedPosts(String userkey) {
        return postCache.get(userkey);
    }

    public void putPosts(String userkey, List<HrEmpPosition> posts) {
        postCache.put(userkey, posts);
    }

    /** 是否已查过直属线（含 null=无有效上级的缓存结论） */
    public boolean hasCachedManager(String objkey) {
        return managerCache.containsKey(objkey);
    }

    public HrEmpManager cachedManager(String objkey) {
        return managerCache.get(objkey);
    }

    /** 直属线结果入缓存；line 允许为 null（无上级，避免重复查库） */
    public void putManager(String objkey, HrEmpManager line) {
        managerCache.put(objkey, line);
    }
}
