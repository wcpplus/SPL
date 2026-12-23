package org.farm2.perf.utils;

/**
 * 方案包校验发现的一条阻断问题：稳定机器码 + 原中文文案。
 * <p>
 * 不可值对象，构造后只读。机器码面向调用方自动处理（见 {@link PerfPackageErrorCode}
 * 的稳定性纪律），中文消息面向人并携带具体业务键（grpkey/indkey/unitkey 等）。
 *
 * @param code    稳定机器码，不允许 null
 * @param message 中文文案，与历史 errors 字符串逐字一致，不允许 null
 * @author farm2-perf
 */
public record PerfPackageIssue(PerfPackageErrorCode code, String message) {

    public PerfPackageIssue {
        if (code == null) {
            throw new IllegalArgumentException("issue code 不能为空");
        }
        if (message == null) {
            throw new IllegalArgumentException("issue message 不能为空");
        }
    }

    /** 便捷工厂 */
    public static PerfPackageIssue of(PerfPackageErrorCode code, String message) {
        return new PerfPackageIssue(code, message);
    }

    /** 日志/异常场景退化为纯中文文案 */
    @Override
    public String toString() {
        return message;
    }
}
