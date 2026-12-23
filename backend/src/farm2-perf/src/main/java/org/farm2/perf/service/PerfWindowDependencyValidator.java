package org.farm2.perf.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.utils.PerfWindowMaterializer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评价窗口依赖校验件（F2c-1，P4-详设 §19.3）：纯函数、无 DAO 依赖，数据由调用方一次性装载传入。
 *
 * <p>三入口同一把尺：①单元保存 PerfEunitServiceImpl ②组保存 PerfGroupServiceImpl.checkRefgroups
 * 均调 {@link #validateOrThrow}（仅 ERROR 抛首条，WARNING 放行）；③项目校验器
 * PerfProjectValidator 调 {@link #validate} 全量收集，ERROR 进 E7、WARNING 进 W14/W15。
 *
 * <p>规则与分级（D-21/D-22/D-23 拍板，D-25 修订：时序冲突保存期降级警告）：
 * <ol>
 *   <li>单窗形状【ERROR 硬拦】：WINDJSON 为 {"start":"D±N","end":"D±N"}，界 ±3650、起≤止
 *       （{@link PerfWindowMaterializer}）；非法数据进库会导致周期启动物化异常，必须拦；
 *       空串=不配窗，合法；</li>
 *   <li>单元边 E1【W14 警告】：u.SHOWUNITS 含 v → v 是 u 的前置；两边都配窗且
 *       v 止偏移 > u 起偏移时警告（运行期可能看到空白回显），单边空窗豁免；</li>
 *   <li>组边 E2【W14 警告】：g.REFGROUPS 含 h（全对全连坐）→ 双方都有配窗单元且
 *       max(h 各单元止偏移) > min(g 各单元起偏移) 时警告，任一侧无配窗单元豁免；</li>
 *   <li>REFGROUPS 环检测【W15 警告】：DFS 多组间接环也报（环的危害仅是时序无解，时序既已降级
 *       为警告，环不拦保存；E1 因同组前排限制天然无环）。</li>
 * </ol>
 *
 * @author farm2-perf
 */
@Component
public class PerfWindowDependencyValidator {

    /** 严重级：ERROR=保存口硬拦；WARNING=允许保存，仅校验器/保存后提示 */
    public enum Severity { ERROR, WARNING }

    /** 警告码：W14 窗口时序冲突；W15 只读引用循环依赖 */
    public static final String W_WINDOW_ORDER = "W14";
    public static final String W_REF_CYCLE = "W15";
    /** 形状错误码（沿用 E7） */
    public static final String E_BAD_WINDOW = "E7";

    /** 校验问题：severity 决定保存口拦截/放行；unitId/groupId 供校验器定位，可空 */
    public record Issue(String code, String message, Severity severity, String unitId, String groupId) {
    }

    /** 解析后的单窗偏移（起/止） */
    private record WindowOffsets(int start, int end) {
    }

    /**
     * 单窗形状校验+归一（F2c-1 从组保存 checkWindjson 平移，单元/组两处存储共用同一把尺）。
     *
     * @return 归一后的 {"start":"D±N","end":"D±N"} JSON 串；空白入参返回 null（=不配窗）
     * @throws RuntimeException 形状/界/起≤止非法时抛友好消息
     */
    public static String normalizeWindjson(String raw) {
        String v = StringUtils.trimToNull(raw);
        if (v == null) {
            return null;
        }
        JSONObject obj;
        try {
            obj = JSON.parseObject(v);
        } catch (Exception e) {
            throw new RuntimeException("评价窗口不是合法 JSON 对象");
        }
        String start = obj == null ? null : obj.getString("start");
        String end = obj == null ? null : obj.getString("end");
        int startOffset;
        int endOffset;
        try {
            startOffset = PerfWindowMaterializer.parseOffset(start);
            endOffset = PerfWindowMaterializer.parseOffset(end);
        } catch (IllegalArgumentException ex) {
            throw new RuntimeException(ex.getMessage() + ":" + v);
        }
        if (startOffset > endOffset) {
            throw new RuntimeException("评价窗口起偏移不能晚于止偏移（" + fmtOffset(startOffset)
                    + " > " + fmtOffset(endOffset) + "）");
        }
        //LinkedHashMap 显式 put 保序（Map.of 无序）；归一保留 D±N 原形
        Map<String, String> normalized = new LinkedHashMap<>();
        normalized.put("start", start.trim());
        normalized.put("end", end.trim());
        return JSON.toJSONString(normalized);
    }

    /**
     * 全量校验（只收集不抛）。
     *
     * @param groups 项目内全部组（含 REFGROUPS/GRPKEY/组型）
     * @param units  项目内全部有效单元（含 WINDJSON/SHOWUNITS/UNITKEY）
     * @return 问题列表，空=通过
     */
    public List<Issue> validate(List<PerfGroup> groups, List<PerfEunit> units) {
        List<Issue> issues = new ArrayList<>();
        if (groups == null) {
            groups = List.of();
        }
        if (units == null) {
            units = List.of();
        }

        //索引：grpkey→组；组 ID→组；单元按组归集、unitkey→单元
        Map<String, PerfGroup> groupByGrpKey = new HashMap<>();
        Map<String, PerfGroup> groupById = new HashMap<>();
        for (PerfGroup g : groups) {
            groupById.put(g.getId(), g);
            if (StringUtils.isNotBlank(g.getGrpkey())) {
                groupByGrpKey.put(g.getGrpkey(), g);
            }
        }
        Map<String, Map<String, PerfEunit>> unitsByGroupAndKey = new HashMap<>();
        Map<String, List<PerfEunit>> unitsByGroup = new HashMap<>();
        for (PerfEunit u : units) {
            unitsByGroupAndKey.computeIfAbsent(u.getGroupid(), k -> new HashMap<>())
                    .put(u.getUnitkey(), u);
            unitsByGroup.computeIfAbsent(u.getGroupid(), k -> new ArrayList<>()).add(u);
        }

        //规则 1：单窗形状（解析成功者进偏移缓存供 E1/E2 复用，坏串只报一次不参与时序比较）
        Map<String, WindowOffsets> windowByUnitId = new HashMap<>();
        for (PerfEunit u : units) {
            if (StringUtils.isBlank(u.getWindjson())) {
                continue;
            }
            try {
                JSONObject obj = JSON.parseObject(u.getWindjson());
                int s = PerfWindowMaterializer.parseOffset(obj == null ? null : obj.getString("start"));
                int e = PerfWindowMaterializer.parseOffset(obj == null ? null : obj.getString("end"));
                if (s > e) {
                    issues.add(new Issue(E_BAD_WINDOW, "单元「" + u.getName() + "」评价窗口起偏移不能晚于止偏移（"
                            + fmtOffset(s) + " > " + fmtOffset(e) + "）", Severity.ERROR,
                            u.getId(), u.getGroupid()));
                    continue;
                }
                windowByUnitId.put(u.getId(), new WindowOffsets(s, e));
            } catch (RuntimeException ex) {
                issues.add(new Issue(E_BAD_WINDOW, "单元「" + u.getName() + "」" + ex.getMessage(),
                        Severity.ERROR, u.getId(), u.getGroupid()));
            }
        }

        //规则 2：单元边 E1（SHOWUNITS；同组前排，保存期已保证合法，悬空 key 防御性跳过）
        for (PerfEunit u : units) {
            WindowOffsets own = windowByUnitId.get(u.getId());
            if (own == null || StringUtils.isBlank(u.getShowunits())) {
                continue;
            }
            Map<String, PerfEunit> siblings = unitsByGroupAndKey.getOrDefault(u.getGroupid(), Map.of());
            List<String> keys;
            try {
                keys = JSON.parseArray(u.getShowunits(), String.class);
            } catch (RuntimeException ex) {
                continue;//坏 JSON 由 SHOWUNITS 既有保存/E7 规则报，不重复
            }
            for (String key : keys == null ? List.<String>of() : keys) {
                PerfEunit pre = siblings.get(key);
                if (pre == null) {
                    continue;
                }
                WindowOffsets preWin = windowByUnitId.get(pre.getId());
                if (preWin == null) {
                    continue;//前置单元未配窗=单边空窗，豁免
                }
                if (preWin.end() > own.start()) {
                    issues.add(new Issue(W_WINDOW_ORDER, "回显源单元「" + pre.getName() + "」窗止 "
                            + fmtOffset(preWin.end()) + " 晚于本单元「" + u.getName() + "」窗起 "
                            + fmtOffset(own.start()) + "，前置窗未先关：运行期该单元可能看到空白回显（只读回显建议前关后开）",
                            Severity.WARNING, u.getId(), u.getGroupid()));
                }
            }
        }

        //规则 3：组边 E2（REFGROUPS 全对全；仅评价组）
        for (PerfGroup g : groups) {
            if (!"2".equals(g.getGrouptype()) || StringUtils.isBlank(g.getRefgroups())) {
                continue;
            }
            List<Integer> ownStarts = new ArrayList<>();
            for (PerfEunit u : unitsByGroup.getOrDefault(g.getId(), List.of())) {
                WindowOffsets w = windowByUnitId.get(u.getId());
                if (w != null) {
                    ownStarts.add(w.start);
                }
            }
            if (ownStarts.isEmpty()) {
                continue;//本组无配窗单元=单边空窗，整条组边豁免
            }
            int minOwnStart = ownStarts.stream().mapToInt(Integer::intValue).min().orElseThrow();
            List<String> refKeys;
            try {
                refKeys = JSON.parseArray(g.getRefgroups(), String.class);
            } catch (RuntimeException ex) {
                continue;//坏 JSON 由 checkRefgroups 保存期/E7 既有规则报
            }
            for (String key : refKeys == null ? List.<String>of() : refKeys) {
                PerfGroup ref = groupByGrpKey.get(StringUtils.trimToEmpty(key));
                if (ref == null) {
                    continue;//悬空引用由保存期勾稽拦截，防御性跳过
                }
                int maxRefEnd = Integer.MIN_VALUE;
                for (PerfEunit u : unitsByGroup.getOrDefault(ref.getId(), List.of())) {
                    WindowOffsets w = windowByUnitId.get(u.getId());
                    if (w != null && w.end() > maxRefEnd) {
                        maxRefEnd = w.end();
                    }
                }
                if (maxRefEnd == Integer.MIN_VALUE) {
                    continue;//被引组无配窗单元=单边空窗，豁免
                }
                if (maxRefEnd > minOwnStart) {
                    issues.add(new Issue(W_WINDOW_ORDER, "只读引用分组「" + ref.getName() + "」推导的时序要求：被引组最晚窗止 "
                            + fmtOffset(maxRefEnd) + " 晚于本组「" + g.getName() + "」最早窗起 "
                            + fmtOffset(minOwnStart) + "，被引组单元窗未先关：运行期可能读到未完成数据（建议前关后开）",
                            Severity.WARNING, null, g.getId()));
                }
            }
        }

        //规则 4：REFGROUPS 环检测（DFS；多组间接环；环按节点集去重只报一次）
        detectRefCycles(groups, groupByGrpKey, issues);
        return issues;
    }

    /**
     * 保存口便捷方法（D-25）：仅 {@link Severity#ERROR}（窗口形状非法）抛首条回滚；
     * WARNING（时序冲突/循环依赖）放行，由前端保存后调 validate 项目体检呈现 W14/W15。
     */
    public void validateOrThrow(List<PerfGroup> groups, List<PerfEunit> units) {
        for (Issue issue : validate(groups, units)) {
            if (issue.severity() == Severity.ERROR) {
                throw new RuntimeException(issue.message());
            }
        }
    }

    /**
     * DFS 环检测：每个根组独立 DFS，仅以 onStack（递归栈）判环——不能用全局 visited 短路，
     * 否则环上节点在根遍历时被标记后，沿边再遇会直接返回，环永远不可达。
     * 配置级数据量（组数量小），重复遍历可接受；环按节点集归一去重。
     */
    private void detectRefCycles(List<PerfGroup> groups, Map<String, PerfGroup> groupByGrpKey,
                                 List<Issue> issues) {
        Set<String> reportedCycleKeys = new HashSet<>();
        for (PerfGroup root : groups) {
            if (StringUtils.isBlank(root.getGrpkey())) {
                continue;
            }
            dfsCycle(root.getGrpkey(), new ArrayList<>(), new HashSet<>(),
                    groupByGrpKey, reportedCycleKeys, issues);
        }
    }

    private void dfsCycle(String grpKey, List<String> path, Set<String> onStack,
                          Map<String, PerfGroup> groupByGrpKey,
                          Set<String> reportedCycleKeys, List<Issue> issues) {
        if (onStack.contains(grpKey)) {
            //环=栈中首次出现该节点到栈尾的闭包；节点集排序归一，同一环从不同入口只报一次
            List<String> cycle = new ArrayList<>(path.subList(path.indexOf(grpKey), path.size()));
            String dedupKey = new java.util.TreeSet<>(cycle).toString();
            if (reportedCycleKeys.add(dedupKey)) {
                PerfGroup g = groupByGrpKey.get(grpKey);
                String groupId = g == null ? null : g.getId();
                issues.add(new Issue(W_REF_CYCLE, "只读引用分组存在循环依赖:" + String.join("→", cycle)
                        + "→" + grpKey + "，窗口时序约束无解，建议解除循环引用",
                        Severity.WARNING, null, groupId));
            }
            return;
        }
        PerfGroup g = groupByGrpKey.get(grpKey);
        if (g == null || StringUtils.isBlank(g.getRefgroups())) {
            return;
        }
        List<String> refKeys;
        try {
            refKeys = JSON.parseArray(g.getRefgroups(), String.class);
        } catch (RuntimeException ex) {
            return;
        }
        onStack.add(grpKey);
        path.add(grpKey);
        for (String key : refKeys == null ? List.<String>of() : refKeys) {
            String k = StringUtils.trimToNull(key);
            if (k != null) {
                dfsCycle(k, path, onStack, groupByGrpKey, reportedCycleKeys, issues);
            }
        }
        path.remove(path.size() - 1);
        onStack.remove(grpKey);
    }

    /** 偏移量人话格式：5→D+5、-3→D-3 */
    private static String fmtOffset(int n) {
        return n >= 0 ? "D+" + n : "D" + n;
    }
}
