package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfSharedSource;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfResolveFail;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.dto.rater.SheetUnitKey;
import org.farm2.perf.dto.sheet.PerfExtractCurrentQuery;
import org.farm2.perf.dto.sheet.PerfExtractCurrentView;
import org.farm2.perf.dto.sheet.PerfRefetchDto;
import org.farm2.perf.dto.sheet.PerfRefetchResult;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F6-5 考核表重新采集服务（点码 116 perfSheet.refetch，A9 拍板独立点码）。
 *
 * <p>管理员纠错通道：单考核表（可限单评价组）的 7 型数据提取单元，先破冻结
 * （系统票 FROZEN 1→0，人工票不碰），再用当前数据池重新取数——取数器的 upsert/撤票/
 * 跳过台账逻辑与开窗初取、异步刷新完全同源——最后 afterCommit 重算综合得分。
 *
 * <p>与 {@link PerfExtractionRefresher} 的区别：刷新是入池/作废触发的自动旁路（异步、
 * 定格跳过、按坐标内存匹配）；重采是管理员显式同步动作，可破定格、作用域明确、逐单元留
 * SCORE_REFETCH 前后值审计。周期态仅放行在途 2/3/4（{@code REFETCHABLE_CSTATES}），
 * 未启动 1、已发布 7、强停 8 一律拒绝——P5 起校准/公示/发布只能走对应结果域入口，不能破定格重采。
 *
 * <p>事务：主方法单事务包住破冻结/重取/撤票/台账/审计；重算走 afterCommit 注册，
 * REQUIRES_NEW 在提交后另开事务，保证读得到本轮全部落库。
 *
 * @author farm2-perf
 */
@Slf4j
@Service
public class PerfRefetchService {

    /** 审计对象类型=评分（SQL 注释已预埋 SCORE_REFETCH，F6-1 第七次扩注） */
    private static final String AUDIT_OBJTYPE = "SCORE";
    private static final String ACT_SCORE_REFETCH = "SCORE_REFETCH";
    /** P5 起仅评价收口前允许旧重采；校准/公示/发布只能走对应结果域入口 */
    private static final Set<String> REFETCHABLE_CSTATES = Set.of("2", "3", "4");
    private static final String EXTRACT_EVALTYPE = "7";
    /** S4-6 当前值预览槽态：系统已采（srcIds 非空）/系统默认值/人工修正或救场 */
    private static final String STATE_COLLECTED = "collected";
    private static final String STATE_DEFVAL = "defval";
    private static final String STATE_MANUAL = "manual";
    private static final String STATIC_DYNID = "NONE";

    private final PerfSheetDao sheetDao;
    private final PerfCycleDao cycleDao;
    private final PerfScoreDao scoreDao;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfRuntimeWriter runtimeWriter;
    private final CycleSchemeAssembler cycleSchemeAssembler;
    private final ExtractionResolver extractionResolver;
    private final SharedExtractionWriter sharedExtractionWriter;
    private final org.farm2.perf.dao.PerfSharedScoreDao sharedScoreDao;
    private final PerfRecalcService recalcService;
    private final PerfAuditServiceInter auditService;

    public PerfRefetchService(PerfSheetDao sheetDao,
                              PerfCycleDao cycleDao,
                              PerfScoreDao scoreDao,
                              PerfResolveFailMapper resolveFailMapper,
                              PerfRuntimeWriter runtimeWriter,
                              CycleSchemeAssembler cycleSchemeAssembler,
                              ExtractionResolver extractionResolver,
                              SharedExtractionWriter sharedExtractionWriter,
                              org.farm2.perf.dao.PerfSharedScoreDao sharedScoreDao,
                              PerfRecalcService recalcService,
                              PerfAuditServiceInter auditService) {
        this.sheetDao = sheetDao;
        this.cycleDao = cycleDao;
        this.scoreDao = scoreDao;
        this.resolveFailMapper = resolveFailMapper;
        this.runtimeWriter = runtimeWriter;
        this.cycleSchemeAssembler = cycleSchemeAssembler;
        this.extractionResolver = extractionResolver;
        this.sharedExtractionWriter = sharedExtractionWriter;
        this.sharedScoreDao = sharedScoreDao;
        this.recalcService = recalcService;
        this.auditService = auditService;
    }

