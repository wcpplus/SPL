package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfCycleWindowMapper;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.domain.PerfCycleWindow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.dto.etask.SchemeView;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评分窗方案定义装配器（F3-2a M2，D-39）：冻结快照 Scheme → 显式出库 DTO {@link SchemeView}。
 *
 * <p>纪律：①一切校验/宇宙/回显/锁行/匿名语义以冻结快照为准，与提交校验同源，禁止混 /design
 * 活表装配；②活表只补 tipHtml/inputtip/validlen 三类展示件（中期变更只影响展示不影响校验），
 * isrequired 不下发；③作用域限任务所在评价组，SHOWUNITS 只认同组前排；
 * ④回显 DTO 不下发 raterKey，匿名/实名同形（M6 漏面在动态行读面另行脱敏收口）。
 *
 * <p>查询纪律：活表两 IN 批量查、源票单查（{@link PerfScoreMapper#listSubmittedBySheet}
 * 自带 CTIME,ID 序）、窗口单查周期全量内存过滤、回显附件走 {@link PerfAttachmentService}
 * 一次批量反解（注册行 IN 查+文件强制读库），方案名复用 {@link PerfProjectDao#findBriefByIds}
 * 现成窄行查询（每窗一次主键 IN，无 N+1、无新 SQL）；无附件型值槽时与 files 零交互。
 *
 * @author farm2-perf
 */
@Component
public class SchemeViewAssembler {

    private final PerfIndicatorDao indicatorDao;
    private final PerfIvalueDao ivalueDao;
    private final PerfScoreMapper scoreMapper;
    private final PerfCycleWindowMapper windowMapper;
    private final PerfAttachmentService attachmentService;
    private final PerfProjectDao projectDao;

    public SchemeViewAssembler(PerfIndicatorDao indicatorDao, PerfIvalueDao ivalueDao,
                               PerfScoreMapper scoreMapper, PerfCycleWindowMapper windowMapper,
                               PerfAttachmentService attachmentService,
                               PerfProjectDao projectDao) {
        this.indicatorDao = indicatorDao;
        this.ivalueDao = ivalueDao;
        this.scoreMapper = scoreMapper;
        this.windowMapper = windowMapper;
        this.attachmentService = attachmentService;
        this.projectDao = projectDao;
    }

    /**
     * @param etask    当前任务（已过存在性/属主硬校）
     * @param scheme   周期冻结快照（CycleSchemeAssembler 产物，便捷索引已建）
     * @param universe SchemeSnapshotLoader.buildUniverse 产物（可评宇宙，null 安全按全可评处理）
     */
    public SchemeView assemble(PerfEtask etask, Scheme scheme,
                               Map<String, Map<String, Set<String>>> universe) {
        Scheme.Unit current = requireCurrentUnit(scheme, etask.getUnitid());

        SchemeView view = new SchemeView();
        view.setEtaskId(etask.getId());
        view.setCycleId(etask.getCycleid());
        view.setProjectName(resolveProjectName(scheme));
        view.setSheetId(etask.getSheetid());
        view.setGroupId(etask.getGroupid());
        view.setUnitId(etask.getUnitid());
        view.setUnitName(current.getName());
        view.setAnonymous(etask.getAnonymous());
        view.setUnit(buildUnitConf(current,
                universe == null ? Map.of() : universe.getOrDefault(etask.getUnitid(), Map.of())));
        view.setGitems(buildGitems(scheme, etask.getGroupid()));
        view.setEchoUnits(buildEchoUnits(etask, scheme, current));
        return view;
    }

    /**
     * 方案名富化：快照 projectId 经窄行查询翻译（与门户待办/知情卡同 DAO 同口径）。
     * 快照缺项目 ID 直接短路免查；项目软删时 findBriefByIds 只取 STATE=1 自然落空，出库 null。
     */
    private String resolveProjectName(Scheme scheme) {
        String projectId = scheme.getProjectId();
        if (StringUtils.isBlank(projectId)) {
            return null;
        }
        return projectDao.findBriefByIds(List.of(projectId)).stream()
                .map(PerfProject::getName).findFirst().orElse(null);
    }

    /*--------------------------------- 当前单元配置 ---------------------------------*/

    private SchemeView.UnitConf buildUnitConf(Scheme.Unit current,
                                              Map<String, Set<String>> unitUniverse) {
        SchemeView.UnitConf conf = new SchemeView.UnitConf();
        conf.setEvaltype(current.getEvaltype());
        conf.setMinrater(current.getMinrater());
        conf.setShowRowLock(current.isShowRowLock());
        conf.setShowUnits(current.getShowUnits() == null ? List.of() : current.getShowUnits());
        conf.setShowValues(toStringListMap(current.getShowValues()));
        //三态：无 RATABLEJSON 时 unitUniverse 为空 Map → null 表达"全可评"；内层空数组保留=只看不填
        conf.setUniverse(unitUniverse.isEmpty() ? null : toStringListMap(unitUniverse));
        return conf;
    }

    private Map<String, List<String>> toStringListMap(Map<String, ? extends Set<String>> source) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (source == null) {
            return out;
        }
        for (Map.Entry<String, ? extends Set<String>> e : source.entrySet()) {
            out.put(e.getKey(), e.getValue() == null ? List.of() : new ArrayList<>(e.getValue()));
        }
        return out;
    }

    /*--------------------------------- 本组挂接指标 ---------------------------------*/

    private List<SchemeView.GitemView> buildGitems(Scheme scheme, String groupId) {
        List<Scheme.Gitem> gitems = scheme.getGitemsByGroup() == null
                ? List.of() : scheme.getGitemsByGroup().getOrDefault(groupId, List.of());
        if (gitems.isEmpty()) {
            return List.of();
        }
        List<Scheme.Gitem> ordered = new ArrayList<>(gitems);
        ordered.sort(Comparator.comparing(Scheme.Gitem::getSortcode,
                Comparator.nullsLast(Comparator.naturalOrder())));

        //活表两 IN 批量查（D-39 展示件），缺失不阻断装配
        List<String> indids = ordered.stream().map(Scheme.Gitem::getIndid)
                .filter(StringUtils::isNotBlank).distinct().toList();
        Map<String, PerfIndicator> indicatorMap = new LinkedHashMap<>();
        if (!indids.isEmpty()) {
            for (PerfIndicator ind : indicatorDao.findByIds(indids)) {
                indicatorMap.put(ind.getId(), ind);
            }
        }
        Map<String, PerfIvalue> ivalueMap = new LinkedHashMap<>();
        if (!indids.isEmpty()) {
            for (PerfIvalue v : ivalueDao.findByIndids(indids)) {
                ivalueMap.put(v.getIndid() + "|" + v.getValuekey(), v);
            }
        }

        List<SchemeView.GitemView> out = new ArrayList<>();
        for (Scheme.Gitem g : ordered) {
            SchemeView.GitemView gv = new SchemeView.GitemView();
            gv.setGitemId(g.getId());
            gv.setIndid(g.getIndid());
            gv.setIndkey(g.getIndkey());
            gv.setIndname(g.getIndname());
            PerfIndicator liveInd = indicatorMap.get(g.getIndid());
            gv.setTipHtml(liveInd == null ? null : liveInd.getContent());
            gv.setDynamicadd(g.getDynamicadd());
            gv.setSortcode(g.getSortcode());
            gv.setWeight(g.getWeight());
            gv.setValues(buildValues(g, ivalueMap));
            out.add(gv);
        }
        return out;
    }

    private List<SchemeView.ValueView> buildValues(Scheme.Gitem gitem,
                                                    Map<String, PerfIvalue> ivalueMap) {
        if (gitem.getValues() == null) {
            return List.of();
        }
        List<SchemeView.ValueView> out = new ArrayList<>();
        for (Scheme.ValueDef def : gitem.getValues()) {
            SchemeView.ValueView vv = new SchemeView.ValueView();
            //快照 9 字段（权威面）
            vv.setValuekey(def.getValuekey());
            vv.setName(def.getName());
            vv.setValuetype(def.getValuetype());
            vv.setAssist(def.isAssist());
            vv.setMinval(def.getMinval());
            vv.setMaxval(def.getMaxval());
            vv.setScale(def.getScale());
            vv.setUnit(def.getUnit());
            vv.setOptions(buildOptions(def.getOptions()));
            //活表补三展示件（D-39；isrequired 刻意不补；exnames 仅附件型有值，F3-3）
            PerfIvalue live = ivalueMap.get(gitem.getIndid() + "|" + def.getValuekey());
            if (live != null) {
                vv.setInputtip(live.getInputtip());
                vv.setValidlen(live.getValidlen());
                vv.setExnames(live.getExnames());
            }
            out.add(vv);
        }
        return out;
    }

    private List<SchemeView.OptionView> buildOptions(List<Scheme.OptionDef> options) {
        if (options == null) {
            return List.of();
        }
        List<SchemeView.OptionView> out = new ArrayList<>();
        for (Scheme.OptionDef o : options) {
            SchemeView.OptionView ov = new SchemeView.OptionView();
            ov.setLabel(o.getLabel());
            ov.setValue(o.getValue());
            ov.setScore(o.getScore());
            out.add(ov);
        }
        return out;
    }

    /*--------------------------------- 前排回显 ---------------------------------*/

    private List<SchemeView.EchoUnit> buildEchoUnits(PerfEtask etask, Scheme scheme,
                                                      Scheme.Unit current) {
        List<String> sourceKeys = current.getShowUnits();
        if (sourceKeys == null || sourceKeys.isEmpty()) {
            return List.of();
        }
        //unitkey → 单元（SHOWUNITS 存 UNITKEY；同 PrereqGuard 映射范式）
        Map<String, Scheme.Unit> unitByKey = new LinkedHashMap<>();
        if (scheme.getUnits() != null) {
            for (Scheme.Unit u : scheme.getUnits()) {
                unitByKey.put(u.getUnitkey(), u);
            }
        }
        //窗口态一次查周期全量，内存过滤
        Map<String, String> wstateByUnit = new LinkedHashMap<>();
        for (PerfCycleWindow w : windowMapper.listByCycle(etask.getCycleid())) {
            wstateByUnit.put(w.getUnitid(), w.getWstate());
        }
        //源票单查：该考核表全部已交票（SQL 固定 CTIME,ID 序），内存按源单元过滤
        List<PerfScore> allSubmitted = scoreMapper.listSubmittedBySheet(etask.getSheetid());
        Map<String, List<PerfScore>> rowsByUnit = new LinkedHashMap<>();
        for (String key : sourceKeys) {
            Scheme.Unit src = unitByKey.get(key);
            if (src != null) {
                rowsByUnit.put(src.getId(), new ArrayList<>());
            }
        }
        for (PerfScore row : allSubmitted) {
            List<PerfScore> bucket = rowsByUnit.get(row.getUnitid());
            if (bucket != null) {
                bucket.add(row);
            }
        }
        Map<String, Set<String>> showValues = current.getShowValues() == null
                ? Map.of() : current.getShowValues();
        //回显附件元数据一次批量反解（附件服务内部注册行 IN 查+文件强制读库，零 N+1、无新 SQL）；
        //短路三条件：无回显票行、快照无附件型值槽、当前单元 SHOWVALUES 白名单不含任何附件槽
        //（末条防"配了 SHOWUNITS 却没配回显字段"的退化配置白调一次 files）
        List<PerfScore> echoRows = rowsByUnit.values().stream().flatMap(List::stream).toList();
        Map<String, Map<String, List<AttachmentView>>> metasByRow = new LinkedHashMap<>();
        Set<String> fileValueKeys = attachmentService.collectFileValueKeys(scheme);
        boolean echoHasFileSlot = showValues.values().stream()
                .flatMap(Set::stream).anyMatch(fileValueKeys::contains);
        if (!echoRows.isEmpty() && echoHasFileSlot) {
            metasByRow = attachmentService.resolveRowMetas(echoRows, fileValueKeys);
        }
        //(groupId|indkey) → gitemId，孤儿挂接跳过（与 PerfEtaskServiceImpl.groupItems 同口径）
        Map<String, String> gitemIdMap = new LinkedHashMap<>();
        if (scheme.getGitems() != null) {
            for (Scheme.Gitem g : scheme.getGitems()) {
                gitemIdMap.put(g.getGroupId() + "|" + g.getIndkey(), g.getId());
            }
        }

        List<SchemeView.EchoUnit> out = new ArrayList<>();
        for (String key : sourceKeys) {
            Scheme.Unit src = unitByKey.get(key);
            if (src == null) {
                continue;
            }
            SchemeView.EchoUnit eu = new SchemeView.EchoUnit();
            eu.setUnitId(src.getId());
            eu.setUnitName(src.getName());
            //F6-5：7 型源=系统采集（RATERKEY=NONE 系统票随 listSubmittedBySheet 同口径取回），前端打标区分真人回显
            eu.setEvaltype(src.getEvaltype());
            eu.setWstate(wstateByUnit.get(src.getId()));
            eu.setTickets(buildEchoTickets(rowsByUnit.getOrDefault(src.getId(), List.of()),
                    gitemIdMap, showValues, metasByRow));
            out.add(eu);
        }
        return out;
    }

    /** 同单元多评价人多票：按 raterKey 内部分组（身份不外吐），保 CTIME,ID 首次出现序=引擎首票序 */
    private List<SchemeView.EchoTicket> buildEchoTickets(
            List<PerfScore> rows, Map<String, String> gitemIdMap,
            Map<String, Set<String>> showValues,
            Map<String, Map<String, List<AttachmentView>>> metasByRow) {
        Map<String, List<PerfScore>> rowsByRater = new LinkedHashMap<>();
        for (PerfScore row : rows) {
            rowsByRater.computeIfAbsent(StringUtils.defaultString(row.getRaterkey()), k -> new ArrayList<>())
                    .add(row);
        }
        List<SchemeView.EchoTicket> tickets = new ArrayList<>();
        for (List<PerfScore> ticketRows : rowsByRater.values()) {
            SchemeView.EchoTicket ticket = new SchemeView.EchoTicket();
            ticket.setItems(buildEchoItems(ticketRows, gitemIdMap, showValues, metasByRow));
            tickets.add(ticket);
        }
        return tickets;
    }

    private List<SchemeView.EchoItem> buildEchoItems(
            List<PerfScore> ticketRows, Map<String, String> gitemIdMap,
            Map<String, Set<String>> showValues,
            Map<String, Map<String, List<AttachmentView>>> metasByRow) {
        Map<String, SchemeView.EchoItem> byGitem = new LinkedHashMap<>();
        for (PerfScore score : ticketRows) {
            String gitemId = gitemIdMap.get(score.getGroupid() + "|" + score.getIndkey());
            if (gitemId == null) {
                continue;//快照挂接已删：与 Normalizer/groupItems 同口径跳过
            }
            Set<String> echoVkeys = showValues.getOrDefault(gitemId, Set.of());
            if (echoVkeys.isEmpty()) {
                continue;//当前单元未配置该挂接回显字段，与 Normalizer !echoVkeys.isEmpty() 同口径
            }
            SchemeView.EchoItem item = byGitem.computeIfAbsent(gitemId, k -> {
                SchemeView.EchoItem ei = new SchemeView.EchoItem();
                ei.setGitemId(k);
                ei.setIndkey(score.getIndkey());
                ei.setRows(new ArrayList<>());
                return ei;
            });
            Map<String, Object> raw = PerfScoreValues.parse(score.getValuesjson());
            Map<String, Object> kept = new LinkedHashMap<>();
            for (String vk : echoVkeys) {
                Object v = raw.get(vk);
                if (v != null) {
                    kept.put(vk, v);
                }
            }
            SchemeView.EchoRow er = new SchemeView.EchoRow();
            er.setDynId(StringUtils.defaultIfBlank(score.getDynid(), "NONE"));
            er.setValues(kept);
            //附件槽与 values 同守 SHOWVALUES 白名单：反解结果可能含不允许回显的附件槽，按 echoVkeys 二次剔除
            Map<String, List<AttachmentView>> rowMetas = metasByRow.get(score.getId());
            if (rowMetas != null) {
                Map<String, List<AttachmentView>> keptMetas = new LinkedHashMap<>();
                for (String vk : echoVkeys) {
                    List<AttachmentView> mv = rowMetas.get(vk);
                    if (mv != null && !mv.isEmpty()) {
                        keptMetas.put(vk, mv);
                    }
                }
                if (!keptMetas.isEmpty()) {
                    er.setFileMetas(keptMetas);
                }
            }
            item.getRows().add(er);
        }
        return new ArrayList<>(byGitem.values());
    }

    private Scheme.Unit requireCurrentUnit(Scheme scheme, String unitId) {
        if (scheme.getUnits() == null) {
            throw new RuntimeException("周期快照缺少评分单元，数据异常请联系管理员");
        }
        return scheme.getUnits().stream()
                .filter(u -> unitId.equals(u.getId()))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("评分单元不在周期快照内，数据异常请联系管理员"));
    }
}
