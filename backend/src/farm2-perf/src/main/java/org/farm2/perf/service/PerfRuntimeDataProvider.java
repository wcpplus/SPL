package org.farm2.perf.service;

import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.RawTicket;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 运行期数据供给接口（P3 §2.1 装配复用件，F6a 落地）：一次算分所需的全部"人侧"数据。
 * 实现：测试侧=TdataRuntimeDataProvider（读 perf_tdata/perf_tdata_group，F6a）；
 * 正式侧=P4 CONFJSON/etask 解析实现。黄金值 builder 为第三消费方。
 * 装配器=PerfTryCalcServiceImpl（SchemeSnapshotLoader+TicketNormalizer+本接口），
 * 每次运算即预演一次真实装载。
 *
 * @author farm2-perf
 */
public interface PerfRuntimeDataProvider {

    /** 花名册：直接返 Person 形状（objkey=归组键；events 由本接口供齐） */
    List<EngineInput.Person> roster();

    /** 某被评人的全部原始票（RawTicket+objkey 存储视角→本方法剥离 objkey） */
    List<RawTicket> votesOf(String objkey);

    /**
     * F7-S2 某被评人的共评合成票（每个 4 型组一张，unitId=NONE/raterKey=SHARED）。
     * 正式侧读 perf_shared_score 当前值，试算侧读 DATAJSON.sharedTickets；无共评组/无数据返空列表（禁止 null）。
     */
    List<RawTicket> sharedVotesOf(String objkey);

    /** 某被评人的事件行（has_event/event_count 条件消费；F4 起引擎使用） */
    List<EngineInput.EventRow> eventsOf(String objkey);

    /** 某被评人的引用参数值（项目级命名空间；缺键=null 由 paramDefs.missingpolicy 处置） */
    Map<String, BigDecimal> paramValues(String objkey);

    /** 某被评人的引用分行得分：prokey→实例根组总分列表（数组序=实例时序；空列表=实例缺失模拟） */
    Map<String, List<BigDecimal>> refScoresOf(String objkey);

    /** 废弃单元（FAILSAFE 物化期判定；由 SchemeSnapshotLoader 物化进 Scheme.Unit.skipped） */
    Set<String> skippedUnitIds();
}
