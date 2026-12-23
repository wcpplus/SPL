package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfCycleWindowDao;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfDynitemMapper;
import org.farm2.perf.dao.PerfEtaskDao;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfDynitem;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.SharedSaveDto;
import org.farm2.perf.dto.SharedViewDto;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.etask.DraftSaveDto;
import org.farm2.perf.engine.SharedTicketNormalizer;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfSharedServiceInter;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 共评组运行时共填服务实现（F7-S3，刀3）。
 *
 * <p><b>共同锁协议（写路径，§4.3/审查 M1 修订）</b>：无锁预读任务 → 窗口行 FOR UPDATE
 * （与关窗/对账同序，锁空走非锁预读分流，重开特许按 REOPENFLAG 放行）→ 任务行 FOR UPDATE
 * → 考核表行 FOR UPDATE → 本考核表全部共评行 FOR UPDATE（ID 序）→ 动态行作用域 FOR UPDATE，
 * 锁内重读并过三闸（TSTATE=1、窗口开或重开特许、共评行 FROZEN=0）。
 *
 * <p><b>合并语义（N19）</b>：perf_shared_score 是全组当前值唯一事实源，保存只合入本通道
 * RATABLEJSON 白名单内的值槽（越权/只读槽 fail-closed 报错，不落库）；null/空白/空数组=清槽
 * （移除键）；逐槽 diff 写 SHARED_SCORE_EDIT 审计并刷新 MODJSON。附件型（7）槽刀4 开放：
 * 文件 ID 数组经老校验器 fail-closed 三查（形态/存在性/后缀白名单），行 ID 稳定按槽差额平衡
 * 归属（旧−新 cancel、新−旧 submit），动态行删除先整销附件再删行。
 *
 * <p><b>提交闸（N20 同尺）</b>：只对本通道宇宙内数字(3)/单选(11)型非佐证槽做覆盖+必填，
 * 文本/日期/附件不参与（与引擎 SharedCompleteness 一把尺）；整组缺值由引擎挂 INCOMPLETE_SHARED。
 *
 * @author farm2-perf
 */
@Service
public class PerfSharedServiceImpl implements PerfSharedServiceInter {

    private static final String STATIC_DYN = "NONE";
    private static final int MAX_ERRORS = 5;
    private static final String TSTATE_DRAFT = "1";
    private static final String FROZEN_NO = "0";

    private final PerfEtaskDao etaskDao;
    private final PerfEtaskMapper etaskMapper;
    private final PerfGroupDao groupDao;
    private final PerfEunitDao eunitDao;
    private final PerfCycleDao cycleDao;
    private final PerfCycleWindowDao windowDao;
    private final PerfCycleWindowMapper windowMapper;
    private final PerfSheetMapper sheetMapper;
    private final PerfSharedScoreDao sharedScoreDao;
    private final PerfDynitemMapper dynitemMapper;
    private final CycleSchemeAssembler schemeAssembler;
    private final SchemeSnapshotLoader schemeSnapshotLoader;
    private final TicketValueValidator valueValidator;
    private final PerfAttachmentService attachmentService;
    private final PerfAuditServiceInter auditService;
    private final PerfRecalcService recalcService;

