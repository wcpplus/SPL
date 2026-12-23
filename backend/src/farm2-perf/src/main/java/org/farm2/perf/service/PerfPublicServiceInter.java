package org.farm2.perf.service;

import org.farm2.perf.dto.publicity.PerfPublicPageView;
import org.farm2.perf.dto.publicity.PerfPublicSaveResult;
import org.farm2.perf.dto.publicity.PerfPublicSearchQuery;
import org.farm2.perf.dto.publicity.PerfPublicStartView;

import java.util.List;
import java.util.Map;

/**
 * P5 对外公示与本人反馈域。
 * R2a 开放开始公示与双期限冻结；R2b 开放名单全量保存与对外查询；
 * 「绩效公示」独立菜单使用跨周期六字段分页查询，不再先选周期；
 * 管理端候选筛选工作台已并入 PerfCalibrationServiceInter.sheets（考核结果页签）。
 * 本人结果 /api/perfresult/mine 在 PerfResultServiceInter。
 */
public interface PerfPublicServiceInter {

    /**
     * 完成校准后开始公示：周期行锁内校验状态与完整性，从本场 CONFJSON 读冻结天数，
     * 推算并冻结 PUBLISHBEGIN/PUBLISHEND/APPEALEND，周期 5→6、普通考核表批量 5→6。
     * 任一前置不满足或并发 CAS 返 0 均整笔回滚。
     */
    PerfPublicStartView start(String cycleId);

    /**
     * 全量保存公示名单（请求体只含 sheetId）。周期行锁内重查状态与 PUBLISHEND：
     * 5 可预选；6 且 now≤PUBLISHEND 可增删；截止后、7、8 全拒绝。差集物理删除+批量插入，
     * 逐行审计；空名单合法；零变更不写库不审计。
     */
    PerfPublicSaveResult save(String cycleId, List<String> sheetIds);

    /**
     * 「绩效公示」独立菜单跨周期查询：只返回 CSTATE∈(6,7) 且当前登录人属于对应周期花名册的
     * 已入选名单。默认按公示开始时刻倒序，支持周期、姓名、机构子树、公示日期与等次筛选。
     */
    PerfPublicPageView search(PerfPublicSearchQuery query);

    /**
     * 门户 E2：给定周期集合内各周期的公示名单人数（cycleId→人数）。
     * 仅统计公示中（CSTATE=6）且非归档周期；cycleIds 为空返空 Map，无名单周期由调用方按 0 处理。
     */
    Map<String, Integer> publicCountsByCycles(List<String> cycleIds);
}
