package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.extern.slf4j.Slf4j;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.constant.PerfSharedSource;
import org.farm2.perf.dao.PerfCycleDao;
import org.farm2.perf.dao.PerfSharedScoreDao;
import org.farm2.perf.dao.PerfSheetDao;
import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F7-S4：共评组（GROUPTYPE=4）7 型单元的取数写入器，与 {@link ExtractionResolver}（环评组写 perf_score）
 * 共用 {@link ExtractionValueCollector} 的取数口径，把系统值 merge 进共填当前值表 perf_shared_score。
 *
 * <p><b>同槽治理（2026-12-04 拍板）</b>：自动路径（开窗初取/入池刷新）不静默覆盖人工修正——
 * MODJSON 槽标 source=manual（含历史无 source 的旧 mark，兜底视同 manual）的槽跳过；
 * 系统反向覆盖人工只允许走管理员手动重采（{@link PerfRefetchService}，S4-4 收口）。
 * 人工清槽后 mark 一并消失，下轮自动取数可写回。
 *
 * <p><b>锁序</b>：cycle 行锁 → sheet 行锁 → 受影响业务键 lockByBiz，是人工保存共同锁
 * （cycle→window→etask→sheet→共评行）的子集且同序，靠 cycle 行锁与人工事务串行，无死锁面。
 * 本组件不声明事务边界，加入调用方（开窗/刷新）既有事务。
 *
 * <p>block 结局只撤 source=system 的槽，人工槽原样保留；撤完行内无任何值则物理删空壳行，
 * 保持业务键 uk 干净。行 FROZEN=1 时整挂接跳过（对齐 F6 定格语义，重采破冻结走 S4-4 专用链）。
 *
 * @author farm2-perf
 */
@Slf4j
@Component
public class SharedExtractionWriter {

    private static final String STATIC_DYN = "NONE";
    private static final String FROZEN_YES = "1";

    private final ExtractionValueCollector collector;
    private final PerfSharedScoreDao sharedScoreDao;
    private final PerfCycleDao cycleDao;
    private final PerfSheetDao sheetDao;

    public SharedExtractionWriter(ExtractionValueCollector collector,
                                  PerfSharedScoreDao sharedScoreDao,
                                  PerfCycleDao cycleDao,
                                  PerfSheetDao sheetDao) {
        this.collector = collector;
        this.sharedScoreDao = sharedScoreDao;
        this.cycleDao = cycleDao;
        this.sheetDao = sheetDao;
    }

    /**
     * 单 sheet×单共评 7 型单元的取数结果。
     *
     * @param touched          本轮有任何共评行写/删（调用方据此触发重算）
     * @param writtenSlots     新写/覆写的系统槽数
     * @param retractedSlots   block 撤掉的系统槽数
     * @param manualProtected  因人工修正而跳过的槽数
     * @param frozenSkipped    因共评行定格而整挂接跳过的数量
     * @param blockedGitems    block 挂接数
     */
    public record SharedExtractResult(boolean touched, int writtenSlots, int retractedSlots,
                                      int manualProtected, int frozenSkipped, int blockedGitems) {
        public static SharedExtractResult empty() {
            return new SharedExtractResult(false, 0, 0, 0, 0, 0);
        }
    }

    /** 自动取数（manual 槽保护）；周期/考核表行锁内完成全部 merge */
    public SharedExtractResult write(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit, Scheme scheme) {
        return write(cycle, sheet, unit, scheme, false);
    }

    /**
     * 管理员手动重采：forceManualOverride=true 时系统新值全量覆盖（含人工修正槽，mark 重置 system），
     * 是系统反向覆盖人工的唯一显式通道；block 结局仍只撤系统槽、人工救场值保留（取不到数不动人工）。
     * 调用方须先破共评行冻结（unfreezeBySheetGroup）。
     */
    public SharedExtractResult forceWrite(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit, Scheme scheme) {
        return write(cycle, sheet, unit, scheme, true);
    }

