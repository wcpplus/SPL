package org.farm2.perf.dto.result;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 本人历次考核结果序列单点（GET /api/perfresult/history）。
 *
 * <p>供"我的考核结果"窗口折线图使用，只带画图与悬停所需最小字段；
 * 数据来自 PERF_SHEET 发布落库成绩（非实时重算），含已归档周期
 * （PERF_SHEET/PERF_CYCLE 主档在线保留）。保密闸与 {@code /mine} 同尺：
 * 仅 CSTATE=6/7 周期、OBJKEY=当前登录人的考核表可入库。
 *
 * @author farm2-perf
 */
@Data
public class PerfMineHistoryPoint {

    private String cycleId;
    private String cycleName;
    /** 周期态：6 公示中 / 7 已发布 */
    private String cstate;
    /** 周期是否已归档（归档点在图上做标记，数据仍完整可读） */
    private boolean archived;
    /** 考核期间起止 yyyyMMdd */
    private String beginDate;
    private String endDate;
    private String sheetId;
    /** 综合总分（发布落库值；序列只含非空行） */
    private BigDecimal totalscore;
    /** 最终等次原始 key；不定档/未出分为 null */
    private String grade;
    /** 最终等次展示名（按周期冻结快照翻译；快照损坏时回落原始 key） */
    private String gradeName;
    /** 分布段内排名（同分并列），无排名为 null */
    private Long rankNo;
    /** 特殊处理考核表（EXEMPTTYPE 非 0），前端可加标记 */
    private boolean special;
}
