package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.dao.PerfEtaskMapper;
import org.farm2.perf.domain.PerfEtask;
import org.farm2.perf.engine.model.Scheme;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 填写顺序护栏（D-26，P4-详设 §7.2/§20.7）。
 *
 * <p>判据：单元配了回显源（SHOWUNITS）时，源单元不得存在真人待评任务
 * （RATERKEY≠NONE 且 TSTATE=1）；跳过占位（TSTATE=3）/关闭（4）/已交（2）均算终结。
 * 与 F2c 窗口前置软提醒区分：本护栏作用于评分面 draft/submit 服务端硬校。
 *
 * <p>旁路：任务 FORCEFLAG=1（管理员强制放行，按任务一次性）直接就绪；无回显单元恒就绪（360 并行）。
 *
 * @author farm2-perf
 */
@Component
public class PrereqGuard {

    private final PerfEtaskMapper etaskMapper;

    public PrereqGuard(PerfEtaskMapper etaskMapper) {
        this.etaskMapper = etaskMapper;
    }

    /** 护栏检查结果 */
    public record Result(boolean ready, List<String> blockingUnitNames) {
    }

    /**
     * @param etask  当前任务（FORCEFLAG/SHEETID）
     * @param scheme 周期快照 Scheme（取当前单元 SHOWUNITS 与单元名）
     */
    public Result check(PerfEtask etask, Scheme scheme) {
        //管理员强制放行（一次性，提交成功后由提交逻辑清 FORCEFLAG）
        if ("1".equals(etask.getForceflag())) {
            return new Result(true, List.of());
        }
        Scheme.Unit current = findUnit(scheme, etask.getUnitid());
        if (current == null || current.getShowUnits() == null || current.getShowUnits().isEmpty()) {
            return new Result(true, List.of());
        }
        //SHOWUNITS 存 UNITKEY，Mapper 按 UNITID 查，先做 key→id 映射
        Map<String, Scheme.Unit> byKey = new LinkedHashMap<>();
        if (scheme.getUnits() != null) {
            for (Scheme.Unit u : scheme.getUnits()) {
                byKey.put(u.getUnitkey(), u);
            }
        }
        List<String> sourceIds = new ArrayList<>();
        List<String> sourceNames = new ArrayList<>();
        for (String unitKey : current.getShowUnits()) {
            Scheme.Unit src = byKey.get(unitKey);
            if (src != null) {
                sourceIds.add(src.getId());
                sourceNames.add(src.getName());
            }
        }
        if (sourceIds.isEmpty()) {
            return new Result(true, List.of());
        }
        List<String> blockingIds = etaskMapper.listBlockingPrereqUnits(etask.getSheetid(), sourceIds);
        if (blockingIds.isEmpty()) {
            return new Result(true, List.of());
        }
        //未就绪单元名（按 id 反查名称）
        List<String> blockingNames = new ArrayList<>();
        for (Scheme.Unit u : scheme.getUnits()) {
            if (blockingIds.contains(u.getId()) && StringUtils.isNotBlank(u.getName())) {
                blockingNames.add(u.getName());
            }
        }
        return new Result(false, blockingNames);
    }

    private Scheme.Unit findUnit(Scheme scheme, String unitId) {
        if (scheme.getUnits() == null) {
            return null;
        }
        return scheme.getUnits().stream().filter(u -> unitId.equals(u.getId())).findFirst().orElse(null);
    }
}
