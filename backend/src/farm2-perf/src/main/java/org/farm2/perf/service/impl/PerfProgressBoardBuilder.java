package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.constant.PerfGroupType;
import org.farm2.perf.constant.PerfSharedSource;
import org.farm2.perf.dao.PerfDataValueMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.cycle.PerfCycleDetailView;
import org.farm2.perf.dto.cycle.PerfCycleDetailView.BlockedDetail;
import org.farm2.perf.dto.cycle.PerfCycleDetailView.ProgressRow;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfTreeOrderUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 进度看板组装器（F2a-3，详设 §6.4；F6-5 扩 7 型数据提取四态；F7-S3 刀6 纳共评组 4 型）：
 * 评价类叶组（环评 2/共评 4）×评价人单元的应评/待评/已交/关闭/跳过/待处理台账计数，
 * 共评组一人一条 etask 的任务态计数与环评同构，无额外数据源；
 * 7 型单元同行展示采集态——已采/缺采/默认值/跳过/定格来源失效，均由查看板时的
 * 现存数据现算（系统票 SRCIDS、FAILTYPE=7 台账、EVALREF 预期指标差异），不依赖运行时记忆。
 * 两条 GROUP BY 聚合 + CONFJSON 冻结单元全集左连接（无任务单元也显 0 行）。
 *
 * @author farm2-perf
 */
@Component
public class PerfProgressBoardBuilder {

    /** 已开窗考核表状态下限（3=待评价/已开窗；1/2 尚未开窗，缺采差异不计它们） */
    private static final int OPENED_SSTATE_MIN = 3;
    private static final String EXTRACT_EVALTYPE = "7";
    private static final String FROZEN_YES = "1";
    /** 池行作废态（PERF_DATA_VALUE.STATE=9）；物理删除行在状态映射里直接缺失，同判失效 */
    private static final String POOL_STATE_CANCELLED = "9";

    private final PerfEtaskMapper perfEtaskMapper;
    private final PerfResolveFailMapper perfResolveFailMapper;
    private final PerfSheetMapper perfSheetMapper;
    private final PerfScoreMapper perfScoreMapper;
    private final PerfDataValueMapper perfDataValueMapper;
    private final PerfSharedScoreDao perfSharedScoreDao;

    public PerfProgressBoardBuilder(PerfEtaskMapper perfEtaskMapper,
                                    PerfResolveFailMapper perfResolveFailMapper,
                                    PerfSheetMapper perfSheetMapper,
                                    PerfScoreMapper perfScoreMapper,
                                    PerfDataValueMapper perfDataValueMapper,
                                    PerfSharedScoreDao perfSharedScoreDao) {
        this.perfEtaskMapper = perfEtaskMapper;
        this.perfResolveFailMapper = perfResolveFailMapper;
        this.perfSheetMapper = perfSheetMapper;
        this.perfScoreMapper = perfScoreMapper;
        this.perfDataValueMapper = perfDataValueMapper;
        this.perfSharedScoreDao = perfSharedScoreDao;
    }

