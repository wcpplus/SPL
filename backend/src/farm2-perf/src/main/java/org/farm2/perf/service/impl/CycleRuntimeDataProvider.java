package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.apache.commons.lang3.StringUtils;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfKeyeventMapper;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfKeyevent;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.PerfResultExternalFacts;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfRuntimeDataProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 正式侧运行期数据供给（F3-1 M2，P4-详设 §7.4/§20.8）：从周期冻结快照+运行期表取数，
 * 与试算侧 {@link TdataRuntimeDataProvider} 同实现 {@link PerfRuntimeDataProvider}，
 * 黄金值双源夹具（PerfGoldenFixture）保证两侧同输入同输出。
 *
 * <p>非 Spring 单例：每次算分上下文由 Service 手工组装（同试算 Provider 形态），
 * 构造期一次性加载考核表/任务匿名标记/gitem 反查映射，六方法纯读无写。
 *
 * <p>VALUESJSON 契约：perf_score 一行=一个 (INDKEY,DYNID) 的值 Map，
 * 即 {@code {"valuekey": 值}}，与 RawRow.values 同构；数字 BigDecimal、选项/文本字符串。
 *
 * <p>P5 外部实例由 {@link PerfExternalFactResolver} 先解析成事实包；本类只按 objkey 供数，
 * 不在读取时临时查历史，保证基线后的校准/申诉仍使用冻结事实。
 *
 * @author farm2-perf
 */
public class CycleRuntimeDataProvider implements PerfRuntimeDataProvider {

    private final String cycleId;
    private final String cycleCstate;
    private final Scheme scheme;
    private final PerfSheetDao sheetDao;
    private final PerfScoreMapper scoreMapper;
    private final PerfEtaskMapper etaskMapper;
    private final PerfResolveFailMapper resolveFailMapper;
    private final PerfKeyeventMapper keyeventMapper;
    /** 动态行 SORTCODE 权威来源：跨单元回显打底按行序号对齐，行序必须取业务序而非 CTIME 序 */
    private final PerfDynitemMapper dynitemMapper;
    private final HrEmpStatusClassifier hrStatusClassifier;
    /** F7-S2 共评当前值（正式侧读 perf_shared_score） */
    private final PerfSharedScoreDao sharedScoreDao;
    /** 评价收口前实时解析、收口后从 RESULTEXTJSON 恢复的逐人外部事实 */
    private final PerfResultExternalFacts externalFacts;

    /** objkey → 考核表（构造期一次加载） */
    private final Map<String, PerfSheet> sheetByObjkey = new LinkedHashMap<>();
    /** (sheetId|unitId|raterKey) → 匿名标记，匿名单元真人票出库即置空 raterKey */
    private final Map<String, String> anonymousMap = new LinkedHashMap<>();
    /** (groupId|indkey) → gitemId：perf_score 只存 INDKEY，Normalizer 硬依赖 gitemId */
    private final Map<String, String> gitemIdMap = new LinkedHashMap<>();
    /** skipped 并集懒加载 */
    private Set<String> skippedUnitIdsCache;
    /** HR 离职快照懒加载（roster 一次） */
    private Map<String, String> hrStatusCache;
    /** P5 单次计算内存校准草稿；实例一次使用后即丢弃 */
    private PerfCalibrationOverride calibrationOverride;

    public CycleRuntimeDataProvider(String cycleId, String cycleCstate, Scheme scheme,
                                    PerfSheetDao sheetDao, PerfScoreMapper scoreMapper,
                                    PerfEtaskMapper etaskMapper, PerfResolveFailMapper resolveFailMapper,
                                    PerfKeyeventMapper keyeventMapper,
                                    HrEmpStatusClassifier hrStatusClassifier,
                                    PerfSharedScoreDao sharedScoreDao,
                                    PerfDynitemMapper dynitemMapper,
                                    PerfResultExternalFacts externalFacts) {
        this.cycleId = cycleId;
        this.cycleCstate = cycleCstate;
        this.scheme = scheme;
        this.sheetDao = sheetDao;
        this.scoreMapper = scoreMapper;
        this.etaskMapper = etaskMapper;
        this.resolveFailMapper = resolveFailMapper;
        this.keyeventMapper = keyeventMapper;
        this.dynitemMapper = dynitemMapper;
        this.hrStatusClassifier = hrStatusClassifier;
        this.sharedScoreDao = sharedScoreDao;
        this.externalFacts = java.util.Objects.requireNonNull(externalFacts, "externalFacts");
        indexSheets();
        indexAnonymous();
        indexGitems();
    }

