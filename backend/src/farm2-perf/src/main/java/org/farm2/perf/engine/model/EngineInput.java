package org.farm2.perf.engine.model;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 一个被考核人的一次算分输入（P3 §2.1）。
 * 引擎唯一原始录入来源=票内 VALUESJSON（数字=BigDecimal、选项=opt_value 字符串）；
 * perf_score.SCORE 是引擎③的回写产出，禁止反向作为输入。
 *
 * @author farm2-perf
 */
@Data
public class EngineInput {

    private Scheme scheme;
    private Person person;

    /** 数值引用参数：key→值；缺键=null（按 ParamDef.missingpolicy=zero/block 处置） */
    private Map<String, BigDecimal> paramValues;

    /** 已提交有效票（TSTATE=2 语义；残票由 TicketNormalizer 在装配期丢弃进 droppedTickets） */
    private List<Vote> votes;
    /**
     * F7-S2 共评组合成票（原始形态，每个 4 型组一张，unitId=NONE/raterKey=SHARED）。
     * 引擎内由 SharedTicketNormalizer 规范化；正式侧读 perf_shared_score、试算侧读 DATAJSON.sharedTickets，
     * 装配点负责喂数，引擎不解读 NONE/SHARED 标识本身。
     */
    private List<RawTicket> sharedTickets;
    /**
     * F7-S2 共评有效宇宙：groupId → (gitemId → 可写 valuekey 集)。
     * 装配期合并本组各通道（评价人单元）RATABLEJSON：gitemId 键缺失=全值可评、空集=全通道不可写（不评）。
     * null=该组无任何通道配置=全值可评。N20 完整性闸据此排除"所有通道均不可写"的槽。
     */
    private Map<String, Map<String, Set<String>>> sharedUniverse;
    /** 装配期丢弃的残票/无票单元（诊断/warnings） */
    private List<DroppedTicket> droppedTickets;
    /** 标准化事件行（has_event 等条件函数消费；F4 起引擎使用） */
    private List<EventRow> events;
    /** R47：true=产出逐节点算分留痕（试算开；正式批算关，零构串成本） */
    private boolean traceEnabled;

    @Data
    public static class Person {
        private String objkey;
        private String orgid;
        private String postid;
        /** EXEMPTTYPE：非 0/非空=特殊处理态（照常算分供查看，不进定档候选） */
        private String exempttype;
        private boolean resigned;
        /** 负荷系数（{sheet.coef}，默认 1.0） */
        private BigDecimal coef;
    }

    @Data
    public static class DroppedTicket {
        private String unitId;
        private String reason;
    }

    @Data
    public static class EventRow {
        private String type;
        private String key;
        /** 事件等级（可空） */
        private Integer level;
        /** yyyyMMdd（时窗过滤由装配器/P4 负责） */
        private String date;
    }
}