    /** 扁平行（评价组/单元双排序，冻结名），无任何运行时数据的单元同样显 0 行 */
    public List<ProgressRow> build(ConfSnapshot snapshot, String cycleId) {
        Map<String, Map<String, Object>> etaskStats = new LinkedHashMap<>();
        for (Map<String, Object> row : perfEtaskMapper.statsProgressByCycle(cycleId)) {
            etaskStats.put(String.valueOf(row.get("GID")) + "|" + row.get("UID"), row);
        }
        //同 考核组|单元 键下：处置态 → 行数
        Map<String, Map<String, Integer>> failStats = new LinkedHashMap<>();
        for (Map<String, Object> row : perfResolveFailMapper.statsByUnit(cycleId)) {
            String key = row.get("GID") + "|" + row.get("UID");
            failStats.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .put(String.valueOf(row.get("FS")), ((Number) row.get("CNT")).intValue());
        }
        //F6-5：7 型跳过台账（FAILTYPE=7/FSTATE=3）按 考核组|单元 聚合
        Map<String, Integer> extractSkipStats = new LinkedHashMap<>();
        for (Map<String, Object> row : perfResolveFailMapper.statsExtractSkipByUnit(cycleId)) {
            extractSkipStats.put(row.get("GID") + "|" + row.get("UID"),
                    ((Number) row.get("CNT")).intValue());
        }

        //F6-5：周期内系统票一次查回内存聚合，并把全部 SRCIDS 池行 ID 批量回查状态
        //（物理已删行不在映射中=悬空，作废行 STATE=9，两类同判定格来源失效）
        List<PerfScore> systemTickets = perfScoreMapper.listSystemTicketsByCycle(cycleId);
        //F7-S4：共评行（含系统槽）同批查回，行级 SRCIDS 并入池行状态回查，一次 mapper 调用
        List<PerfSharedScore> sharedRows = perfSharedScoreDao.listByCycle(cycleId);
        Map<String, String> poolValueStates = loadPoolValueStates(systemTickets, sharedRows);
        List<PerfSheet> sheets = perfSheetMapper.listByCycle(cycleId);
        //CONFJSON 冻结挂接平铺列表 → ID 索引（快照不序列化 Scheme 顶层便捷 Map，本地装配同构索引）
        Map<String, Scheme.Gitem> gitemById = new LinkedHashMap<>();
        if (snapshot.getGitems() != null) {
            for (Scheme.Gitem gi : snapshot.getGitems()) {
                gitemById.putIfAbsent(gi.getId(), gi);
            }
        }

        //F2c-2 善后：裸 sortcode 跨父分支重复会穿插，改按祖先位次路径（设计器树顺序）。
        //路径索引必须含全量组——评价组的父链经过聚合组（根/中间层），只装评价组会全员断链沉底
        Map<String, List<Integer>> groupPathIndex = PerfTreeOrderUtils.buildGroupPathIndex(
                (snapshot.getGroups() == null ? List.<Scheme.Group>of() : snapshot.getGroups()).stream()
                        .map(g -> new PerfTreeOrderUtils.TreeGroup(g.getId(), g.getParentId(), g.getSortcode()))
                        .toList());
        //F7-S3 刀6：评价类叶组纳管=环评组(2)+共评组(4)；人工单元走 etask 计数行，
        //statsProgressByCycle 本就按 组|单元 聚合全量 etask（无组型谓词），4 型计数语义与环评同构。
        //F7-S4：共评组 7 型单元已合法（定义层放开），其四态现算从共评行接入在 S4-4 收口，
        //此前共评 7 型行走 buildExtractRow 的 perf_score 口径，未取数前显"待开窗取数"，不影响人工行。
        List<Scheme.Group> evalLikeGroups = new ArrayList<>();
        if (snapshot.getGroups() != null) {
            for (Scheme.Group g : snapshot.getGroups()) {
                if (PerfGroupType.EVAL_LIKE.contains(g.getGrouptype())) {
                    evalLikeGroups.add(g);
                }
            }
        }
        evalLikeGroups.sort(Comparator.comparing(Scheme.Group::getId,
                PerfTreeOrderUtils.groupComparator(groupPathIndex)));

        List<ProgressRow> out = new ArrayList<>();
        for (Scheme.Group g : evalLikeGroups) {
            List<Scheme.Unit> units = new ArrayList<>();
            if (snapshot.getUnits() != null) {
                for (Scheme.Unit u : snapshot.getUnits()) {
                    if (g.getId().equals(u.getGroupId()) && u.getEvaltype() != null) {
                        units.add(u);
                    }
                }
            }
            units.sort(Comparator.comparing(Scheme.Unit::getSortcode,
                    Comparator.nullsLast(Comparator.naturalOrder())));
            for (Scheme.Unit u : units) {
                if (EXTRACT_EVALTYPE.equals(u.getEvaltype())) {
                    if (PerfGroupType.isShared(g.getGrouptype())) {
                        //F7-S4：共评 7 型从共填当前值表现算（槽级来源），不查 perf_score/失败台账
                        out.add(buildSharedExtractRow(g, u, gitemById, sheets, sharedRows, poolValueStates));
                    } else {
                        out.add(buildExtractRow(g, u, gitemById, sheets, systemTickets,
                                poolValueStates, extractSkipStats));
                    }
                } else {
                    out.add(buildManualRow(g, u, etaskStats, failStats));
                }
            }
        }
        return out;
    }