    @Transactional(rollbackFor = Exception.class)
    public PerfRefetchResult refetch(PerfRefetchDto dto) {
        if (dto == null || dto.getSheetId() == null || dto.getSheetId().isBlank()) {
            throw new RuntimeException("考核表 ID 不能为空");
        }
        String sheetId = dto.getSheetId().trim();
        String groupId = dto.getGroupId() == null ? null : dto.getGroupId().trim();
        String unitId = dto.getUnitId() == null ? null : dto.getUnitId().trim();

        PerfSheet sheet = sheetDao.findById(sheetId);
        if (sheet == null || "9".equals(sheet.getState())) {
            throw new RuntimeException("考核表不存在或已删除：" + sheetId);
        }
        PerfCycle cycle = cycleDao.lockById(sheet.getCycleid());
        if (cycle == null) {
            throw new RuntimeException("考核表关联周期不存在，无法重新采集");
        }
        if (!REFETCHABLE_CSTATES.contains(cycle.getCstate())) {
            throw new RuntimeException("当前周期状态（" + cycle.getCstate()
                    + "）不允许重新采集：仅评价收口前可重采，校准/公示/发布/停止均拒绝");
        }

        Scheme scheme = cycleSchemeAssembler.assemble(cycle, Set.of());
        List<Scheme.Unit> targetUnits = scheme.getUnits() == null ? List.of()
                : scheme.getUnits().stream()
                .filter(u -> EXTRACT_EVALTYPE.equals(u.getEvaltype()))
                .filter(u -> groupId == null || groupId.isBlank() || groupId.equals(u.getGroupId()))
                .filter(u -> unitId == null || unitId.isBlank() || unitId.equals(u.getId()))
                .toList();
        if (targetUnits.isEmpty()) {
            throw new RuntimeException(groupId == null
                    ? "该考核表没有数据提取单元，无需重新采集"
                    : "该评价组下没有数据提取单元，无需重新采集");
        }

        //现存跳过台账键集（FSTATE=3，含人工/系统）：skip 落账防重、数据恢复时废弃 SYSTEM 自动行
        Set<String> skippedKeys = loadSkippedKeys(cycle.getId());
        String now = FarmTimeTool.getTimeDate14();
        PerfRefetchResult result = new PerfRefetchResult();
        result.setSheetId(sheetId);
        result.setUnitsProcessed(targetUnits.size());
        List<SheetUnitKey> recoveredKeys = new ArrayList<>();

        for (Scheme.Unit unit : targetUnits) {
            Scheme.Group host = scheme.groupById.get(unit.getGroupId());
            if (host != null && org.farm2.perf.constant.PerfGroupType.isShared(host.getGrouptype())) {
                //F7-S4：共评 7 型走共填当前值表——破组冻结→全量覆盖（含人工修正槽）→快照审计
                refetchSharedUnit(cycle, sheet, unit, scheme, now, result);
                continue;
            }
            List<PerfScore> before = scoreDao.listSystemTicketsByUnit(sheetId, unit.getId());
            result.setTicketsBefore(result.getTicketsBefore() + before.size());

            //①破冻结：只翻系统票，人工票提交即锁不在此入口
            result.setUnfrozenTickets(result.getUnfrozenTickets()
                    + scoreDao.unfreezeSystemByUnit(sheetId, unit.getId(), now));

            //②同源取数：upsert 覆盖、block/skip 撤票、skipFail 构造，全部走取数器既有口径
            ExtractionResolver.ExtractResult er =
                    extractionResolver.resolve(cycle, sheet, unit, scheme);
            String pairKey = sheetId + "|" + unit.getId();
            if (er.skipped()) {
                if (!skippedKeys.contains(pairKey) && !er.skipFails().isEmpty()) {
                    runtimeWriter.insertResolveFails(new ArrayList<>(er.skipFails()),
                            FarmUserContextLoader.getCurrentUser());
                    result.setSkipLedgerAdded(result.getSkipLedgerAdded() + er.skipFails().size());
                }
            } else if (skippedKeys.contains(pairKey)) {
                //离开 SKIP：废弃同键 SYSTEM 自动跳过行（SQL 自带 HANDLERKEY='SYSTEM' 谓词，人工行不碰）
                recoveredKeys.add(SheetUnitKey.of(sheetId, unit.getId()));
                result.setSkipLedgerRecovered(result.getSkipLedgerRecovered() + 1);
            }
            result.setRetracted(result.getRetracted() + er.retracted());

            //③逐单元前后值审计（定格场次也留痕：谁在何时破冻结重采了什么）
            List<PerfScore> after = scoreDao.listSystemTicketsByUnit(sheetId, unit.getId());
            result.setTicketsAfter(result.getTicketsAfter() + after.size());
            auditService.append(AUDIT_OBJTYPE, sheetId, ACT_SCORE_REFETCH,
                    ticketSnapshot(unit, before), ticketSnapshot(unit, after), null);
        }

        if (!recoveredKeys.isEmpty()) {
            resolveFailMapper.discardAutoSkippedByKeys(recoveredKeys, now,
                    PerfEtaskReconcileService.SYSTEM_HANDLER);
        }

        //④提交后重算综合得分（REQUIRES_NEW 读得到本轮全部落库；无事务上下文时直调兜底）
        registerRecalcAfterCommit(sheetId);
        log.info("F6-5 重新采集完成 sheet={} group={} 处理单元={} 破冻结={} 撤票={} 前票={} 后票={}",
                sheetId, groupId, result.getUnitsProcessed(), result.getUnfrozenTickets(),
                result.getRetracted(), result.getTicketsBefore(), result.getTicketsAfter());
        return result;
    }

