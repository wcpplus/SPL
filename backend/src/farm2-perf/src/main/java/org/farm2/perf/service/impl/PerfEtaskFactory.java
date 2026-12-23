package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfScopeMapper;
import org.farm2.perf.domain.NameRow;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.domain.PerfSheet;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 评价任务装配工厂（F2b-2 抽出）：开窗物化与开窗后对账共用同一份
 * 实体字段清单（ANONYMOUS/WARNED/NONE 占位文案），杜绝两处装配漂移。
 * 仅负责构造与姓名装配，ID/骨架/emoji/分批落库仍归 {@link PerfRuntimeWriter}。
 *
 * @author farm2-perf
 */
@Component
public class PerfEtaskFactory {

    /** FAILSAFE=1 跳过占位的评价人键（uk 入键，同单元只许一行） */
    public static final String NONE_RATER = "NONE";
    /** 占位行固定评价人姓名 */
    public static final String NONE_RATER_NAME = "跳过（无评价人）";

    private static final int BATCH = 500;

    private final PerfScopeMapper perfScopeMapper;

    public PerfEtaskFactory(PerfScopeMapper perfScopeMapper) {
        this.perfScopeMapper = perfScopeMapper;
    }

    /** 真人评价任务（TSTATE=1 待评价） */
    public PerfEtask buildTask(String cycleId, PerfSheet sheet, Scheme.Unit unit, String raterKey) {
        return build(cycleId, sheet, unit, raterKey, "1");
    }

    /** FAILSAFE=1 跳过占位任务（RATERKEY=NONE，TSTATE=3 供引擎重归一化） */
    public PerfEtask buildPlaceholder(String cycleId, PerfSheet sheet, Scheme.Unit unit) {
        return build(cycleId, sheet, unit, NONE_RATER, "3");
    }

    private PerfEtask build(String cycleId, PerfSheet sheet, Scheme.Unit unit,
                            String raterKey, String tstate) {
        PerfEtask t = new PerfEtask();
        t.setState("1");
        t.setCycleid(cycleId);
        t.setSheetid(sheet.getId());
        t.setGroupid(unit.getGroupId());
        t.setUnitid(unit.getId());
        t.setRaterkey(raterKey);
        t.setAnonymous("1".equals(unit.getAnonymous()) ? "1" : "0");
        t.setTstate(tstate);
        t.setWarned("0");
        return t;
    }

    /**
     * 评价人姓名批量装配（500/批，与启动画像同通道）：占位行固定文案，
     * 缺失姓名落登录名。原地填充并返回同一列表。
     */
    public List<PerfEtask> fillNames(List<PerfEtask> tasks) {
        Set<String> nameKeys = new java.util.LinkedHashSet<>();
        for (PerfEtask t : tasks) {
            if (!NONE_RATER.equals(t.getRaterkey())) {
                nameKeys.add(t.getRaterkey());
            }
        }
        Map<String, String> nameMap = loadNameMap(nameKeys);
        for (PerfEtask t : tasks) {
            t.setRatername(NONE_RATER.equals(t.getRaterkey())
                    ? NONE_RATER_NAME : nameMap.getOrDefault(t.getRaterkey(), t.getRaterkey()));
        }
        return tasks;
    }

    /** 评价人姓名批量装载（500/批） */
    public Map<String, String> loadNameMap(Set<String> keys) {
        Map<String, String> map = new LinkedHashMap<>();
        if (keys == null || keys.isEmpty()) {
            return map;
        }
        List<String> all = new ArrayList<>(keys);
        for (int from = 0; from < all.size(); from += BATCH) {
            for (NameRow row : perfScopeMapper.findNameRows(
                    all.subList(from, Math.min(from + BATCH, all.size())))) {
                map.put(row.getUserkey(), row.getName());
            }
        }
        return map;
    }
}