    /*--------------------------------- 1~6 型人工单元（F2a-3 原口径） ---------------------------------*/

    private ProgressRow buildManualRow(Scheme.Group g, Scheme.Unit u,
                                       Map<String, Map<String, Object>> etaskStats,
                                       Map<String, Map<String, Integer>> failStats) {
        String key = g.getId() + "|" + u.getId();
        Map<String, Object> es = etaskStats.get(key);
        int pending = intVal(es, "PENDING_CNT");
        int submitted = intVal(es, "SUBMITTED_CNT");
        int closed = intVal(es, "CLOSED_CNT");
        ProgressRow row = baseRow(g, u);
        row.setPending(pending);
        row.setSubmitted(submitted);
        row.setClosed(closed);
        row.setExempt(intVal(es, "EXEMPT_CNT"));
        row.setExpected(pending + submitted + closed);
        row.setPendingFails(failStats.getOrDefault(key, Map.of()).getOrDefault("1", 0));
        //F3-4 D-61：待再关闭计数（SQL 已带 TSTATE='1' 护栏，残留标记的已关闭票不点亮）
        row.setReopenCnt(intVal(es, "REOPEN_CNT"));
        return row;
    }

    /*--------------------------------- 7 型数据提取单元（F6-5 四态） ---------------------------------*/

    private ProgressRow buildExtractRow(Scheme.Group g, Scheme.Unit u,
                                        Map<String, Scheme.Gitem> gitemById,
                                        List<PerfSheet> sheets, List<PerfScore> systemTickets,
                                        Map<String, String> poolValueStates,
                                        Map<String, Integer> extractSkipStats) {
        ProgressRow row = baseRow(g, u);

        //预期指标：EVALREF v3 接管的 gitem → 快照挂接解析出 INDKEY（保序去重；快照缺失挂接防御跳过，
        //与取数器同口径——取数时它按 block 登记且无法定位旧票）
        Map<String, String> expectedIndName = new LinkedHashMap<>();
        Set<String> gitemIds = PerfEvalRefUtils.extractGitemIdsTolerant(u.getEvalref());
        for (String gitemId : gitemIds) {
            Scheme.Gitem gitem = gitemById.get(gitemId);
            if (gitem != null) {
                expectedIndName.putIfAbsent(gitem.getIndkey(), gitem.getIndname());
            }
        }

        //本单元系统票按考核表分组（一张票=一个人一个指标）
        List<PerfScore> unitTickets = systemTickets.stream()
                .filter(t -> u.getId().equals(t.getUnitid()))
                .toList();
        Map<String, Set<String>> indkeysBySheet = new LinkedHashMap<>();
        for (PerfScore t : unitTickets) {
            indkeysBySheet.computeIfAbsent(t.getSheetid(), k -> new HashSet<>()).add(t.getIndkey());
        }

        //缺采=已开窗考核表的预期指标−实际票指标；未开窗（还没到取数环节）不计，避免满屏假报警
        Set<String> openedSheetIds = new HashSet<>();
        for (PerfSheet sheet : sheets) {
            if (sheet.getSstate() == null || Integer.parseInt(sheet.getSstate()) < OPENED_SSTATE_MIN) {
                continue;
            }
            openedSheetIds.add(sheet.getId());
            Set<String> have = indkeysBySheet.getOrDefault(sheet.getId(), Set.of());
            for (Map.Entry<String, String> e : expectedIndName.entrySet()) {
                if (!have.contains(e.getKey())) {
                    row.setBlockedTickets(row.getBlockedTickets() + 1);
                    row.getBlockedDetails().add(new BlockedDetail(
                            sheet.getId(), sheet.getObjname(), e.getKey(), e.getValue()));
                }
            }
        }

        //票级三态：SRCIDS 空=默认值票，非空=已采；定格票来源池行作废/悬空=来源失效（知情不改分）
        //最近取数与共评口径对齐：系统票 ETIME（取数/重取刷新，14 位文本可字典序比较）取最大；
        //默认值票同为系统取数产物、同样贡献；本单元一张票都没有时保持 null（前端显"待开窗取数"）
        String lastExtractTime = null;
        for (PerfScore t : unitTickets) {
            if (t.getSrcids() == null || t.getSrcids().isBlank()) {
                row.setDefvalTickets(row.getDefvalTickets() + 1);
            } else {
                row.setExtractedTickets(row.getExtractedTickets() + 1);
                if (FROZEN_YES.equals(t.getFrozen()) && isSrcStale(t.getSrcids(), poolValueStates)) {
                    row.setStaleFrozenTickets(row.getStaleFrozenTickets() + 1);
                }
            }
            String time = t.getEtime();
            if (time != null && (lastExtractTime == null || time.compareTo(lastExtractTime) > 0)) {
                lastExtractTime = time;
            }
        }
        row.setLastExtractTime(lastExtractTime);
        row.setSkippedLedgers(extractSkipStats.getOrDefault(g.getId() + "|" + u.getId(), 0));
        return row;
    }

