package org.farm2.perf.dto.result;

import lombok.Data;
import org.farm2.perf.dto.cycle.PerfSheetResultSnapshot;
import org.farm2.perf.engine.model.Scheme;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本人考核结果白名单视图（GET /api/perfresult/mine，详设 §6.1/§12.5）。
 *
 * <p>组装口径与校准「结果依据」同源（同一正式计算器、同一匿名脱敏规则），但不返回
 * PerfSheet 实体、校准版本列表与校准原因；input 只取本人键，Scheme 副本已剥除引用项目
 * 他人成绩（resolvedScores）。字段集合被单测按键集合钉死，扩列必须同步测试与 OpenAPI。
 *
 * @author farm2-perf
 */
@Data
public class PerfMineResultView {

    /*--------------------------------- 周期区 ---------------------------------*/

    private String cycleId;
    private String cycleName;
    /** 周期态：仅 6 公示中 / 7 已发布可达本视图 */
    private String cstate;
    /** 考核期间起止 yyyyMMdd（他人结果通道无历史序列时，方案信息盒仍可展示期间） */
    private String beginDate;
    private String endDate;
    /** 公示截止时刻 yyyyMMddHHmmss */
    private String publishEnd;
    /** 新申诉受理截止时刻 yyyyMMddHHmmss（R3 申诉功能消费） */
    private String appealEnd;

    /*--------------------------------- 本人考核表白名单投影 ---------------------------------*/

    private String sheetId;
    private String objname;
    private String orgname;
    /** 考核表表态（6 公示中/7 已发布/9 特殊处理等） */
    private String sstate;
    /** 特殊处理类型码（0 正常）；原因文案由前端按 PERF_EXEMPT_TYPE 字典翻译 */
    private String exempttype;
    /** 是否入选对外公示名单（不入选不影响本人查看结果与申诉） */
    private boolean inPublicList;

    /*--------------------------------- 结果区 ---------------------------------*/

    /** 不定档项目=true，等次列展示“不定档” */
    private boolean noGrade;
    private BigDecimal totalscore;
    /** 最终等次原始 key；不定档/特殊处理/未出分为 null */
    private String grade;
    /** 最终等次展示名（不定档项目恒为“不定档”，未知 key 回落原值） */
    private String gradeName;
    /** 分布段内排名（同分并列） */
    private Long rankNo;
    /** 分布段参评人数（排名分母） */
    private Integer rosterSize;
    /** 基线冻结的离职事实（调岗/离职不重算本场） */
    private boolean resigned;
    /** NORMAL_REQUIRED/EXEMPT/RESIGNED */
    private String expectedReason;
    /** 全场结果版本 */
    private Integer resultRev;
    /** 当前结果是否由申诉办结重算而来（锚点版本 SOURCE=2），前端展示"因申诉处理重算"来源标签 */
    private boolean appealAdjusted;
    /** 申诉办结版本产生时刻 yyyyMMddHHmmss（appealAdjusted=true 时有值） */
    private String appealAdjustedTime;

    /*--------------------------------- 依据区（与校准结果依据同源） ---------------------------------*/

    /** 公开版方案副本（引用项目他人成绩已剥除） */
    private Scheme scheme;
    /** 仅本人的人工输入与外部参数快照（不取全场 inputs Map） */
    private Map<String, Object> input = new LinkedHashMap<>();
    /** 当前结果快照（含 EngineOutput 算分依据与定档时间线，匿名票 raterKey 已置空） */
    private PerfSheetResultSnapshot result;
    private List<ScoreRow> scoreRows = new ArrayList<>();
    private List<SharedRow> sharedRows = new ArrayList<>();
    private List<DynRow> dynRows = new ArrayList<>();
    /** 附件元数据（score/shared 两键，口径同校准视图） */
    private Map<String, Object> fileMetas = new LinkedHashMap<>();

    /** 环评票行（匿名单元 raterKey=null，仅给不透明 channelKey 与稳定匿名编号） */
    @Data
    public static class ScoreRow {
        private String id;
        private String groupId;
        private String unitId;
        private String unitName;
        private String channelKey;
        private String raterKey;
        private String indkey;
        private String dynId;
        private String etime;
        private boolean readOnly;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    /** 共填组共享行 */
    @Data
    public static class SharedRow {
        private String id;
        private String groupId;
        private String indkey;
        private String dynId;
        private String etime;
        private String modjson;
        private boolean readOnly;
        private Map<String, Object> values = new LinkedHashMap<>();
    }

    /** 动态指标行 */
    @Data
    public static class DynRow {
        private String id;
        private String groupId;
        private String indkey;
        private String etime;
        private Integer sortcode;
        private String rowstate;
        private String rowKind;
        private Map<String, Object> values = new LinkedHashMap<>();
    }
}