    /**
     * F7-S4-6 「立即取数」弹窗当前值预览（只读，无事务）：按单元 EVALREF 接管槽回传
     * 每人在 perf_shared_score 的当前值与槽级来源，四态口径与进度看板 buildSharedExtractRow 同尺。
     * 无 mark 的槽不回传，前端按缺采兜底；仅读静态行（DYNID=NONE，系统取数不产动态行）。
     */
    public PerfExtractCurrentView currentExtract(PerfExtractCurrentQuery query) {
        if (query == null || isBlank(query.getCycleId()) || isBlank(query.getGroupId())
                || isBlank(query.getUnitId())) {
            throw new RuntimeException("周期/评价组/提取单元 ID 均不能为空");
        }
        String cycleId = query.getCycleId().trim();
        String groupId = query.getGroupId().trim();
        String unitId = query.getUnitId().trim();

        PerfCycle cycle = cycleDao.findById(cycleId);
        if (cycle == null) {
            throw new RuntimeException("周期不存在或已删除：" + cycleId);
        }
        Scheme scheme = cycleSchemeAssembler.assemble(cycle, Set.of());
        Scheme.Unit unit = scheme.getUnits() == null ? null : scheme.getUnits().stream()
                .filter(u -> unitId.equals(u.getId())).findFirst().orElse(null);
        if (unit == null) {
            throw new RuntimeException("数据提取单元不存在或已删除：" + unitId);
        }
        if (!EXTRACT_EVALTYPE.equals(unit.getEvaltype())) {
            throw new RuntimeException("单元「" + unit.getName() + "」不是数据提取类型，无法预览当前值");
        }
        if (!groupId.equals(unit.getGroupId())) {
            throw new RuntimeException("提取单元不属于指定评价组，无法读取当前值");
        }
        PerfExtractConfig config = PerfEvalRefUtils.parseExtractQuietly(unit.getEvalref());
        if (config == null) {
            throw new RuntimeException("数据提取单元的 EVALREF 配置无法解析，请先在设计器保存提取规则");
        }

        PerfExtractCurrentView view = new PerfExtractCurrentView();
        view.setUnitId(unit.getId());
        view.setUnitName(unit.getName());

        //列定义：按 scheme.gitems 的挂接位次，仅保留本组+EVALREF 接管的挂接；同时建 indkey→槽引用索引
        Map<String, List<SlotRef>> refsByInd = new LinkedHashMap<>();
        List<Scheme.Gitem> gitems = scheme.getGitems() == null ? List.of() : scheme.getGitems();
        for (Scheme.Gitem g : gitems) {
            if (!groupId.equals(g.getGroupId()) || !config.gitemIds().contains(g.getId())) {
                continue;
            }
            for (String vk : config.valuesOf(g.getId()).keySet()) {
                PerfExtractCurrentView.SlotMeta meta = new PerfExtractCurrentView.SlotMeta();
                meta.setGitemId(g.getId());
                meta.setIndkey(g.getIndkey());
                meta.setIndname(g.getIndname());
                meta.setValuekey(vk);
                Scheme.ValueDef vd = g.getValues() == null ? null : g.getValues().stream()
                        .filter(v -> vk.equals(v.getValuekey())).findFirst().orElse(null);
                if (vd != null) {
                    meta.setValuename(vd.getName());
                    meta.setValuetype(vd.getValuetype());
                    meta.setUnit(vd.getUnit());
                    if (vd.getOptions() != null) {
                        for (Scheme.OptionDef od : vd.getOptions()) {
                            PerfExtractCurrentView.OptionMeta om = new PerfExtractCurrentView.OptionMeta();
                            om.setLabel(od.getLabel());
                            om.setValue(od.getValue());
                            meta.getOptions().add(om);
                        }
                    }
                } else {
                    //快照缺值定义的防御兜底：至少把 valuekey 露出来，不拖垮整个预览
                    meta.setValuename(vk);
                }
                view.getSlots().add(meta);
                refsByInd.computeIfAbsent(g.getIndkey(), k -> new ArrayList<>())
                        .add(new SlotRef(g.getId(), vk));
            }
        }

        //共评行：mapper 已限 STATE='1'，内存再限本组静态行（系统取数不产动态行）
        List<PerfSharedScore> rows = sharedScoreDao.listByCycle(cycleId).stream()
                .filter(r -> groupId.equals(r.getGroupid()) && STATIC_DYNID.equals(r.getDynid()))
                .toList();

        //逐考核表×接管槽回填痕迹；无 mark=缺采，不出项（前端按列定义补"缺采"渲染）
        Map<String, PerfExtractCurrentView.SheetCurrent> sheetMap = new LinkedHashMap<>();
        for (PerfSharedScore r : rows) {
            List<SlotRef> refs = refsByInd.get(r.getIndkey());
            if (refs == null) {
                continue;//本组他单元接管的指标，本单元不关心
            }
            Map<String, Object> values = PerfScoreValues.parse(r.getValuesjson());
            JSONObject mod = parseModQuietly(r.getModjson());
            for (SlotRef ref : refs) {
                JSONObject mark = mod.getJSONObject(ref.valuekey());
                if (mark == null) {
                    continue;
                }
                JSONArray srcArr = mark.getJSONArray(PerfSharedSource.MARK_SRC_IDS);
                List<String> srcIds = srcArr == null ? List.of() : srcArr.toJavaList(String.class);
                String source = mark.getString(PerfSharedSource.MARK_SOURCE);
                PerfExtractCurrentView.SlotMark sm = new PerfExtractCurrentView.SlotMark();
                sm.setGitemId(ref.gitemId());
                sm.setValuekey(ref.valuekey());
                //显式 system 才认系统槽；历史无 source 痕迹兜底 manual（人工保护口径）
                if (PerfSharedSource.SYSTEM.equals(source)) {
                    sm.setState(srcIds.isEmpty() ? STATE_DEFVAL : STATE_COLLECTED);
                } else {
                    sm.setState(STATE_MANUAL);
                }
                sm.setValue(values.get(ref.valuekey()));
                sm.setSrcCount(srcIds.size());
                sm.setTime(mark.getString("time"));
                sm.setLoginname(mark.getString("loginname"));
                sm.setName(mark.getString("name"));
                sheetMap.computeIfAbsent(r.getSheetid(), sid -> {
                    PerfExtractCurrentView.SheetCurrent sc = new PerfExtractCurrentView.SheetCurrent();
                    sc.setSheetId(sid);
                    return sc;
                }).getMarks().add(sm);
            }
        }
        view.setSheets(new ArrayList<>(sheetMap.values()));
        return view;
    }