    /**
     * F7-S4 共评组 7 型单元四态现算（数据源=perf_shared_score 槽级 MODJSON，非 perf_score）：
     * 系统槽 srcIds 非空=已采、空=默认值；接管槽无痕迹=缺采（仅已开窗考核表计）；
     * 当前来源转人工=人工覆盖；定格行来源池行失效=来源失效；另算最近取数时间。
     * 跳过台账共评恒 0（共评 7 型不允许 skip、不写 FAILTYPE=7）。
     */
    private ProgressRow buildSharedExtractRow(Scheme.Group g, Scheme.Unit u,
                                              Map<String, Scheme.Gitem> gitemById,
                                              List<PerfSheet> sheets,
                                              List<PerfSharedScore> sharedRows,
                                              Map<String, String> poolValueStates) {
        ProgressRow row = baseRow(g, u);
        PerfExtractConfig config = PerfEvalRefUtils.parseExtractQuietly(u.getEvalref());
        if (config == null) {
            return row;
        }
        //预期：indkey → 接管槽集；同步留指标名供缺采明细
        Map<String, Set<String>> expectedSlotsByInd = new LinkedHashMap<>();
        Map<String, String> indNameByKey = new LinkedHashMap<>();
        for (String gitemId : config.gitemIds()) {
            Scheme.Gitem gi = gitemById.get(gitemId);
            if (gi == null || !g.getId().equals(gi.getGroupId())) {
                continue;
            }
            expectedSlotsByInd.computeIfAbsent(gi.getIndkey(), k -> new LinkedHashSet<>())
                    .addAll(config.valuesOf(gitemId).keySet());
            indNameByKey.put(gi.getIndkey(), gi.getIndname());
        }
        //共评行索引：sheet|group|indkey → 静态行（系统取数仅产 DYNID=NONE）
        Map<String, PerfSharedScore> rowIndex = new LinkedHashMap<>();
        for (PerfSharedScore r : sharedRows) {
            if ("NONE".equals(r.getDynid())) {
                rowIndex.put(r.getSheetid() + "|" + r.getGroupid() + "|" + r.getIndkey(), r);
            }
        }
        Set<String> openedSheetIds = new HashSet<>();
        for (PerfSheet s : sheets) {
            if (s.getSstate() != null && Integer.parseInt(s.getSstate()) >= OPENED_SSTATE_MIN) {
                openedSheetIds.add(s.getId());
            }
        }
        String lastExtractTime = null;
        for (PerfSheet sheet : sheets) {
            if (!openedSheetIds.contains(sheet.getId())) {
                continue;//未开窗不报警、不计缺采
            }
            for (Map.Entry<String, Set<String>> en : expectedSlotsByInd.entrySet()) {
                String indkey = en.getKey();
                PerfSharedScore shared = rowIndex.get(sheet.getId() + "|" + g.getId() + "|" + indkey);
                JSONObject mod = shared == null ? new JSONObject() : parseModQuietly(shared.getModjson());
                boolean indBlocked = false;
                for (String vk : en.getValue()) {
                    JSONObject mark = mod.getJSONObject(vk);
                    String source = mark == null ? null
                            : mark.getString(PerfSharedSource.MARK_SOURCE);
                    if (mark == null) {
                        //无任何痕迹=系统未取到且人工未救场
                        indBlocked = true;
                        continue;
                    }
                    if (PerfSharedSource.SYSTEM.equals(source)) {
                        List<String> srcIds = mark.getJSONArray(PerfSharedSource.MARK_SRC_IDS) == null
                                ? List.of() : mark.getJSONArray(PerfSharedSource.MARK_SRC_IDS).toJavaList(String.class);
                        if (srcIds.isEmpty()) {
                            row.setDefvalTickets(row.getDefvalTickets() + 1);
                        } else {
                            row.setExtractedTickets(row.getExtractedTickets() + 1);
                        }
                        String time = mark.getString("time");
                        if (time != null && (lastExtractTime == null || time.compareTo(lastExtractTime) > 0)) {
                            lastExtractTime = time;
                        }
                    } else {
                        //显式 manual 或历史无 source 标记：人工修正/救场，自动刷新受保护
                        row.setManualOverrideTickets(row.getManualOverrideTickets() + 1);
                    }
                }
                if (indBlocked) {
                    row.setBlockedTickets(row.getBlockedTickets() + 1);
                    row.getBlockedDetails().add(new BlockedDetail(sheet.getId(), sheet.getObjname(),
                            indkey, indNameByKey.get(indkey)));
                }
                if (shared != null && FROZEN_YES.equals(shared.getFrozen())
                        && shared.getSrcids() != null && !shared.getSrcids().isBlank()
                        && isSrcStale(shared.getSrcids(), poolValueStates)) {
                    row.setStaleFrozenTickets(row.getStaleFrozenTickets() + 1);
                }
            }
        }
        row.setLastExtractTime(lastExtractTime);
        return row;
    }