    private SharedExtractResult write(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit,
                                      Scheme scheme, boolean forceManualOverride) {
        //①cycle 行锁（与人工保存同序先行，串行化同一周期上的写事务）
        PerfCycle lockedCycle = cycleDao.lockById(cycle.getId());
        if (lockedCycle == null || "9".equals(lockedCycle.getState())) {
            throw new RuntimeException("考核周期不存在或已删除，无法取数：" + cycle.getId());
        }
        //②sheet 行锁
        PerfSheet lockedSheet = sheetDao.lockById(sheet.getId());
        if (lockedSheet == null || "9".equals(lockedSheet.getState())) {
            throw new RuntimeException("考核表不存在或已删除，无法取数：" + sheet.getId());
        }

        ExtractionValueCollector.CollectedUnit collected = collector.collect(cycle, sheet, unit, scheme);
        //定义层已禁共评 skip（保存/发布双闸）；运行期防御：skip 视同全部挂接 block，只撤系统槽、不落台账
        List<ExtractionValueCollector.GitemOutcome> outcomes = collected.skipped()
                ? allBlockedOutcomes(unit, scheme) : collected.outcomes();
        if (outcomes.isEmpty()) {
            return SharedExtractResult.empty();
        }

        String now = FarmTimeTool.getTimeDate14();
        int written = 0;
        int retracted = 0;
        int manualProtected = 0;
        int frozenSkipped = 0;
        int blocked = 0;
        boolean touched = false;

        for (ExtractionValueCollector.GitemOutcome outcome : outcomes) {
            Scheme.Gitem gitem = outcome.gitem();
            //③业务键行锁（人工保存锁全表 ID 序，本组件锁单行；cycle 锁先行保证两事务不并发）
            PerfSharedScore existing =
                    sharedScoreDao.lockByBiz(sheet.getId(), unit.getGroupId(), gitem.getIndkey(), STATIC_DYN);
            if (existing != null && FROZEN_YES.equals(existing.getFrozen())) {
                frozenSkipped++;
                continue;
            }
            Map<String, Object> merged = existing == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(PerfScoreValues.parse(existing.getValuesjson()));
            JSONObject mod = existing == null
                    ? new JSONObject(new LinkedHashMap<>()) : parseMod(existing.getModjson());
            //行级脏标记：人工保护跳过/无槽变更时不触库（对齐人工保存 mergeItems 的 rowDirty 口径）
            boolean rowDirty = false;

            if (outcome instanceof ExtractionValueCollector.Collected ok) {
                for (Map.Entry<String, ExtractionValueCollector.SlotValue> e : ok.slots().entrySet()) {
                    String vk = e.getKey();
                    JSONObject curMark = mod.getJSONObject(vk);
                    if (!forceManualOverride && isManualMark(curMark)) {
                        //人工修正保护：自动取数不覆盖，看板以"人工覆盖"计数，手动重采才可反向覆盖
                        manualProtected++;
                        continue;
                    }
                    merged.put(vk, e.getValue().value());
                    mod.put(vk, systemMark(unit, e.getValue().srcIds(), now));
                    written++;
                    rowDirty = true;
                }
            } else {
                ExtractionValueCollector.Blocked b = (ExtractionValueCollector.Blocked) outcome;
                blocked++;
                //block 只撤系统槽：人工槽/无标记槽原样保留，撤完空行再物理清理
                for (String vk : b.managedSlots()) {
                    if (!isSystemMark(mod.getJSONObject(vk))) {
                        continue;
                    }
                    merged.remove(vk);
                    mod.remove(vk);
                    retracted++;
                    rowDirty = true;
                }
            }

            if (!rowDirty) {
                //无槽变更：不插空行、不发条件更新（人工保护全跳过/block 无系统槽可撤均落此分支）
                continue;
            }
            if (merged.isEmpty()) {
                if (existing != null) {
                    sharedScoreDao.deleteStaticRowIfNotFrozen(sheet.getId(), unit.getGroupId(), gitem.getIndkey());
                    touched = true;
                }
                continue;
            }
            touched = true;
            if (existing == null) {
                sharedScoreDao.insertRow(buildNewRow(cycle, sheet, unit, gitem, merged, mod, now));
            } else {
                existing.setValuesjson(JSON.toJSONString(merged));
                existing.setModjson(mod.toJSONString());
                PerfSharedSource.recalcRowSource(existing, mod);
                existing.setEtime(now);
                existing.setEuserkey(PerfProcessConstants.SYSTEM_LOGIN);
                existing.setEusername(PerfProcessConstants.SYSTEM_NAME);
                int affected = sharedScoreDao.updateSystemRow(existing);
                if (affected != 1) {
                    //冻结守卫 0 行=并发定格，显式报错不静默吞
                    throw new RuntimeException("共评系统值写入遇到定格冲突，请刷新后重试：指标["
                            + gitem.getIndkey() + "]");
                }
            }
        }
        return new SharedExtractResult(touched, written, retracted, manualProtected, frozenSkipped, blocked);
    }

