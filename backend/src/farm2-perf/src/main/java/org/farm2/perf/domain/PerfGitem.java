package org.farm2.perf.domain;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 挂接指标（P2-F4）：指标库指标挂进评价类叶组（环评组 GROUPTYPE=2 / 共评组 4）形成的指标项。
 * 对应表 perf_gitem；PROJECTID 按 GROUPID 查组冗余回填（P2-28，/design 按项目全量、删项目级联）。
 * 行级 INSERT/UPDATE/DELETE（非指标那样的删旧插新）：行 ID 是 P4 perf_score 锚点，必须稳定。
 *
 * @author farm2-perf
 */
@Data
public class PerfGitem {
    private String id;
    private String ctime;
    private String etime;
    private String cuserkey;
    private String euserkey;
    private String state;
    private String note;
    /** 所属项目（按 GROUPID 查组冗余回填，P2-28） */
    private String projectid;
    /** 所属评价类叶组（挂接只挂环评组 2 / 共评组 4） */
    private String groupid;
    /** 指标 ID（仅可挂 STATE=1 指标；指标删除反查本表） */
    private String indid;
    /** 组内指标权重（%），NULL 按 0 并出 warning */
    private BigDecimal weight;
    /** 动态加行：1允许、0不允许 */
    private String dynamicadd;
    /** 动态行聚合：sum/avg/max/min（小写）；expr: 模板随 F5 开放（本批拒收，P2-23）；DYNAMICADD=0 强制空、=1 必填 */
    private String aggrfunc;
    /** 三级目标值 {valuekey:{base,target,stretch}}，仅数字型值，精度≤该值 SCALE（§5.3） */
    private String targetjson;
    /** 选项档分覆盖 {valuekey:{opt_value:{score,bars}}}（§5.4，F4b 开放配置） */
    private String mapjson;
    /** 跨级加减分规则开关：1带规则、0无（2026-10-29 由"否决权"泛化改名） */
    private String veto;
    /** 跨级加减分规则（§5.5：选项档/数值范围触发+祖先链作用域+正负值）；VETO=1 必填 */
    private String vetojson;
    /** R13 挂接级得分公式覆盖（P3-F2）：非空=本挂接专用 SCOREFORMULA，空=用指标库公式；列 SCOREFORMULA */
    private String scoreformula;
    /** 指标定义快照，P2 恒 NULL，唯一写入点=P4 周期启动 */
    private String snapjson;
    /** 位次（作用域=GROUPID 同组内） */
    private Integer sortcode;
}