    private JSONObject parseModQuietly(String modjson) {
        if (modjson == null || modjson.isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject obj = JSON.parseObject(modjson);
            return obj == null ? new JSONObject() : obj;
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /**
     * 全部来源 SRCIDS 拆出的池行 ID 去重 → 一次批量回查状态（空集合短路由 Mapper/Dao 口径保证）。
     * F7-S4：数据源含环评系统票与共评行（共评行 SRCIDS=行内系统槽池行并集，由写入侧维护）。
     */
    private Map<String, String> loadPoolValueStates(List<PerfScore> systemTickets,
                                                    List<PerfSharedScore> sharedRows) {
        Set<String> allSrcIds = new LinkedHashSet<>();
        for (PerfScore t : systemTickets) {
            collectSrcIds(t.getSrcids(), allSrcIds);
        }
        for (PerfSharedScore r : sharedRows) {
            collectSrcIds(r.getSrcids(), allSrcIds);
        }
        if (allSrcIds.isEmpty()) {
            return Map.of();
        }
        Map<String, String> states = new LinkedHashMap<>();
        for (Map<String, Object> r : perfDataValueMapper.mapStatesByIds(new ArrayList<>(allSrcIds))) {
            states.put(String.valueOf(r.get("ID")), String.valueOf(r.get("STATE")));
        }
        return states;
    }

    private void collectSrcIds(String srcIdsCsv, Set<String> sink) {
        if (srcIdsCsv == null || srcIdsCsv.isBlank()) {
            return;
        }
        for (String id : srcIdsCsv.split(",")) {
            if (!id.isBlank()) {
                sink.add(id.trim());
            }
        }
    }

    /** 任一来源池行已作废（STATE=9）或物理删除（状态映射缺失=悬空）即判失效 */
    private boolean isSrcStale(String srcIds, Map<String, String> poolValueStates) {
        for (String id : srcIds.split(",")) {
            String trimmed = id.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            String state = poolValueStates.get(trimmed);
            if (state == null || POOL_STATE_CANCELLED.equals(state)) {
                return true;
            }
        }
        return false;
    }

    private ProgressRow baseRow(Scheme.Group g, Scheme.Unit u) {
        ProgressRow row = new ProgressRow();
        row.setGroupId(g.getId());
        row.setGroupName(g.getName());
        row.setUnitId(u.getId());
        row.setUnitName(u.getName());
        row.setEvaltype(u.getEvaltype());
        row.setAnonymous(u.getAnonymous() == null ? "0" : u.getAnonymous());
        return row;
    }

    private static int intVal(Map<String, Object> row, String column) {
        if (row == null || row.get(column) == null) {
            return 0;
        }
        return ((Number) row.get(column)).intValue();
    }
}