    public PerfSharedServiceImpl(PerfEtaskDao etaskDao, PerfEtaskMapper etaskMapper,
                                 PerfGroupDao groupDao, PerfEunitDao eunitDao,
                                 PerfCycleDao cycleDao, PerfCycleWindowDao windowDao,
                                 PerfCycleWindowMapper windowMapper, PerfSheetMapper sheetMapper,
                                 PerfSharedScoreDao sharedScoreDao, PerfDynitemMapper dynitemMapper,
                                 CycleSchemeAssembler schemeAssembler,
                                 SchemeSnapshotLoader schemeSnapshotLoader,
                                 TicketValueValidator valueValidator,
                                 PerfAttachmentService attachmentService,
                                 PerfAuditServiceInter auditService,
                                 PerfRecalcService recalcService) {
        this.etaskDao = etaskDao;
        this.etaskMapper = etaskMapper;
        this.groupDao = groupDao;
        this.eunitDao = eunitDao;
        this.cycleDao = cycleDao;
        this.windowDao = windowDao;
        this.windowMapper = windowMapper;
        this.sheetMapper = sheetMapper;
        this.sharedScoreDao = sharedScoreDao;
        this.dynitemMapper = dynitemMapper;
        this.schemeAssembler = schemeAssembler;
        this.schemeSnapshotLoader = schemeSnapshotLoader;
        this.valueValidator = valueValidator;
        this.attachmentService = attachmentService;
        this.auditService = auditService;
        this.recalcService = recalcService;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Override
    public SharedViewDto view(String etaskId, String loginname) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法打开共填视图");
        }
        PerfEtask etask = requireExistingSharedEtask(etaskId);
        //属主硬条：点码层拦不住横向越权，与老 getTicket 同尺子
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return buildView(etask);
    }

    @Override
    public SharedViewDto adminView(String etaskId) {
        //管理员只读：跳过属主硬条，组型断言不省
        return buildView(requireExistingSharedEtask(etaskId));
    }

    private SharedViewDto buildView(PerfEtask etask) {
        PerfCycle cycle = cycleDao.findById(etask.getCycleid());
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        Scheme.Unit unit = findUnit(scheme, etask.getUnitid());
        Map<String, Set<String>> channelUni = schemeSnapshotLoader
                .buildUniverse(scheme).get(etask.getUnitid());

        List<PerfSharedScore> rows = sharedScoreDao.listBySheet(etask.getSheetid()).stream()
                .filter(r -> etask.getGroupid().equals(r.getGroupid()))
                .toList();
        Map<SharedRowKey, PerfSharedScore> rowByKey = new LinkedHashMap<>();
        for (PerfSharedScore r : rows) {
            rowByKey.put(new SharedRowKey(r.getGroupid(), r.getIndkey(), r.getDynid()), r);
        }
        //附件元数据一次批量反解（TYPE=PERF_SHARED_SCORE，只回已注册持久文件，零 N+1）
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        Map<String, Map<String, List<AttachmentView>>> metasByRow =
                attachmentService.resolveSharedRowMetas(rows, fileValueKeys);

        SharedViewDto view = new SharedViewDto();
        view.setEtaskId(etask.getId());
        view.setCycleId(etask.getCycleid());
        view.setSheetId(etask.getSheetid());
        //被评人登录名富化：前端人物横幅凭此调免权限 userdetail 取头像（读路径窄查询，不加锁）
        view.setObjkey(sheetMapper.findObjkeyById(etask.getSheetid()));
        view.setGroupId(etask.getGroupid());
        view.setUnitId(etask.getUnitid());
        view.setUnitName(unit == null ? null : unit.getName());
        view.setTstate(etask.getTstate());
        view.setSubmittime(etask.getSubmittime());
        view.setReopenflag(etask.getReopenflag());
        view.setReadonly(!TSTATE_DRAFT.equals(etask.getTstate()));
        view.setFrozen(rows.stream().anyMatch(r -> "1".equals(r.getFrozen())));
        view.setCanManageDyn(isFirstUnit(etask));
        view.setUniverse(channelUni);
        view.setShowValues(unit == null ? null : unit.getShowValues());

        PerfCycleWindow window = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        view.setWstate(window == null ? null : window.getWstate());

        //当前值按快照挂接顺序装配，无共评行的挂接不出项
        List<SharedViewDto.ItemView> items = new ArrayList<>();
        for (Scheme.Gitem gitem : scheme.gitemsByGroup.getOrDefault(etask.getGroupid(), List.of())) {
            List<SharedViewDto.RowView> rowViews = new ArrayList<>();
            if ("1".equals(gitem.getDynamicadd())) {
                for (PerfSharedScore r : rows) {
                    if (gitem.getIndkey().equals(r.getIndkey()) && !STATIC_DYN.equals(r.getDynid())) {
                        rowViews.add(toRowView(r, metasByRow));
                    }
                }
            } else {
                PerfSharedScore r = rowByKey.get(
                        new SharedRowKey(etask.getGroupid(), gitem.getIndkey(), STATIC_DYN));
                if (r != null) {
                    rowViews.add(toRowView(r, metasByRow));
                }
            }
            if (!rowViews.isEmpty()) {
                SharedViewDto.ItemView iv = new SharedViewDto.ItemView();
                iv.setGitemId(gitem.getId());
                iv.setIndkey(gitem.getIndkey());
                iv.setRows(rowViews);
                items.add(iv);
            }
        }
        view.setItems(items);

        //动态行注册表（共评行出生即正式，全通道可见）
        List<SharedViewDto.DynRowView> dynRows = new ArrayList<>();
        for (Scheme.Gitem gitem : scheme.gitemsByGroup.getOrDefault(etask.getGroupid(), List.of())) {
            if (!"1".equals(gitem.getDynamicadd())) {
                continue;
            }
            for (PerfDynitem d : dynitemMapper.listByScope(etask.getCycleid(), etask.getSheetid(),
                    etask.getGroupid(), gitem.getIndkey())) {
                SharedViewDto.DynRowView dv = new SharedViewDto.DynRowView();
                dv.setId(d.getId());
                dv.setIndkey(d.getIndkey());
                dv.setSortcode(d.getSortcode());
                dv.setValuesjson(d.getValuesjson());
                dynRows.add(dv);
            }
        }
        view.setDynRows(dynRows);
        return view;
    }

    private SharedViewDto.RowView toRowView(PerfSharedScore r,
                                            Map<String, Map<String, List<AttachmentView>>> metasByRow) {
        SharedViewDto.RowView rv = new SharedViewDto.RowView();
        rv.setId(r.getId());
        rv.setDynId(r.getDynid());
        rv.setValues(PerfScoreValues.parse(r.getValuesjson()));
        rv.setFrozen(r.getFrozen());
        rv.setMod(parseModJson(r.getModjson()));
        Map<String, List<AttachmentView>> metas = metasByRow.get(r.getId());
        //无附件行不出对象（null），有附件行 valuekey→元数据清单，顺序=保存顺序
        rv.setFileMetas(metas == null || metas.isEmpty() ? null : metas);
        return rv;
    }

    /*--------------------------------- 写路径 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(String etaskId, SharedSaveDto dto, String loginname) {
        doWrite(etaskId, dto, loginname, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submit(String etaskId, SharedSaveDto dto, String loginname) {
        doWrite(etaskId, dto, loginname, true);
    }

    /**
     * 共评行内存身份：与库唯一索引 uk_perf_shared_biz(SHEETID,GROUPID,INDKEY,DYNID) 同维。
     * 单次写请求锁定一张考核表，故不再带 sheetId；组/指标/行三元组保证跨组同名指标绝不串键
     * （旧实现键仅 indkey|dynId，同表多共评组挂同名指标时互相覆盖，致同值误报必填缺失/异值写串组）。
     */
    private record SharedRowKey(String groupId, String indkey, String dynId) {
    }

    /** 动态行注册表作用域（组+指标）：dynId 全局唯一，集合值无需再带行维度。 */
    private record SharedScopeKey(String groupId, String indkey) {
    }

    /** 锁内一次性装齐的写上下文，各子方法共享，杜绝重复锁读与 N+1 */
    private static final class WriteCtx {
        PerfEtask etask;
        Scheme scheme;
        /** 本通道宇宙：null=全可评；内层缺键=该挂接全可评；空集=只读 */
        Map<String, Set<String>> channelUni;
        /** 锁内共评行：组+指标+行 → 行（全 sheet 锁定，复合键自带组隔离） */
        final Map<SharedRowKey, PerfSharedScore> rowByKey = new LinkedHashMap<>();
        /** 动态行白名单：组+指标 → 可见 dynId 集（锁读+本次增删维护） */
        final Map<SharedScopeKey, Set<String>> dynIdsByIndkey = new LinkedHashMap<>();
        /** dynId → 注册表行（删行校验用） */
        final Map<String, PerfDynitem> dynById = new LinkedHashMap<>();
        /** 保存后的内存合并态：组+指标+行 → values（提交校验用） */
        final Map<SharedRowKey, Map<String, Object>> mergedByKey = new LinkedHashMap<>();
        FarmUserContext user;
        String now;
    }

    /** 保存/提交同事务骨架：共同锁 → 动态行 → 槽合并 →（提交追加校验与状态翻转）→ afterCommit 重算 */
    private void doWrite(String etaskId, SharedSaveDto dto, String loginname, boolean submit) {
        if (StringUtils.isBlank(loginname)) {
            throw new RuntimeException("登录态失效，无法保存共填内容");
        }
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
        WriteCtx ctx = new WriteCtx();
        ctx.user = FarmUserContextLoader.getCurrentUser();
        ctx.now = FarmTimeTool.getTimeDate14();

        //①无锁预读：存在性+属主+组型=4（etaskId 只认路径，包体不携带）
        PerfEtask pre = requireOwnedSharedEtask(etaskId, loginname);
        PerfCycle cycle = lockEvaluationCycle(pre.getCycleid());

        //②窗口行 FOR UPDATE（W→E 锁序，对齐关窗/对账，防末窗死锁）；锁空非锁预读分流
        boolean openWindowLocked = lockWindowOrReject(pre);

        //③任务行 FOR UPDATE 后锁内重读，再断言属主/组型/任务态
        PerfEtask etask = etaskDao.lockById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        assertSharedGroup(etask);
        if (!TSTATE_DRAFT.equals(etask.getTstate())) {
            throw new RuntimeException("当前任务状态不允许保存（已提交或已关闭）");
        }
        //L1 收口：锁空分流（窗口已关）的放行依据原是锁前快照的 REOPENFLAG，
        //拿到任务行锁后用锁定态再断言一次，防刀5 重开/重关组合下快照与锁内事实不一致
        if (!openWindowLocked && !"1".equals(etask.getReopenflag())) {
            throw new RuntimeException("评价窗口已关闭且重开特许已失效，当前操作被拒绝");
        }
        ctx.etask = etask;

        //④考核表行 FOR UPDATE
        PerfSheet sheet = sheetMapper.lockById(etask.getSheetid());
        if (sheet == null) {
            throw new RuntimeException("考核表不存在或已删除");
        }
        //⑤本考核表全部共评行 FOR UPDATE（固定 ID 序，关窗/强停同锁集合）；复合键带组，跨组同名指标不撞键
        for (PerfSharedScore r : sharedScoreDao.lockBySheet(etask.getSheetid())) {
            ctx.rowByKey.put(new SharedRowKey(r.getGroupid(), r.getIndkey(), r.getDynid()), r);
        }

        //⑥快照方案、本通道宇宙、动态作用域锁读（共同锁最后一环）
        Scheme scheme = schemeAssembler.assemble(cycle, Set.of());
        if (findUnit(scheme, etask.getUnitid()) == null) {
            throw new RuntimeException("当前评价人通道已不存在，请刷新后重试");
        }
        ctx.scheme = scheme;
        ctx.channelUni = schemeSnapshotLoader.buildUniverse(scheme).get(etask.getUnitid());
        for (Scheme.Gitem gitem : scheme.gitemsByGroup.getOrDefault(etask.getGroupid(), List.of())) {
            if (!"1".equals(gitem.getDynamicadd())) {
                continue;
            }
            Set<String> ids = new LinkedHashSet<>();
            for (PerfDynitem d : dynitemMapper.listByScopeForUpdate(etask.getCycleid(),
                    etask.getSheetid(), etask.getGroupid(), gitem.getIndkey())) {
                ids.add(d.getId());
                ctx.dynById.put(d.getId(), d);
            }
            ctx.dynIdsByIndkey.put(new SharedScopeKey(etask.getGroupid(), gitem.getIndkey()), ids);
        }
        //内存合并态从锁内本组现存行拷贝（复合键已带组，直接按键取值即可）
        for (PerfSharedScore r : ctx.rowByKey.values()) {
            if (etask.getGroupid().equals(r.getGroupid())) {
                ctx.mergedByKey.put(new SharedRowKey(r.getGroupid(), r.getIndkey(), r.getDynid()),
                        new LinkedHashMap<>(PerfScoreValues.parse(r.getValuesjson())));
            }
        }

        //⑦动态行显式操作（N21：仅第一位单元；先于槽合并，产出 rowKey→新 dynId 映射）
        boolean canManageDyn = isFirstUnit(etask);
        Map<String, String> rowKeyToDynId = applyDynOps(dto, ctx, canManageDyn);

        //⑧槽合并落库（宇宙三态/附件拒写/类型校验/diff 审计/条件更新）
        mergeItems(dto, ctx, rowKeyToDynId);

        if (submit) {
            //⑨提交：本通道宇宙 3/11 型覆盖+必填（与引擎 N20 一把尺），空 items 绕不过
            List<String> errors = validateChannelSubmission(ctx);
            if (!errors.isEmpty()) {
                throw new RuntimeException("提交校验未通过：" + String.join("；", errors));
            }
            //⑩个人提交自锁 1→2（属主+期望态双闸，0 行=并发/越权）
            int claimed = etaskMapper.claimSubmit(etask.getId(), loginname, ctx.now);
            if (claimed != 1) {
                throw new RuntimeException("提交失败：无权操作该任务或任务状态已变更");
            }
            int cleared = etaskMapper.clearSubmitFlags(etask.getId(), ctx.now, loginname);
            if (cleared != 1) {
                throw new RuntimeException("提交后标记清理失败，任务状态不一致");
            }
            //⑪考核表 3→4（期望态推进，重开场景 0 行正常）
            sheetMapper.advanceToEvalInProgress(etask.getSheetid(), ctx.now);
            auditService.append("ETASK", etask.getId(), "TASK_SUBMIT", null,
                    Map.of("tstate", "2", "sheet_id", etask.getSheetid(),
                            "unit_id", etask.getUnitid()), null);
        }
        //⑫保存/提交均在事务提交后重算（N20：保存即当前事实）
        registerRecalcAfterCommit(etask.getSheetid());
    }

    /**
     * 窗口锁+门禁：锁到开窗中行即放行（返 true）；锁空走非锁预读区分无窗/待开/已关，
     * 已关窗仅当重开特许（REOPENFLAG=1）时放行（返 false，调用方须在任务行锁内二次断言）。
     * 与老 lockOpenWindowOrReject 同形。
     */
    private boolean lockWindowOrReject(PerfEtask etask) {
        List<PerfCycleWindow> locked = windowMapper.lockOpenUnitWindows(
                etask.getCycleid(), List.of(etask.getUnitid()));
        if (!locked.isEmpty()) {
            return true;
        }
        PerfCycleWindow pre = windowDao.findByUnitAnyState(etask.getCycleid(), etask.getUnitid());
        if (pre == null) {
            throw new RuntimeException("评价窗口不存在，当前操作被拒绝");
        }
        if ("1".equals(pre.getWstate())) {
            throw new RuntimeException("评价窗口尚未开放，当前操作被拒绝");
        }
        if (!"1".equals(etask.getReopenflag())) {
            throw new RuntimeException("评价窗口已关闭，窗口开放期外不可操作；如需修改请联系管理员走任务纠错通道");
        }
        return false;
    }

    /*--------------------------------- 动态行（N21） ---------------------------------*/

    /**
     * 显式 dynOps 落地。返回 rowKey→新建动态行真实 ID，供 items 行解析。
     * 非第一位单元提交任何增/删操作硬拒；第一位单元多人平等共写（行属主钉 SHARED）。
     */
    private Map<String, String> applyDynOps(SharedSaveDto dto, WriteCtx ctx, boolean canManageDyn) {
        Map<String, String> rowKeyToDynId = new LinkedHashMap<>();
        SharedSaveDto.DynOps ops = dto.getDynOps();
        List<String> added = ops == null ? null : ops.getAdded();
        List<String> deletedIds = ops == null ? null : ops.getDeletedIds();
        boolean hasOps = (added != null && !added.isEmpty()) || (deletedIds != null && !deletedIds.isEmpty());
        if (hasOps && !canManageDyn) {
            throw new RuntimeException("仅排第一位的评价人通道可以增删动态行，当前通道只能填写值");
        }
        if (!hasOps) {
            return rowKeyToDynId;
        }
        PerfEtask etask = ctx.etask;

        //新增：rowKey 全请求唯一 + 恰好被一个动态指标行引用
        if (added != null && !added.isEmpty()) {
            Set<String> uniqueKeys = new LinkedHashSet<>();
            for (String rk : added) {
                if (StringUtils.isBlank(rk) || !uniqueKeys.add(rk.trim())) {
                    throw new RuntimeException("动态行标识 rowKey 为空或在请求内重复：" + rk);
                }
            }
            Map<String, String> rowKeyIndkey = resolveAddedRowKeyIndkey(dto, ctx);
            for (String rk : uniqueKeys) {
                String indkey = rowKeyIndkey.get(rk);
                int nextSort = ctx.dynById.values().stream()
                        .filter(d -> indkey.equals(d.getIndkey()))
                        .map(PerfDynitem::getSortcode).filter(Objects::nonNull)
                        .max(Integer::compareTo).orElse(0) + 1;
                PerfDynitem row = new PerfDynitem();
                FarmDbFields.initInsertBean(row, ctx.user);
                row.setId(FarmUUID.getUUID32());
                row.setCycleid(etask.getCycleid());
                row.setSheetid(etask.getSheetid());
                row.setGroupid(etask.getGroupid());
                row.setIndkey(indkey);
                row.setValuesjson(null);//共评注册表不存业务值，值在 perf_shared_score
                row.setSortcode(nextSort);
                //ROWSTATE=2/RATERKEY=SHARED 由 SQL 钉死
                dynitemMapper.insertSharedRow(row);
                rowKeyToDynId.put(rk, row.getId());
                ctx.dynById.put(row.getId(), row);
                ctx.dynIdsByIndkey
                        .computeIfAbsent(new SharedScopeKey(etask.getGroupid(), indkey),
                                k -> new LinkedHashSet<>())
                        .add(row.getId());
                auditService.append("SCORE", etask.getSheetid(), "SHARED_ROW_ADD", null,
                        Map.of("indkey", indkey, "rowKey", rk, "dynId", row.getId(),
                                "sortcode", nextSort, "unitId", etask.getUnitid()), null);
            }
        }

        //删除：存在性+SHARED 属主校验，级联删共评当前值并逐行审计，最后物理删注册表
        if (deletedIds != null && !deletedIds.isEmpty()) {
            List<String> toDelete = new ArrayList<>();
            for (String dynId : new LinkedHashSet<>(deletedIds)) {
                PerfDynitem d = ctx.dynById.get(dynId);
                if (d == null || !etask.getGroupid().equals(d.getGroupid())) {
                    throw new RuntimeException("待删动态行不存在或不属于本评价组：" + dynId);
                }
                if (!SharedTicketNormalizer.SHARED_RATER_KEY.equals(d.getRaterkey())) {
                    //SQL 也钉 SHARED，服务层再拦一道纵深防御
                    throw new RuntimeException("动态行非共评共享行，禁止通过共评接口删除：" + dynId);
                }
                SharedRowKey key = new SharedRowKey(d.getGroupid(), d.getIndkey(), dynId);
                PerfSharedScore sharedRow = ctx.rowByKey.get(key);
                Map<String, Object> oldValues = sharedRow == null
                        ? Map.of() : PerfScoreValues.parse(sharedRow.getValuesjson());
                if (sharedRow != null) {
                    //N21 级联：删当前值行前先整销该行全部附件归属（不依赖 VALUESJSON 现存内容，
                    //files 引用计数保证多锚持有的文件不误伤）
                    attachmentService.cancelSharedRowAll(sharedRow.getId());
                    int deleted = sharedScoreDao.deleteDynamicRow(etask.getSheetid(), etask.getGroupid(),
                            d.getIndkey(), dynId);
                    if (deleted != 1) {
                        throw new RuntimeException("动态行当前值已定格，不能删除：" + dynId);
                    }
                    ctx.rowByKey.remove(key);
                    ctx.mergedByKey.remove(key);
                }
                Map<String, Object> before = new HashMap<>();
                before.put("indkey", d.getIndkey());
                before.put("dynId", dynId);
                before.put("oldValues", oldValues);
                before.put("unitId", etask.getUnitid());
                auditService.append("SCORE", etask.getSheetid(), "SHARED_ROW_DEL", before, null, null);
                ctx.dynById.remove(dynId);
                ctx.dynIdsByIndkey
                        .getOrDefault(new SharedScopeKey(d.getGroupid(), d.getIndkey()), Set.of())
                        .remove(dynId);
                toDelete.add(dynId);
            }
            dynitemMapper.deleteSharedByIds(toDelete);
        }
        return rowKeyToDynId;
    }

    /** added 每个 rowKey 必须被恰好一个动态指标 item 的无 dynId 行引用，返回 rowKey→indkey */
    private Map<String, String> resolveAddedRowKeyIndkey(SharedSaveDto dto, WriteCtx ctx) {
        Map<String, String> rowKeyIndkey = new LinkedHashMap<>();
        if (dto.getItems() == null) {
            throw new RuntimeException("动态行新增缺少对应的指标项内容");
        }
        for (SharedSaveDto.Item item : dto.getItems()) {
            Scheme.Gitem gitem = ctx.scheme.gitemById == null ? null : ctx.scheme.gitemById.get(item.getGitemId());
            if (gitem == null || !ctx.etask.getGroupid().equals(gitem.getGroupId())
                    || !"1".equals(gitem.getDynamicadd()) || item.getRows() == null) {
                continue;
            }
            for (SharedSaveDto.Row row : item.getRows()) {
                if (StringUtils.isBlank(row.getDynId()) && StringUtils.isNotBlank(row.getRowKey())) {
                    //L3 修复：rowKey 入口统一 trim，全链路只用归一值，避免空格变体报误导性错误
                    String normalizedKey = row.getRowKey().trim();
                    String prev = rowKeyIndkey.put(normalizedKey, gitem.getIndkey());
                    if (prev != null && !prev.equals(gitem.getIndkey())) {
                        throw new RuntimeException("动态行标识 rowKey 被多个指标引用，归属不唯一：" + normalizedKey);
                    }
                }
            }
        }
        for (String rk : dto.getDynOps().getAdded()) {
            String key = StringUtils.trim(rk);
            if (!rowKeyIndkey.containsKey(key)) {
                throw new RuntimeException("新增动态行未被任何指标项行引用，拒绝创建空行：" + key);
            }
        }
        return rowKeyIndkey;
    }

    /*--------------------------------- 槽合并 ---------------------------------*/

    /**
     * 逐项逐行合入本通道可写槽，结果维护在 ctx.mergedByKey（提交校验用）。
     */
    private void mergeItems(SharedSaveDto dto, WriteCtx ctx, Map<String, String> rowKeyToDynId) {
        PerfEtask etask = ctx.etask;
        if (dto.getItems() == null || dto.getItems().isEmpty()) {
            return;
        }

        //先做宇宙三态 fail-closed 前置校验（附件形态/存在性/后缀白名单由老校验器 fail-closed 复校）
        checkUniverseOrReject(dto, ctx, rowKeyToDynId);
        List<String> typeErrors = valueValidator.validateDraft(ctx.scheme,
                buildAdapterUniverse(ctx.channelUni), STATIC_DYN,
                toAdapterItems(dto, ctx, rowKeyToDynId));
        if (!typeErrors.isEmpty()) {
            throw new RuntimeException("共填内容校验未通过：" + String.join("；", typeErrors));
        }
        //L4：请求内同一业务键（组+指标+解析后行）只允许出现一次，重复直接拒绝——
        //否则同键后行盖前行，审计出现对外不可见的幻影中间值
        Set<SharedRowKey> seenRowKeys = new LinkedHashSet<>();

        for (SharedSaveDto.Item item : dto.getItems()) {
            Scheme.Gitem gitem = ctx.scheme.gitemById == null ? null : ctx.scheme.gitemById.get(item.getGitemId());
            if (gitem == null) {
                throw new RuntimeException("存在不属于当前方案的指标项：" + item.getGitemId());
            }
            if (!etask.getGroupid().equals(gitem.getGroupId())) {
                throw new RuntimeException("指标[" + gitem.getIndkey() + "]不属于本任务所在共评组，禁止写入");
            }
            if (item.getRows() == null) {
                continue;
            }
            for (SharedSaveDto.Row row : item.getRows()) {
                String dynId = resolveDynId(gitem, row, ctx, rowKeyToDynId);
                SharedRowKey key = new SharedRowKey(gitem.getGroupId(), gitem.getIndkey(), dynId);
                if (!seenRowKeys.add(key)) {
                    throw new RuntimeException("指标[" + gitem.getIndkey()
                            + "]同一行在本次请求中重复出现，拒绝重复写入：" + dynId);
                }
                PerfSharedScore existing = ctx.rowByKey.get(key);
                Map<String, Object> oldValues = existing == null
                        ? new LinkedHashMap<>() : PerfScoreValues.parse(existing.getValuesjson());
                Map<String, Object> merged = ctx.mergedByKey.computeIfAbsent(key, k -> new LinkedHashMap<>());
                Map<String, Object> newMod = new LinkedHashMap<>(
                        existing == null ? Map.of() : parseModJson(existing.getModjson()));
                Set<String> allowed = allowedSlots(ctx.channelUni, gitem.getId());
                //整行无变化时跳过写库（无槽变更不插空行、不发条件更新）
                boolean rowDirty = false;
                //附件按槽差额平衡计划：旧−新注销、新−旧注册，行写库成功后同事务执行（锚=真实行 ID）
                Set<String> cancelFileIds = new LinkedHashSet<>();
                Set<String> submitFileIds = new LinkedHashSet<>();

                for (Map.Entry<String, Object> e : nullSafe(row.getValues()).entrySet()) {
                    String vk = e.getKey();
                    Scheme.ValueDef def = findValueDef(gitem, vk);
                    if (def == null) {
                        throw new RuntimeException("指标[" + gitem.getIndkey() + "]含未定义字段：" + vk);
                    }
                    if (allowed != null && !allowed.contains(vk)) {
                        throw new RuntimeException("指标[" + gitem.getIndkey() + "]字段[" + vk
                                + "]不在本通道可填范围，禁止写入");
                    }
                    Object raw = e.getValue();
                    //null/空白串/空数组都算清槽：附件空数组与 null 同义，移除 JSON 键不留空壳
                    boolean clearing = raw == null
                            || (raw instanceof String s && StringUtils.isBlank(s))
                            || (raw instanceof Collection<?> c && c.isEmpty());
                    Object normalized = clearing ? null : normalizeValue(raw);
                    Object oldVal = oldValues.get(vk);
                    boolean changed;
                    if ("7".equals(def.getValuetype())) {
                        //M1 修复：佐证槽在校验器处整体免检，形态闸必须在本地补一道，
                        //否则非数组裸值会被 fileIdsOf 吞成空集，静默注销旧附件并写入畸形 JSON
                        if (!clearing && !(raw instanceof Collection)) {
                            throw new RuntimeException("指标[" + gitem.getIndkey() + "]附件型字段[" + vk
                                    + "]的值必须是文件 ID 数组");
                        }
                        //附件按文件 ID 集合判变（顺序不敏感），同步算差额平衡计划
                        Set<String> oldIds = fileIdsOf(oldVal);
                        Set<String> newIds = clearing ? Set.of() : fileIdsOf(raw);
                        changed = clearing ? oldValues.containsKey(vk) : !oldIds.equals(newIds);
                        if (changed) {
                            for (String fid : oldIds) {
                                if (!newIds.contains(fid)) {
                                    cancelFileIds.add(fid);
                                }
                            }
                            for (String fid : newIds) {
                                if (!oldIds.contains(fid)) {
                                    submitFileIds.add(fid);
                                }
                            }
                        }
                    } else {
                        changed = clearing ? oldValues.containsKey(vk)
                                : !valueEquals(oldVal, normalized);
                    }
                    if (!changed) {
                        continue;
                    }
                    rowDirty = true;
                    //逐槽 diff 审计（HashMap 允许 old/new 为 null）
                    Map<String, Object> before = new HashMap<>();
                    before.put("indkey", gitem.getIndkey());
                    before.put("dynid", dynId);
                    before.put("valuekey", vk);
                    before.put("old", oldVal);
                    before.put("unitId", etask.getUnitid());
                    Map<String, Object> after = new HashMap<>();
                    after.put("new", normalized);
                    after.put("operator", ctx.user == null ? null : ctx.user.getLoginname());
                    auditService.append("SCORE", etask.getSheetid(), "SHARED_SCORE_EDIT", before, after, null);

                    if (clearing) {
                        merged.remove(vk);//清槽=移除键，不留 null（审查 L8）
                        //F7-S4：痕迹同步移除让槽回归无主，下轮系统自动取数可写回；
                        //清槽事实已由上方逐槽 diff 审计（SHARED_SCORE_EDIT 含 old 值）留存，不依赖 mod 追溯
                        newMod.remove(vk);
                    } else {
                        merged.put(vk, normalized);
                        //MODJSON 刷新最后修改通道/人/时间；人工写入显式标 manual——
                        //系统槽被人工保存覆盖即转人工来源，自动刷新据此保护不再 clobber
                        Map<String, Object> mark = new LinkedHashMap<>();
                        mark.put("unitId", etask.getUnitid());
                        mark.put("loginname", ctx.user == null ? null : ctx.user.getLoginname());
                        mark.put("name", ctx.user == null ? null : ctx.user.getName());
                        mark.put("time", ctx.now);
                        mark.put(org.farm2.perf.constant.PerfSharedSource.MARK_SOURCE,
                                org.farm2.perf.constant.PerfSharedSource.MANUAL);
                        newMod.put(vk, mark);
                    }
                }

                if (!rowDirty) {
                    //无槽变更：不插空行、不发条件更新（mergedByKey 已保留原态供提交校验）
                    continue;
                }
                String anchorId;
                if (existing == null) {
                    //新行：锁内全部状态闸通过后才允许插入，uk 冲突兜底转友好报错
                    PerfSharedScore rowEntity = new PerfSharedScore();
                    FarmDbFields.initInsertBean(rowEntity, ctx.user);
                    rowEntity.setId(FarmUUID.getUUID32());
                    rowEntity.setNote(null);
                    rowEntity.setCycleid(etask.getCycleid());
                    rowEntity.setSheetid(etask.getSheetid());
                    rowEntity.setGroupid(etask.getGroupid());
                    rowEntity.setIndkey(gitem.getIndkey());
                    rowEntity.setDynid(dynId);
                    rowEntity.setValuesjson(JSON.toJSONString(merged));
                    rowEntity.setModjson(JSON.toJSONString(newMod));
                    rowEntity.setFrozen(FROZEN_NO);
                    rowEntity.setFreezetime(null);
                    //F7-S4：行级来源按槽级痕迹重算（人工新行结果=SRCTYPE 1/null，混合行可保留 2）
                    org.farm2.perf.constant.PerfSharedSource.recalcRowSource(rowEntity, newMod);
                    try {
                        sharedScoreDao.insertRow(rowEntity);
                    } catch (DuplicateKeyException dup) {
                        throw new RuntimeException("共填内容刚被他人更新，请刷新后重试");
                    }
                    ctx.rowByKey.put(key, rowEntity);
                    anchorId = rowEntity.getId();
                } else {
                    if ("1".equals(existing.getFrozen())) {
                        throw new RuntimeException("共填内容已定格，不能修改：指标[" + gitem.getIndkey() + "]");
                    }
                    existing.setValuesjson(JSON.toJSONString(merged));
                    existing.setModjson(JSON.toJSONString(newMod));
                    //F7-S4：人工覆盖系统槽后按痕迹重算行级来源（系统槽被改尽则 SRCTYPE 2→1）
                    org.farm2.perf.constant.PerfSharedSource.recalcRowSource(existing, newMod);
                    existing.setEtime(ctx.now);
                    existing.setEuserkey(ctx.user == null ? null : ctx.user.getLoginname());
                    existing.setEusername(ctx.user == null ? null : ctx.user.getName());
                    int affected = sharedScoreDao.updateValuesIfNotFrozen(existing);
                    if (affected != 1) {
                        //冻结守卫 0 行=并发定格，显式报错不静默吞
                        throw new RuntimeException("共填内容已定格或已被他人修改，请刷新后重试：指标["
                                + gitem.getIndkey() + "]");
                    }
                    anchorId = existing.getId();
                }
                //行落库成功后同事务平衡附件归属（零差额零调用；files 侧 submit/cancel 自身幂等）
                if (!cancelFileIds.isEmpty()) {
                    attachmentService.cancelSharedRow(anchorId, cancelFileIds);
                }
                if (!submitFileIds.isEmpty()) {
                    attachmentService.submitSharedRow(anchorId, submitFileIds);
                }
            }
        }
    }

    /** 宇宙三态前置 fail-closed 校验（附件形态/存在性/后缀与类型/区间/选项由老校验器适配器复校） */
    private void checkUniverseOrReject(SharedSaveDto dto, WriteCtx ctx,
                                       Map<String, String> rowKeyToDynId) {
        PerfEtask etask = ctx.etask;
        for (SharedSaveDto.Item item : nullSafe(dto.getItems())) {
            Scheme.Gitem gitem = ctx.scheme.gitemById == null ? null : ctx.scheme.gitemById.get(item.getGitemId());
            if (gitem == null || !etask.getGroupid().equals(gitem.getGroupId()) || item.getRows() == null) {
                continue;
            }
            Set<String> allowed = allowedSlots(ctx.channelUni, gitem.getId());
            for (SharedSaveDto.Row row : item.getRows()) {
                //dynId 合法性先校（白名单/rowKey 映射），避免脏行号穿透
                resolveDynId(gitem, row, ctx, rowKeyToDynId);
                for (Map.Entry<String, Object> e : nullSafe(row.getValues()).entrySet()) {
                    Scheme.ValueDef def = findValueDef(gitem, e.getKey());
                    if (def == null) {
                        throw new RuntimeException("指标[" + gitem.getIndkey() + "]含未定义字段：" + e.getKey());
                    }
                    if (allowed != null && !allowed.contains(e.getKey())) {
                        throw new RuntimeException("指标[" + gitem.getIndkey() + "]字段[" + e.getKey()
                                + "]不在本通道可填范围，禁止写入");
                    }
                }
            }
        }
    }

    /** 行 dynId 三分支解析：静态 NONE / 已存动态行白名单 / 同请求 rowKey 映射 */
    private String resolveDynId(Scheme.Gitem gitem, SharedSaveDto.Row row, WriteCtx ctx,
                                Map<String, String> rowKeyToDynId) {
        boolean dynamic = "1".equals(gitem.getDynamicadd());
        String dynId = row.getDynId();
        if (dynamic) {
            if (STATIC_DYN.equals(dynId)) {
                throw new RuntimeException("动态指标[" + gitem.getIndkey() + "]不接受静态行（DYNID=NONE）");
            }
            if (StringUtils.isNotBlank(dynId)) {
                Set<String> whitelist = ctx.dynIdsByIndkey
                        .getOrDefault(new SharedScopeKey(gitem.getGroupId(), gitem.getIndkey()), Set.of());
                if (!whitelist.contains(dynId)) {
                    throw new RuntimeException("动态行标识非法或不属于指标[" + gitem.getIndkey() + "]：" + dynId);
                }
                return dynId;
            }
            //L3：与新增侧同一把 trim 尺，带空格的 rowKey 也能命中映射
            String mapped = rowKeyToDynId.get(row.getRowKey() == null ? null : row.getRowKey().trim());
            if (mapped == null) {
                throw new RuntimeException("动态行未注册或行键不属于指标[" + gitem.getIndkey()
                        + "]：" + row.getRowKey());
            }
            return mapped;
        }
        if (StringUtils.isBlank(dynId) || STATIC_DYN.equals(dynId)) {
            return STATIC_DYN;
        }
        throw new RuntimeException("静态指标[" + gitem.getIndkey() + "]只接受静态行（DYNID=NONE），实际：" + dynId);
    }

    /** 提交闸：本通道宇宙内 3/11 型非佐证槽的覆盖+必填，动态行只判已存在行，与 N20 同尺 */
    private List<String> validateChannelSubmission(WriteCtx ctx) {
        List<String> errors = new ArrayList<>();
        String groupId = ctx.etask.getGroupid();
        for (Scheme.Gitem gitem : ctx.scheme.gitemsByGroup.getOrDefault(groupId, List.of())) {
            Set<String> allowed = allowedSlots(ctx.channelUni, gitem.getId());
            if (allowed != null && allowed.isEmpty()) {
                continue;//本通道对该挂接只读，无填写义务
            }
            if (isAssistOnly(gitem)) {
                continue;//纯佐证指标不产生义务
            }
            List<Scheme.ValueDef> required = new ArrayList<>();
            if (gitem.getValues() != null) {
                for (Scheme.ValueDef vd : gitem.getValues()) {
                    if (vd.isAssist()) {
                        continue;
                    }
                    if (!"3".equals(vd.getValuetype()) && !"11".equals(vd.getValuetype())) {
                        continue;//文本/日期/附件不参与必需，与 SharedCompleteness 同尺
                    }
                    if (allowed != null && !allowed.contains(vd.getValuekey())) {
                        continue;
                    }
                    required.add(vd);
                }
            }
            if (required.isEmpty()) {
                continue;
            }
            if (!"1".equals(gitem.getDynamicadd())) {
                Map<String, Object> vals = ctx.mergedByKey
                        .get(new SharedRowKey(groupId, gitem.getIndkey(), STATIC_DYN));
                for (Scheme.ValueDef vd : required) {
                    if (isBlankVal(vals == null ? null : vals.get(vd.getValuekey()))) {
                        addError(errors, "指标[" + gitem.getIndkey() + "]必填字段缺失：" + vd.getName());
                    }
                }
            } else {
                //动态指标只对已存在行判定，零行不卡（N20）；复合键按组+指标精确过滤，不靠字符串前缀
                List<Map<String, Object>> existingRows = ctx.mergedByKey.entrySet().stream()
                        .filter(e -> groupId.equals(e.getKey().groupId())
                                && gitem.getIndkey().equals(e.getKey().indkey())
                                && !STATIC_DYN.equals(e.getKey().dynId()))
                        .map(Map.Entry::getValue).toList();
                for (Map<String, Object> vals : existingRows) {
                    for (Scheme.ValueDef vd : required) {
                        if (isBlankVal(vals.get(vd.getValuekey()))) {
                            addError(errors, "指标[" + gitem.getIndkey() + "]动态行必填字段缺失：" + vd.getName());
                        }
                    }
                }
            }
        }
        return errors;
    }

    /*--------------------------------- 适配老校验器 ---------------------------------*/

    /** 虚拟单元 NONE 桶：null=全可评时不放入，老校验器 getOrDefault 空 map 即全可评语义 */
    private Map<String, Map<String, Set<String>>> buildAdapterUniverse(Map<String, Set<String>> channelUni) {
        Map<String, Map<String, Set<String>>> uni = new HashMap<>();
        if (channelUni != null) {
            uni.put(STATIC_DYN, channelUni);
        }
        return uni;
    }

    /** SharedSaveDto → DraftSaveDto 形状（清槽条目不参与类型校验，rowKey 解析成真实 dynId） */
    private List<DraftSaveDto.ItemInput> toAdapterItems(SharedSaveDto dto, WriteCtx ctx,
                                                         Map<String, String> rowKeyToDynId) {
        List<DraftSaveDto.ItemInput> out = new ArrayList<>();
        for (SharedSaveDto.Item item : nullSafe(dto.getItems())) {
            Scheme.Gitem gitem = ctx.scheme.gitemById == null ? null : ctx.scheme.gitemById.get(item.getGitemId());
            if (gitem == null || item.getRows() == null) {
                continue;
            }
            DraftSaveDto.ItemInput ii = new DraftSaveDto.ItemInput();
            ii.setGitemId(item.getGitemId());
            ii.setIndkey(item.getIndkey());
            List<DraftSaveDto.RowInput> rows = new ArrayList<>();
            for (SharedSaveDto.Row row : item.getRows()) {
                DraftSaveDto.RowInput ri = new DraftSaveDto.RowInput();
                //L3：rowKey 查表统一 trim，与合并侧归一值对齐
                String lookupKey = row.getRowKey() == null ? null : row.getRowKey().trim();
                String dynId = StringUtils.isBlank(row.getDynId())
                        ? rowKeyToDynId.get(lookupKey) : row.getDynId();
                ri.setDynId(StringUtils.defaultIfBlank(dynId, STATIC_DYN));
                Map<String, Object> nonBlank = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : nullSafe(row.getValues()).entrySet()) {
                    if (e.getValue() != null
                            && !(e.getValue() instanceof String s && StringUtils.isBlank(s))) {
                        nonBlank.put(e.getKey(), e.getValue());
                    }
                }
                ri.setValues(nonBlank);
                rows.add(ri);
            }
            ii.setRows(rows);
            out.add(ii);
        }
        return out;
    }

    /*--------------------------------- 入口断言/辅助 ---------------------------------*/

    private PerfEtask requireExistingSharedEtask(String etaskId) {
        if (StringUtils.isBlank(etaskId)) {
            throw new RuntimeException("缺少评价任务标识");
        }
        PerfEtask etask = etaskDao.findById(etaskId);
        if (etask == null || "9".equals(etask.getState())) {
            throw new RuntimeException("评价任务不存在或已删除");
        }
        assertSharedGroup(etask);
        return etask;
    }

    private PerfEtask requireOwnedSharedEtask(String etaskId, String loginname) {
        PerfEtask etask = requireExistingSharedEtask(etaskId);
        if (!loginname.equals(etask.getRaterkey())) {
            throw new RuntimeException("无权操作该评价任务");
        }
        return etask;
    }

    /** 四端点公共门禁：任务所属组必须是共评组（4 型），新 shared 端点拒非 4 */
    private void assertSharedGroup(PerfEtask etask) {
        PerfGroup group = groupDao.findById(etask.getGroupid());
        if (group == null || !"4".equals(group.getGrouptype())) {
            throw new RuntimeException("该任务不是共评组任务，共评接口拒绝访问");
        }
    }

    /** 第一位单元判定（N21）：活表 perf_eunit 按 SORTCODE 排序取首行比对当前通道 */
    private boolean isFirstUnit(PerfEtask etask) {
        List<PerfEunit> units = eunitDao.findByGroup(etask.getGroupid());
        return !units.isEmpty() && etask.getUnitid().equals(units.get(0).getId());
    }

    private Scheme.Unit findUnit(Scheme scheme, String unitId) {
        if (scheme.getUnits() == null) {
            return null;
        }
        return scheme.getUnits().stream().filter(u -> unitId.equals(u.getId())).findFirst().orElse(null);
    }

    /** 本通道对某挂接的可写槽：null=全可评，空集=只读 */
    private Set<String> allowedSlots(Map<String, Set<String>> channelUni, String gitemId) {
        if (channelUni == null) {
            return null;
        }
        return channelUni.get(gitemId);
    }

    private Scheme.ValueDef findValueDef(Scheme.Gitem gitem, String vk) {
        if (gitem.getValues() == null) {
            return null;
        }
        return gitem.getValues().stream().filter(v -> vk.equals(v.getValuekey())).findFirst().orElse(null);
    }

    private boolean isAssistOnly(Scheme.Gitem gitem) {
        if (gitem.getValues() == null || gitem.getValues().isEmpty()) {
            return false;
        }
        return gitem.getValues().stream().allMatch(Scheme.ValueDef::isAssist);
    }

    /** 入参数字归一 BigDecimal（与 PerfScoreValues 同口径），保证 diff 与落库形状稳定 */
    private Object normalizeValue(Object val) {
        if (val instanceof Number num) {
            return new BigDecimal(num.toString());
        }
        return val;
    }

    /** 值相等判定：BigDecimal 按 compareTo（1 与 1.0 视为同值），其余 Objects.equals */
    private boolean valueEquals(Object a, Object b) {
        if (a instanceof BigDecimal da && b instanceof BigDecimal db) {
            return da.compareTo(db) == 0;
        }
        return Objects.equals(a, b);
    }

    /**
     * 附件槽值→文件 ID 有序集合（去空白、去重、保序）。契约形态=JSON 数组，
     * 保存口已由老校验器 fail-closed 拦截非数组入参；库里历史畸形值防御性按空集处理，
     * 不让差额平衡在单条脏数据上炸事务。
     */
    private Set<String> fileIdsOf(Object val) {
        Set<String> ids = new LinkedHashSet<>();
        if (val instanceof Collection<?> coll) {
            for (Object o : coll) {
                if (o != null && !o.toString().isBlank()) {
                    ids.add(o.toString());
                }
            }
        }
        return ids;
    }

    private boolean isBlankVal(Object v) {
        return v == null || v.toString().isBlank();
    }

    private void addError(List<String> errors, String message) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(message);
        }
    }

    private <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    private Map<String, Object> nullSafe(Map<String, Object> map) {
        return map == null ? Map.of() : map;
    }

    private Map<String, SharedViewDto.ModMark> parseModJson(String modjson) {
        Map<String, SharedViewDto.ModMark> out = new LinkedHashMap<>();
        if (StringUtils.isBlank(modjson)) {
            return out;
        }
        try {
            JSONObject obj = JSON.parseObject(modjson);
            if (obj == null) {
                return out;
            }
            for (String vk : obj.keySet()) {
                JSONObject mark = obj.getJSONObject(vk);
                if (mark == null) {
                    continue;
                }
                SharedViewDto.ModMark mm = new SharedViewDto.ModMark();
                mm.setUnitId(mark.getString("unitId"));
                mm.setLoginname(mark.getString("loginname"));
                mm.setName(mark.getString("name"));
                mm.setTime(mark.getString("time"));
                //F7-S4：槽级来源回传；历史痕迹无 source 字段时兜底 manual（人工保护口径）
                String source = mark.getString(org.farm2.perf.constant.PerfSharedSource.MARK_SOURCE);
                mm.setSource(source == null || source.isBlank()
                        ? org.farm2.perf.constant.PerfSharedSource.MANUAL : source);
                com.alibaba.fastjson2.JSONArray srcArr =
                        mark.getJSONArray(org.farm2.perf.constant.PerfSharedSource.MARK_SRC_IDS);
                mm.setSrcIds(srcArr == null ? null : srcArr.toJavaList(String.class));
                out.put(vk, mm);
            }
        } catch (Exception ignore) {
            return out;//坏 MODJSON 不炸视图，留审计可查
        }
        return out;
    }

    /*--------------------------------- 刀5a 定格旁路（§4.3 共同锁） ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int freezeOnWindowClose(String cycleId, String groupId, String reason) {
        //审查 M1 修复：同组窗口行全部 FOR UPDATE（UNITID 固定序）后再判末窗。
        //closeWindow 入口已先做同一次加锁（2026-11-20 并发双关死锁修复，同事务重入无成本），
        //此处保留作本方法的独立防御（其他调用方/未来路径不依赖入口纪律）；
        //RR 隔离下普通快照读看不到并发事务未提交的认领，会让并发双关双双漏冻，
        //锁内当前读把同组关窗串行化，后拿锁者见到全 3 才冻，不漏冻不谎报
        List<PerfCycleWindow> groupWindows = windowMapper.lockByCycleGroup(cycleId, groupId);
        for (PerfCycleWindow w : nullSafe(groupWindows)) {
            if (!"3".equals(w.getWstate())) {
                return 0;
            }
        }
        List<String> sheetIds = sharedScoreDao.listSheetIdsByCycleGroup(cycleId, groupId);
        lockSheetsAndSharedRows(sheetIds);
        int frozen = sharedScoreDao.freezeByCycleGroup(cycleId, groupId, FarmTimeTool.getTimeDate14());
        if (frozen > 0) {
            appendFreezeAudit(cycleId, groupId, sheetIds, frozen, "window_close", reason);
        }
        return frozen;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int freezeOnCycleStop(String cycleId, String reason) {
        //只冻真正写过共评行的组，没写过数据的组 freeze 也是 0 行，无事实不留痕
        List<String> groupIds = sharedScoreDao.listGroupIdsByCycle(cycleId);
        if (groupIds.isEmpty()) {
            return 0;
        }
        List<String> sheetIds = sharedScoreDao.listSheetIdsByCycle(cycleId);
        lockSheetsAndSharedRows(sheetIds);
        String now = FarmTimeTool.getTimeDate14();
        int total = 0;
        for (String groupId : groupIds) {
            int frozen = sharedScoreDao.freezeByCycleGroup(cycleId, groupId, now);
            total += frozen;
            if (frozen > 0) {
                appendFreezeAudit(cycleId, groupId, sheetIds, frozen, "cycle_stop", reason);
            }
        }
        return total;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int freezeOnSheetReclose(String sheetId, String cycleId, String reason) {
        //锁序与保存路径一致：sheet 行 FOR UPDATE → 本表共评行 ID 序 FOR UPDATE。
        //N1 因果链：closeToCalibrationAtomic 成功=全表无 TSTATE=1 任务，而保存硬要求 TSTATE=1，
        //故此处跨组冻结不会误伤在写的人；后续各组任务重开时 unfreezeOnReopen 按组解冻自愈
        PerfSheet sheet = sheetMapper.lockById(sheetId);
        if (sheet == null) {
            throw new RuntimeException("考核表不存在或已删除");
        }
        List<PerfSharedScore> rows = sharedScoreDao.lockBySheet(sheetId);
        if (rows.isEmpty()) {
            return 0;
        }
        int frozen = sharedScoreDao.freezeBySheet(sheetId, FarmTimeTool.getTimeDate14());
        if (frozen > 0) {
            Map<String, Object> after = new LinkedHashMap<>();
            //审查 L1 修复：§4.6 规定 SHARED_FREEZE 统一锚 CYCLE/cycleId，sheet_id 留 after 备查
            after.put("sheet_id", sheetId);
            after.put("frozen_rows", frozen);
            after.put("trigger", "sheet_reclose");
            auditService.append("CYCLE", cycleId, "SHARED_FREEZE", null, after, reason);
        }
        return frozen;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int unfreezeOnReopen(String etaskId, String sheetId, String groupId, String reason) {
        //锁序与保存路径一致：sheet 行 FOR UPDATE → 本表共评行 ID 序 FOR UPDATE
        PerfSheet sheet = sheetMapper.lockById(sheetId);
        if (sheet == null) {
            throw new RuntimeException("考核表不存在或已删除");
        }
        List<PerfSharedScore> rows = sharedScoreDao.lockBySheet(sheetId);
        if (rows.isEmpty()) {
            return 0;
        }
        int unfrozen = sharedScoreDao.unfreezeBySheetGroup(sheetId, groupId, FarmTimeTool.getTimeDate14());
        if (unfrozen > 0) {
            Map<String, Object> after = new LinkedHashMap<>();
            //审查 L1 修复：§4.6 规定 SHARED_REOPEN 锚 ETASK/etaskId，sheet/group 留 after 备查
            after.put("sheet_id", sheetId);
            after.put("group_id", groupId);
            after.put("unfrozen_rows", unfrozen);
            after.put("trigger", "task_reopen");
            auditService.append("ETASK", etaskId, "SHARED_REOPEN", null, after, reason);
        }
        return unfrozen;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cascadeDeleteCycle(String cycleId) {
        List<String> rowIds = sharedScoreDao.listIdsByCycle(cycleId);
        if (rowIds.isEmpty()) {
            return;
        }
        //附件先销：逐行整销 PERF_SHARED_SCORE 名下归属，再物理删行，防孤儿文件注册
        rowIds.forEach(attachmentService::cancelSharedRowAll);
        sharedScoreDao.deleteByCycleId(cycleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cascadeDeleteSheet(String sheetId) {
        List<String> rowIds = sharedScoreDao.listIdsBySheet(sheetId);
        if (rowIds.isEmpty()) {
            return;
        }
        rowIds.forEach(attachmentService::cancelSharedRowAll);
        sharedScoreDao.deleteBySheetId(sheetId);
    }

    /** 共同锁：有行考核表按 SHEETID 升序 → 每张表 sheet 行锁 → 表内共评行 ID 序锁（与保存路径同序防死锁） */
    /** 共评保存/提交先锁周期，再沿用窗口→任务→考核表→共评行顺序。 */
    private PerfCycle lockEvaluationCycle(String cycleId) {
        PerfCycle cycle = cycleDao.lockById(cycleId);
        if (cycle == null || !"1".equals(cycle.getState())) {
            throw new RuntimeException("考核周期不存在");
        }
        if (!Set.of("2", "3", "4").contains(cycle.getCstate())) {
            throw new RuntimeException("评价已收口，共填写入口已关闭");
        }
        return cycle;
    }

    private void lockSheetsAndSharedRows(List<String> sheetIds) {
        for (String sheetId : sheetIds) {
            sheetMapper.lockById(sheetId);
            sharedScoreDao.lockBySheet(sheetId);
        }
    }

    /** 周期级冻结审计（关窗/强停共用）：OBJTYPE=CYCLE，after 带组/受影响表/行数/触发源 */
    private void appendFreezeAudit(String cycleId, String groupId, List<String> sheetIds,
                                   int frozen, String trigger, String reason) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("group_id", groupId);
        after.put("affected_sheet_ids", sheetIds);
        after.put("frozen_rows", frozen);
        after.put("trigger", trigger);
        auditService.append("CYCLE", cycleId, "SHARED_FREEZE", null, after, reason);
    }

    /** afterCommit 注册重算（与 PerfEtaskServiceImpl 同范式）；无事务上下文时直调兜底 */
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