    /*--------------------------------- 内部工具 ---------------------------------*/

    /** skip 防御：EVALREF 全部挂接按 Blocked 构造（只撤系统槽，不产生新值） */
    private List<ExtractionValueCollector.GitemOutcome> allBlockedOutcomes(Scheme.Unit unit, Scheme scheme) {
        PerfExtractConfig config = PerfEvalRefUtils.parseExtractQuietly(unit.getEvalref());
        if (config == null) {
            return List.of();
        }
        log.warn("共评 7 型单元出现 skip 结局（定义层应已拦截），按 block 防御处理 unit={}", unit.getId());
        List<ExtractionValueCollector.GitemOutcome> out = new ArrayList<>();
        for (String gitemId : config.gitemIds()) {
            Scheme.Gitem gi = scheme.gitemById == null ? null : scheme.gitemById.get(gitemId);
            if (gi == null) {
                continue;
            }
            out.add(new ExtractionValueCollector.Blocked(gi,
                    new LinkedHashSet<>(config.valuesOf(gitemId).keySet())));
        }
        return out;
    }

    private JSONObject systemMark(Scheme.Unit unit, List<String> srcIds, String now) {
        JSONObject mark = new JSONObject(new LinkedHashMap<>());
        mark.put("unitId", unit.getId());
        mark.put("loginname", PerfProcessConstants.SYSTEM_LOGIN);
        mark.put("name", PerfSharedSource.SYSTEM_MARK_NAME);
        mark.put("time", now);
        mark.put(PerfSharedSource.MARK_SOURCE, PerfSharedSource.SYSTEM);
        mark.put(PerfSharedSource.MARK_SRC_IDS, srcIds == null ? List.of() : srcIds);
        return mark;
    }

    private PerfSharedScore buildNewRow(PerfCycle cycle, PerfSheet sheet, Scheme.Unit unit,
                                        Scheme.Gitem gitem, Map<String, Object> merged,
                                        JSONObject mod, String now) {
        PerfSharedScore row = new PerfSharedScore();
        row.setId(FarmUUID.getUUID32());
        row.setCtime(now);
        row.setEtime(now);
        row.setCuserkey(PerfProcessConstants.SYSTEM_LOGIN);
        row.setEuserkey(PerfProcessConstants.SYSTEM_LOGIN);
        row.setCusername(PerfProcessConstants.SYSTEM_NAME);
        row.setEusername(PerfProcessConstants.SYSTEM_NAME);
        row.setState("1");
        row.setNote(null);
        row.setCycleid(cycle.getId());
        row.setSheetid(sheet.getId());
        row.setGroupid(unit.getGroupId());
        row.setIndkey(gitem.getIndkey());
        row.setDynid(STATIC_DYN);
        row.setValuesjson(JSON.toJSONString(merged));
        row.setModjson(mod.toJSONString());
        row.setFrozen("0");
        row.setFreezetime(null);
        PerfSharedSource.recalcRowSource(row, mod);
        return row;
    }

    /** 人工槽：显式 manual 或历史无 source 标记（兜底视同人工，自动刷新不得覆盖） */
    private boolean isManualMark(JSONObject mark) {
        return mark != null && !PerfSharedSource.SYSTEM.equals(mark.getString(PerfSharedSource.MARK_SOURCE));
    }

    private boolean isSystemMark(JSONObject mark) {
        return mark != null && PerfSharedSource.SYSTEM.equals(mark.getString(PerfSharedSource.MARK_SOURCE));
    }

    private JSONObject parseMod(String modjson) {
        if (modjson == null || modjson.isBlank()) {
            return new JSONObject(new LinkedHashMap<>());
        }
        try {
            JSONObject obj = JSON.parseObject(modjson);
            return obj == null ? new JSONObject(new LinkedHashMap<>()) : obj;
        } catch (Exception e) {
            //坏 MODJSON 不炸取数：按空痕迹处理，现存值仍在 VALUESJSON，槽级来源回退人工兜底
            log.warn("共评行 MODJSON 解析失败，按空痕迹处理：{}", modjson, e);
            return new JSONObject(new LinkedHashMap<>());
        }
    }
}