    /*--------------------------------- 六方法 ---------------------------------*/

    Scheme scheme() {
        return scheme;
    }

    void applyCalibration(PerfCalibrationOverride override) {
        this.calibrationOverride = override;
    }

    @Override
    public List<EngineInput.Person> roster() {
        boolean frozen = Set.of("5", "6", "7", "8").contains(cycleCstate);
        Map<String, String> hrStatus = frozen ? Map.of() : hrSnapshot();
        List<EngineInput.Person> persons = new ArrayList<>();
        for (PerfSheet sheet : sheetByObjkey.values()) {
            EngineInput.Person person = new EngineInput.Person();
            person.setObjkey(sheet.getObjkey());
            person.setOrgid(sheet.getOrgid());
            person.setPostid(sheet.getPostid());
            person.setExempttype(sheet.getExempttype());
            person.setCoef(sheet.getCoef() == null ? BigDecimal.ONE : sheet.getCoef());
            if (calibrationOverride != null && calibrationOverride.coef != null
                    && calibrationOverride.objkey.equals(person.getObjkey())) {
                person.setCoef(calibrationOverride.coef);
            }
            if (frozen) {
                if (StringUtils.isBlank(sheet.getResultjson())) {
                    throw new RuntimeException("考核表已进入结果阶段，但冻结人员事实缺失：" + sheet.getObjkey());
                }
                PerfSheetResultSnapshot snapshot = JSON.parseObject(
                        sheet.getResultjson(), PerfSheetResultSnapshot.class);
                person.setResigned(snapshot.isResigned());
            } else {
                String code = hrStatus.get(sheet.getObjkey());
                person.setResigned(HrEmpStatusClassifier.STATUS_LEAVE.equals(code)
                        || HrEmpStatusClassifier.STATUS_RETIRE.equals(code));
            }
            persons.add(person);
        }
        return persons;
    }

    @Override
    public List<RawTicket> votesOf(String objkey) {
        PerfSheet sheet = sheetByObjkey.get(objkey);
        if (sheet == null) {
            return List.of();
        }
        List<PerfScore> rows = calibrationOverride != null && calibrationOverride.objkey.equals(objkey)
                ? calibrationOverride.scoreRows : scoreMapper.listSubmittedBySheet(sheet.getId());
        if (rows.isEmpty()) {
            return List.of();
        }
        //SQL 已 ORDER BY CTIME,ID：同 (unit,rater) 多票确定序，Normalizer putIfAbsent 取首张稳定
        Map<String, RawTicket> ticketKey = new LinkedHashMap<>();
        for (PerfScore row : rows) {
            String key = row.getUnitid() + "|" + row.getRaterkey();
            RawTicket ticket = ticketKey.computeIfAbsent(key, k -> {
                RawTicket t = new RawTicket();
                t.setGroupId(row.getGroupid());
                t.setUnitId(row.getUnitid());
                t.setRaterKey(anonymize(sheet.getId(), row));
                t.setItems(new ArrayList<>());
                return t;
            });
            appendItem(ticket, row);
        }
        //动态行按 dynitem SORTCODE 排为业务行序：跨单元回显打底/行模板 echo 一律按行序号对齐，
        //CTIME,ID 只是入库序，调序后与业务序不一致（各单元 dynitem 独立 ID，跨单元永不能按 ID 配对）
        Map<String, Integer> dynSort = dynSortOf(sheet, objkey);
        for (RawTicket ticket : ticketKey.values()) {
            for (RawTicket.RawItem item : ticket.getItems()) {
                item.getRows().sort(Comparator
                        .comparingInt((RawTicket.RawRow r) -> dynSort.getOrDefault(r.getDynId(), Integer.MAX_VALUE))
                        .thenComparing(r -> StringUtils.defaultString(r.getDynId())));
            }
        }
        //全票项都在快照中找不到 gitem 时只剩空壳（appendItem 跳过），不产出空票
        return ticketKey.values().stream()
                .filter(t -> t.getItems() != null && !t.getItems().isEmpty())
                .toList();
    }

