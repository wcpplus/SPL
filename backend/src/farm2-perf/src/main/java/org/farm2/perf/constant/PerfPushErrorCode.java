package org.farm2.perf.constant;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * F6-2 数据推送 14 错误码（F6-6 收口，两层建模，禁止串层）。
 *
 * <p>请求/批次级 {@link #requestLevel}=true（5 个）：整个请求失败，响应无 errors[]，
 * 由 HTTP 控制器在鉴权/频控/批次闸直接返回；逐行级（9 个）只允许出现在部分成功（code=2）
 * 响应的 errors[] 元素里，单行失败不连坐。{@link #DUPLICATE_LINE} 虽在批次内发现，
 * 语义是行级数据问题，归入行级。
 *
 * <p>枚举 {@link #name()} 即对外错误码字符串（稳定标识，契约 yaml 同名枚举），
 * {@link #getMessage()} 是面向调用方的中文文案，不得包含 token/IP/异常原文。
 *
 * @author farm2-perf
 */
public enum PerfPushErrorCode {

    /*--------------------------------- 请求/批次级（5） ---------------------------------*/

    /** 令牌缺失/失效或接口账号不存在（Bearer 鉴权失败） */
    AUTH_FAILED(true, "鉴权失败：令牌无效或接口账号不存在"),
    /** 来源 IP 不在该账号白名单 */
    IP_DENIED(true, "来源 IP 未授权"),
    /** 命中 perf_push 场景频控（默认 60 批/分，总开关默认关闭） */
    RATE_LIMITED(true, "推送频率超限，请稍后再试"),
    /** BATCHID 已存在但 BODYHASH 不一致（同号不同体） */
    BATCH_CONFLICT(true, "批次号已存在且请求体与首次推送不一致"),
    /** 单批 items 超过 500 行上限 */
    BATCH_LIMIT(true, "单批数据行数超过上限（500 行）"),

    /*--------------------------------- 逐行级（9） ---------------------------------*/

    /** 坐标（主体类型+INDKEY+VALUEKEY）定位不到启用注册行 */
    REGISTER_NOT_FOUND(false, "未找到匹配的启用数据注册行"),
    /** 注册行存在但 STATE=0 停用 */
    REGISTER_DISABLED(false, "数据注册行已停用，暂停接收"),
    /** 注册行 ALLOWEDUSERS 非空且当前账号不在白名单（仅 HTTP 入口校验） */
    ACCOUNT_NOT_ALLOWED(false, "当前接口账号无权向该注册行推送"),
    /** PUSHWINDOWDAYS 非空时，业务发生日距推送当天超出允许天数 */
    OCCURDATE_OUT_OF_WINDOW(false, "业务日期超出允许推送窗口"),
    /** 注册行值类型不在数字（3）/选项（11）白名单 */
    VALUE_TYPE_UNSUPPORTED(false, "不支持推送的值类型"),
    /** 数字值超出注册快照 MINVAL/MAXVAL 区间 */
    VALUE_OUT_OF_RANGE(false, "数值超出注册区间"),
    /** 小数位超出注册快照 SCALE */
    VALUE_SCALE(false, "数值小数位超出注册精度"),
    /** 选项值不在注册快照 OPTIONSJSON 清单内 */
    OPTION_NOT_FOUND(false, "选项值不在注册选项清单内"),
    /** 同批内 LINENO 重复（uk_perf_pdv_idem 兜底） */
    DUPLICATE_LINE(false, "批次内存在重复行号");

    private final boolean requestLevel;
    private final String message;

    PerfPushErrorCode(boolean requestLevel, String message) {
        this.requestLevel = requestLevel;
        this.message = message;
    }

    public boolean isRequestLevel() {
        return requestLevel;
    }

    public String getMessage() {
        return message;
    }

    /** 请求级码集合（5 个），单测锁数量与分层用 */
    public static final Set<PerfPushErrorCode> REQUEST_LEVEL_CODES =
            Arrays.stream(values()).filter(PerfPushErrorCode::isRequestLevel).collect(Collectors.toUnmodifiableSet());

    /** 逐行级码集合（9 个） */
    public static final Set<PerfPushErrorCode> LINE_LEVEL_CODES =
            Arrays.stream(values()).filter(c -> !c.isRequestLevel()).collect(Collectors.toUnmodifiableSet());
}
