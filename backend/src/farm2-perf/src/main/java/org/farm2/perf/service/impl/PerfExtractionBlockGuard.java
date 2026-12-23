package org.farm2.perf.service.impl;

import org.farm2.perf.constant.PerfMissingPolicyEnum;
import org.farm2.perf.dao.PerfResolveFailMapper;
import org.farm2.perf.dao.PerfScoreMapper;
import org.farm2.perf.dao.PerfSheetMapper;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.dto.extract.PerfExtractConfig;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** P5 评价收口专用：只统计 missing=block 的缺采，skip/defval 不误报。 */
@Component
public class PerfExtractionBlockGuard {
    private final PerfScoreMapper scoreMapper;
    private final PerfSheetMapper sheetMapper;
    private final PerfResolveFailMapper resolveFailMapper;

    public PerfExtractionBlockGuard(PerfScoreMapper scoreMapper, PerfSheetMapper sheetMapper,
                                    PerfResolveFailMapper resolveFailMapper) {
        this.scoreMapper = scoreMapper;
        this.sheetMapper = sheetMapper;
        this.resolveFailMapper = resolveFailMapper;
    }

    public List<String> findBlockers(ConfSnapshot snapshot, String cycleId) {
        Map<String, Scheme.Gitem> gitems = new java.util.LinkedHashMap<>();
        for (Scheme.Gitem item : snapshot.getGitems() == null ? List.<Scheme.Gitem>of() : snapshot.getGitems()) {
            gitems.put(item.getId(), item);
        }
        List<PerfScore> tickets = scoreMapper.listSystemTicketsByCycle(cycleId);
        List<PerfSheet> sheets = sheetMapper.listByCycle(cycleId);
        Set<String> skippedSheetUnits = new HashSet<>();
        for (Map<String, Object> row : resolveFailMapper.listExtractSkipSheetKeys(cycleId)) {
            skippedSheetUnits.add(row.get("SID") + "|" + row.get("UID"));
        }
        List<String> blockers = new ArrayList<>();
        for (Scheme.Unit unit : snapshot.getUnits() == null ? List.<Scheme.Unit>of() : snapshot.getUnits()) {
            if (!"7".equals(unit.getEvaltype())) {
                continue;
            }
            PerfExtractConfig config = PerfEvalRefUtils.parseExtract(unit.getEvalref());
            Set<String> blockIndkeys = new java.util.LinkedHashSet<>();
            for (Map.Entry<String, Map<String, PerfExtractConfig.ValueConf>> entry : config.items().entrySet()) {
                boolean hasBlock = entry.getValue().values().stream()
                        .anyMatch(value -> value.missing() == PerfMissingPolicyEnum.BLOCK);
                Scheme.Gitem item = gitems.get(entry.getKey());
                if (hasBlock && item != null) {
                    blockIndkeys.add(item.getIndkey());
                }
            }
            if (blockIndkeys.isEmpty()) {
                continue;
            }
            for (PerfSheet sheet : sheets) {
                if (sheet.getSstate() == null || Integer.parseInt(sheet.getSstate()) < 3
                        || skippedSheetUnits.contains(sheet.getId() + "|" + unit.getId())) {
                    continue;
                }
                Set<String> actual = new HashSet<>();
                for (PerfScore ticket : tickets) {
                    if (sheet.getId().equals(ticket.getSheetid()) && unit.getId().equals(ticket.getUnitid())) {
                        actual.add(ticket.getIndkey());
                    }
                }
                for (String indkey : blockIndkeys) {
                    if (!actual.contains(indkey)) {
                        blockers.add(sheet.getObjname() + " / " + unit.getName() + " / " + indkey);
                    }
                }
            }
        }
        return blockers;
    }
}
