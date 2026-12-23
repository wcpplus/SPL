package org.farm2.perf.constant;

import java.util.Arrays;

/**
 * 取数空值三策（F6-4，EVALREF v3 值级 missing 字段）。
 * 周期内零行/机构上溯无数据时如何处置该计分值。
 *
 * @author farm2-perf
 */
public enum PerfMissingPolicyEnum {

    /** 拦住（默认）：整票不写，看板标缺采，补推后下轮异步刷新自动出分 */
    BLOCK("block"),
    /** 给默认值：写默认值票，SRCIDS 为空；defval 按值类型同型校验 */
    DEFVAL("defval"),
    /** 跳过：自动登记 resolve_fail（FAILTYPE=7 终态），该单元进 skipped，权重重分摊 */
    SKIP("skip");

    /** 未配置时的默认策略 */
    public static final PerfMissingPolicyEnum DEFAULT = BLOCK;

    private final String code;

    PerfMissingPolicyEnum(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /** 空白按默认 BLOCK；非法词抛异常 */
    public static PerfMissingPolicyEnum ofCode(String code) {
        if (code == null || code.isBlank()) {
            return DEFAULT;
        }
        return Arrays.stream(values())
                .filter(e -> e.code.equals(code.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "空值处理策略非法（block/defval/skip）:" + code));
    }
}
