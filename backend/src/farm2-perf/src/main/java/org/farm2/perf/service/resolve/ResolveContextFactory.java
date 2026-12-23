package org.farm2.perf.service.resolve;

import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dao.PerfRaterListMapper;
import org.farm2.perf.domain.PerfRaterList;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 解析上下文装配工厂（F2b-2 抽出）：开窗执行（PerfCycleServiceImpl.openWindow）
 * 与开窗后对账（PerfEtaskReconcileService）共用同一套名单/HR 快照装载口径，
 * 杜绝两处 SQL 与全员档判定漂移。本组件纯只读，符合 service/resolve 包契约。
 *
 * @author farm2-perf
 */
@Component
public class ResolveContextFactory {

    private final PerfRaterListMapper perfRaterListMapper;
    private final HrEmpStatusClassifier hrStatusClassifier;

    public ResolveContextFactory(PerfRaterListMapper perfRaterListMapper,
                                 HrEmpStatusClassifier hrStatusClassifier) {
        this.perfRaterListMapper = perfRaterListMapper;
        this.hrStatusClassifier = hrStatusClassifier;
    }

    /**
     * 按周期装载解析上下文：6 型候选(1)/选中(2)名单（回避 3 已在 SQL 排除）按
     * 考核表|360组 分组，HR 全员分类快照一次加载，360 组冻结配置转 Map。
     */
    public ResolveContext create(String cycleId, ConfSnapshot snapshot) {
        Map<String, List<PerfRaterList>> selected = new LinkedHashMap<>();
        for (PerfRaterList r : perfRaterListMapper.listSelectedByCycle(cycleId)) {
            selected.computeIfAbsent(
                            ResolveContext.raterKey(r.getSheetid(), r.getRatergroupid()),
                            k -> new ArrayList<>())
                    .add(r);
        }
        HrEmpStatusClassifier.Snapshot hrSnapshot = hrStatusClassifier.load();
        Map<String, ConfSnapshot.RaterGroup> raterGroupCfg = new LinkedHashMap<>();
        if (snapshot.getRaterGroups() != null) {
            for (ConfSnapshot.RaterGroup rg : snapshot.getRaterGroups()) {
                raterGroupCfg.put(rg.getId(), rg);
            }
        }
        return new ResolveContext(cycleId, hrSnapshot, selected, raterGroupCfg);
    }

    /** HR 全员分类快照（详情合规聚合的停用标记复用同一加载口径） */
    public HrEmpStatusClassifier.Snapshot loadHrSnapshot() {
        return hrStatusClassifier.load();
    }
}
