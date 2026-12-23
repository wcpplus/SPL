package org.farm2.perf.analysis.dto;

import lombok.Data;

import java.math.BigDecimal;

/** 个人结果层白名单，不含指标、评价人、意见、完整结果 JSON 或算分留痕。 */
@Data
public class PerfAnalysisPerson {
    private String sheetId;
    private String name;
    private String orgId;
    private String orgName;
    private String postId;
    private String postName;
    private BigDecimal totalScore;
    private String grade;
    private String gradeName;
    private boolean special;
    private Integer rankNo;
    private Integer rosterSize;
    private String segmentKey;
    private String segmentName;

    // 仅 CALIBRATION 钻取返回的三段结果路径；分布钻取均为 null。
    private ResultPoint baseline;
    private ResultPoint afterCalibration;
    private ResultPoint finalResult;
    private Integer calibrationImpactType;
    private Integer appealImpactType;
    private String adjustmentDirection;

    /** 白名单结果点，不含完整证据、指标、评价人或申诉正文。 */
    @Data
    public static class ResultPoint {
        private BigDecimal totalScore;
        private String grade;
        private String gradeName;
        private Integer rankNo;
        private Integer rosterSize;
        private String segmentKey;
        private String segmentName;
    }
}
