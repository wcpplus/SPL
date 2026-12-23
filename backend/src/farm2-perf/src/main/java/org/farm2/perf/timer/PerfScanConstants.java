package org.farm2.perf.timer;

/**
 * F5 扫描器常量（独立常量类；domain 禁放 public 常量——SuperDao 反射会把静态常量当表列）。
 *
 * @author farm2-perf
 */
public final class PerfScanConstants {

    private PerfScanConstants() {
    }

    /** 单轮每车道最大处理行数（与 flow 扫描器批 50 同口径，单行异常隔离，本行下轮再捞） */
    public static final int SCAN_BATCH = 50;

    /** 扫描器合成身份登录名（与 flow 三扫描器统一；OPENBY/审计 operkey 落 SYSTEM） */
    public static final String SYSTEM_LOGIN = "SYSTEM";

    /** 扫描器合成身份显示名 */
    public static final String SYSTEM_NAME = "系统";

    /** 合成身份类型 9=接口/系统触发（FarmUserContext.type） */
    public static final String SYSTEM_TYPE = "9";

    /** 重算重试态：1待重试、2待人工（5 次耗尽） */
    public static final String RETRY_WAIT = "1";
    public static final String RETRY_MANUAL = "2";

    /** 自动重试上限：退避序列 1/2/4/8/16 分钟，第 5 次失败转待人工 */
    public static final int MAX_RETRY = 5;

    /** 错误摘要列宽（perf_recalc_retry.LASTERROR varchar512） */
    public static final int ERROR_MAX_LEN = 512;
}