    /** sheetId → dynId→SORTCODE 缓存（每场计算每表最多查一次；NONE 静态行不入表，排序时沉底） */
    private final Map<String, Map<String, Integer>> dynSortCache = new LinkedHashMap<>();

    /**
     * 动态行业务行序映射。校准预览目标人用草稿 dynRows（含未提交新增行/调序后位次），
     * 其余人与非校准路径查库；listBySheet 的 SQL 已按 SORTCODE,CTIME,ID 排序。
     */
    private Map<String, Integer> dynSortOf(PerfSheet sheet, String objkey) {
        if (calibrationOverride != null && calibrationOverride.objkey.equals(objkey)
                && calibrationOverride.dynRows != null) {
            Map<String, Integer> draft = new LinkedHashMap<>();
            for (PerfDynitem d : calibrationOverride.dynRows) {
                if (d.getSortcode() != null) {
                    draft.put(d.getId(), d.getSortcode());
                }
            }
            return draft;
        }
        return dynSortCache.computeIfAbsent(sheet.getId(), sid -> {
            Map<String, Integer> sorted = new LinkedHashMap<>();
            for (PerfDynitem d : dynitemMapper.listBySheet(cycleId, sid)) {
                if (d.getSortcode() != null) {
                    sorted.put(d.getId(), d.getSortcode());
                }
            }
            return sorted;
        });
    }

    @Override
    public List<RawTicket> sharedVotesOf(String objkey) {
        PerfSheet sheet = sheetByObjkey.get(objkey);
        if (sheet == null) {
            return List.of();
        }
        List<PerfSharedScore> rows = calibrationOverride != null && calibrationOverride.objkey.equals(objkey)
                ? calibrationOverride.sharedRows : sharedScoreDao.listBySheet(sheet.getId());
        if (rows.isEmpty()) {
            return List.of();
        }
        //每组一张合成票（unitId=NONE/raterKey=SHARED）；同指标多动态行在 RawItem 内累积
        Map<String, RawTicket> ticketByGroup = new LinkedHashMap<>();
        Map<String, RawTicket.RawItem> itemKey = new LinkedHashMap<>();
        for (PerfSharedScore row : rows) {
            String gitemId = gitemIdMap.get(row.getGroupid() + "|" + row.getIndkey());
            if (gitemId == null) {
                //挂接已不存在：与 votesOf 同口径不造孤儿项
                continue;
            }
            RawTicket ticket = ticketByGroup.computeIfAbsent(row.getGroupid(), gid -> {
                RawTicket t = new RawTicket();
                t.setGroupId(gid);
                t.setUnitId("NONE");
                t.setRaterKey("SHARED");
                t.setItems(new ArrayList<>());
                return t;
            });
            RawTicket.RawItem item = itemKey.computeIfAbsent(ticket.getGroupId() + "|" + gitemId, k -> {
                RawTicket.RawItem it = new RawTicket.RawItem();
                it.setGitemId(gitemId);
                it.setIndkey(row.getIndkey());
                it.setRows(new ArrayList<>());
                ticket.getItems().add(it);
                return it;
            });
            RawTicket.RawRow rr = new RawTicket.RawRow();
            rr.setDynId(StringUtils.defaultIfBlank(row.getDynid(), "NONE"));
            rr.setValues(PerfScoreValues.parse(row.getValuesjson()));
            item.getRows().add(rr);
        }
        return ticketByGroup.values().stream()
                .filter(t -> t.getItems() != null && !t.getItems().isEmpty())
                .toList();
    }

    @Override
    public List<EngineInput.EventRow> eventsOf(String objkey) {
        PerfSheet sheet = sheetByObjkey.get(objkey);
        if (sheet == null) {
            return List.of();
        }
        List<PerfKeyevent> events = keyeventMapper.listBySheet(cycleId, sheet.getId());
        List<EngineInput.EventRow> rows = new ArrayList<>(events.size());
        for (PerfKeyevent e : events) {
            EngineInput.EventRow row = new EngineInput.EventRow();
            row.setType(e.getEventtype());
            row.setKey(e.getEventkey());
            row.setLevel(e.getEventlevel());
            row.setDate(e.getEventdate());
            rows.add(row);
        }
        return rows;
    }