    /** MODJSON 宽容解析：坏 JSON 返空对象不炸预览（与看板 parseModQuietly 同口径） */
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

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** 接管槽定位引用（gitemId + valuekey） */
    private record SlotRef(String gitemId, String valuekey) {
    }

    /** 周期内 FSTATE=3 台账的 考核表|单元 键集（listSkippedReasons 只返三列窄行） */
    private Set<String> loadSkippedKeys(String cycleId) {
        Set<String> keys = new java.util.HashSet<>();
        for (Map<String, Object> row : resolveFailMapper.listSkippedReasons(cycleId)) {
            Object sid = row.get("SID");
            Object uid = row.get("UID");
            if (sid != null && uid != null) {
                keys.add(sid + "|" + uid);
            }
        }
        return keys;
    }

    /**
     * F7-S4 共评 7 型单元重采：破本组共评行冻结 → forceWrite 全量覆盖（含人工修正槽）→
     * 逐单元前后值审计。block 结局只撤系统槽、人工救场值保留；解冻后不立即回冻（与环评系统票同口径，
     * 下一次末窗/手动关闭再冻结）。
     */
    private void refetchSharedUnit(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit,
                                   Scheme scheme, String now, PerfRefetchResult result) {
        String groupId = unit.getGroupId();
        List<org.farm2.perf.domain.PerfSharedScore> before = sharedScoreDao.listBySheet(sheet.getId()).stream()
                .filter(r -> groupId.equals(r.getGroupid()) && "NONE".equals(r.getDynid()))
                .toList();
        result.setTicketsBefore(result.getTicketsBefore() + before.size());
        //破冻结：只翻本组共评行（含人工行——同表同组冻结粒度一致，末窗本来就全组冻结）
        result.setUnfrozenTickets(result.getUnfrozenTickets()
                + sharedScoreDao.unfreezeBySheetGroup(sheet.getId(), groupId, now));

        SharedExtractionWriter.SharedExtractResult sr =
                sharedExtractionWriter.forceWrite(cycle, sheet, unit, scheme);
        result.setRetracted(result.getRetracted() + sr.retractedSlots());

        List<org.farm2.perf.domain.PerfSharedScore> after = sharedScoreDao.listBySheet(sheet.getId()).stream()
                .filter(r -> groupId.equals(r.getGroupid()) && "NONE".equals(r.getDynid()))
                .toList();
        result.setTicketsAfter(result.getTicketsAfter() + after.size());
        auditService.append(AUDIT_OBJTYPE, sheet.getId(), ACT_SCORE_REFETCH,
                sharedSnapshot(unit, before), sharedSnapshot(unit, after), null);
    }

