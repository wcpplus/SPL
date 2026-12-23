package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;

/**
 * 匿名脱敏公共件（F3-2a M2，核销 F3-1 M6 匿名动态行 raterkey 漏面挂账）：
 * 统一三个读面的匿名口径，收口原 CycleRuntimeDataProvider/PerfEtaskReconcileService
 * 两份私有实现。
 *
 * <p>口径：etask.ANONYMOUS=1 匿名、0 实名；系统票 RATERKEY=NONE 是引擎投影身份而非真人，
 * 任何情况下不脱敏。匿名出库纪律：属主键置 null（前端不持有身份），展示面统一显"匿名评价人"。
 *
 * @author farm2-perf
 */
public final class PerfAnonymizer {

    /** 系统票/无真人评价人占位（与仓内各 SYSTEM_RATER 常量同值） */
    public static final String SYSTEM_RATER = "NONE";

    /** 匿名评价人统一展示名 */
    public static final String ANONYMOUS_LABEL = "匿名评价人";

    private PerfAnonymizer() {
    }

    /**
     * 属主键出库：匿名真人票 → null（DTO 不吐身份）；系统票 NONE 保留；实名原样返回。
     *
     * @param raterKey      票/动态行属主 loginname
     * @param anonymousFlag 任务匿名标记 1匿名/0实名
     */
    public static String raterKeyOrNull(String raterKey, String anonymousFlag) {
        if (SYSTEM_RATER.equals(raterKey)) {
            return SYSTEM_RATER;
        }
        return "1".equals(anonymousFlag) ? null : raterKey;
    }

    /**
     * 展示名出库：匿名 → "匿名评价人"；实名 → 姓名兜底 loginname。
     *
     * @param raterName     评价人姓名冗余（可空）
     * @param raterKey      评价人 loginname
     * @param anonymousFlag 单元/任务匿名标记 1匿名/0实名
     */
    public static String displayName(String raterName, String raterKey, String anonymousFlag) {
        if ("1".equals(anonymousFlag)) {
            return ANONYMOUS_LABEL;
        }
        return StringUtils.defaultIfBlank(raterName, raterKey);
    }
}
