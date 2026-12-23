package org.farm2.perf.engine.grade;

import lombok.Data;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.EngineOutput;
import org.farm2.perf.engine.model.Scheme;
import org.farm2.perf.engine.model.Vote;
import org.farm2.perf.engine.model.grade.GradeEnvelope;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 定档输入（详设 §13 derive 入参升级——R02 审查：裸 rosterOutputs 不够算，
 * opt_value 的原始选项串在 Vote、事件在 EngineInput，故吃逐人三元组）。
 * 纯数据、零 IO：trygrade 装配器与 P5 正式落库喂同一形状。
 *
 * @author farm2-perf
 */
@Data
public class RosterGradeContext {
    private Scheme scheme;
    private GradeEnvelope envelope;
    private List<Member> members;

    @Data
    public static class Member {
        private EngineInput.Person person;
        /** 归一后有效票（__rawItems 装配用） */
        private List<Vote> votes;
        /** F7-S2 共评合成票（归一后，unitId=NONE；opt_value 的 __rawItems 与 votes 合并消费） */
        private List<Vote> sharedVotes;
        /** 标准化事件行（has_event/event_count 消费；scoreOnly 双跑时忽略） */
        private List<EngineInput.EventRow> events;
        /** 本人历史/引用参数值，与同次 EngineInput.paramValues 同源，禁止全场共享 */
        private Map<String, BigDecimal> paramValues;
        private EngineOutput output;
    }
}