    /** 共评行审计快照：单元身份 + 每指标行的值/痕迹/来源列/定格态 */
    private Map<String, Object> sharedSnapshot(Scheme.Unit unit,
                                               List<org.farm2.perf.domain.PerfSharedScore> rows) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("unitId", unit.getId());
        snap.put("unitName", unit.getName());
        snap.put("groupId", unit.getGroupId());
        snap.put("table", "perf_shared_score");
        List<Map<String, Object>> rowList = new ArrayList<>();
        for (org.farm2.perf.domain.PerfSharedScore r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("indkey", r.getIndkey());
            m.put("valuesjson", r.getValuesjson());
            m.put("modjson", r.getModjson());
            m.put("srctype", r.getSrctype());
            m.put("srcids", r.getSrcids());
            m.put("frozen", r.getFrozen());
            rowList.add(m);
        }
        snap.put("rows", rowList);
        return snap;
    }

    /** 审计快照：单元身份 + 每张系统票的指标/值/来源/定格态，只留审计必需列 */
    private Map<String, Object> ticketSnapshot(Scheme.Unit unit, List<PerfScore> tickets) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("unitId", unit.getId());
        snap.put("unitName", unit.getName());
        snap.put("groupId", unit.getGroupId());
        List<Map<String, Object>> ticketList = new ArrayList<>();
        for (PerfScore t : tickets) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("indkey", t.getIndkey());
            m.put("valuesjson", t.getValuesjson());
            m.put("srcids", t.getSrcids());
            m.put("frozen", t.getFrozen());
            ticketList.add(m);
        }
        snap.put("tickets", ticketList);
        return snap;
    }

    /** afterCommit 重算注册（同 PerfCycleServiceImpl 范式；测试直调场景无同步上下文则兜底直调） */
    private void registerRecalcAfterCommit(String sheetId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    recalcService.recalc(sheetId);
                }
            });
        } else {
            recalcService.recalc(sheetId);
        }
    }
}