    @Override
    public Map<String, BigDecimal> paramValues(String objkey) {
        PerfResultExternalFacts.PersonFacts person = externalFacts.getPersons().get(objkey);
        if (person == null) {
            return Map.of();
        }
        Map<String, BigDecimal> values = new LinkedHashMap<>();
        for (PerfResultExternalFacts.ParamFact param : person.getParams()) {
            if (param.getValue() != null) {
                values.put(param.getKey(), param.getValue());
            }
        }
        return values;
    }

    @Override
    public Map<String, List<BigDecimal>> refScoresOf(String objkey) {
        PerfResultExternalFacts.PersonFacts person = externalFacts.getPersons().get(objkey);
        if (person == null) {
            return Map.of();
        }
        Map<String, List<BigDecimal>> values = new LinkedHashMap<>();
        for (PerfResultExternalFacts.RefFact ref : person.getRefs()) {
            values.putIfAbsent(ref.getProkey(), ref.getInstances().stream()
                    .map(PerfResultExternalFacts.Instance::getTotalScore).toList());
        }
        return values;
    }

    @Override
    public Set<String> skippedUnitIds() {
        if (skippedUnitIdsCache != null) {
            return skippedUnitIdsCache;
        }
        Set<String> merged = new LinkedHashSet<>();
        merged.addAll(etaskMapper.listSkippedUnitIds(cycleId));
        merged.addAll(resolveFailMapper.listSkippedUnitIds(cycleId));
        skippedUnitIdsCache = merged;
        return merged;
    }

    /*--------------------------------- 装配 ---------------------------------*/

    private void appendItem(RawTicket ticket, PerfScore score) {
        String gitemId = gitemIdMap.get(score.getGroupid() + "|" + score.getIndkey());
        if (gitemId == null) {
            //快照中挂接已不存在：与 TicketNormalizer:85 的 continue 同口径，不造孤儿项
            return;
        }
        RawTicket.RawItem item = null;
        for (RawTicket.RawItem existing : ticket.getItems()) {
            if (gitemId.equals(existing.getGitemId())) {
                item = existing;
                break;
            }
        }
        if (item == null) {
            item = new RawTicket.RawItem();
            item.setGitemId(gitemId);
            item.setIndkey(score.getIndkey());
            item.setRows(new ArrayList<>());
            ticket.getItems().add(item);
        }
        RawTicket.RawRow row = new RawTicket.RawRow();
        row.setDynId(StringUtils.defaultIfBlank(score.getDynid(), "NONE"));
        row.setValues(PerfScoreValues.parse(score.getValuesjson()));
        item.getRows().add(row);
    }

    private String anonymize(String sheetId, PerfScore score) {
        //匿名口径收口公共件（F3-2a M2）：匿名真人票置 null，系统票 NONE 保留
        String flag = anonymousMap.get(sheetId + "|" + score.getUnitid() + "|" + score.getRaterkey());
        return PerfAnonymizer.raterKeyOrNull(score.getRaterkey(), flag);
    }

    private void indexSheets() {
        for (PerfSheet sheet : sheetDao.listByCycle(cycleId)) {
            if ("1".equals(sheet.getState())) {
                sheetByObjkey.put(sheet.getObjkey(), sheet);
            }
        }
    }

    private void indexAnonymous() {
        for (PerfEtask task : etaskMapper.listByCycle(cycleId)) {
            anonymousMap.put(task.getSheetid() + "|" + task.getUnitid() + "|" + task.getRaterkey(),
                    task.getAnonymous());
        }
    }

    private void indexGitems() {
        if (scheme.getGitems() == null) {
            return;
        }
        for (Scheme.Gitem gitem : scheme.getGitems()) {
            gitemIdMap.put(gitem.getGroupId() + "|" + gitem.getIndkey(), gitem.getId());
        }
    }

    private Map<String, String> hrSnapshot() {
        if (hrStatusCache == null) {
            hrStatusCache = hrStatusClassifier.load().statusCodes();
        }
        return hrStatusCache;
    }
}
