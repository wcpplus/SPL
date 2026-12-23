package org.farm2.openplatform.support;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.openplatform.enums.TpSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 开放平台参数读取（集中出口）
 * <p>
 * 全部参数从 {@link FarmParameterInter} 读（DB 为事实源，启动时由 farm2config.xml 同步入库），
 * 代码内不出现明文凭据；未配置时使用本类默认常量（渠道开关默认全部关闭）。
 * <p>
 * 参数键（group=openplatform）：
 * <ul>
 *     <li>{@code farm2.config.openplatform.wecom.state} / {@code .dingtalk.state}：渠道开关</li>
 *     <li>{@code farm2.config.openplatform.dingtalk.appKey} / {@code .appSecret}：钉钉凭据</li>
 *     <li>{@code farm2.config.openplatform.dingtalk.cacheTtlMs}：人员名单缓存有效期</li>
 *     <li>{@code farm2.config.openplatform.dingtalk.opUserId}：排班查询的操作人 userId（可选，缺省取待查人员首个）</li>
 *     <li>{@code farm2.config.openplatform.rawData.enable}：是否保留原始报文</li>
 * </ul>
 * 企微凭据使用 {@code farm2.config.openplatform.wecom.corpId} / {@code .secret}（与 farm2-external 同一份），
 * 取值时兼容旧键 {@code farm2.config.auth.wecom.*}（存量库迁移前的值仍写在旧键下）。
 * <p>
 * 本模块<b>不做定时调度</b>：调度参数（开关/回溯天数）属调用方，例如 farm2-hr 的
 * {@code farm2.config.hr.attendance.syncEnable} / {@code .windowDays}。
 *
 * @author farm2-openplatform
 */
@Component
public class TpConfig {

    /**
     * 企微启用开关
     */
    public static final String P_WECOM_STATE = "farm2.config.openplatform.wecom.state";
    /**
     * 钉钉启用开关
     */
    public static final String P_DINGTALK_STATE = "farm2.config.openplatform.dingtalk.state";
    /**
     * 钉钉 AppKey
     */
    public static final String P_DINGTALK_APPKEY = "farm2.config.openplatform.dingtalk.appKey";
    /**
     * 钉钉 AppSecret
     */
    public static final String P_DINGTALK_SECRET = "farm2.config.openplatform.dingtalk.appSecret";
    /**
     * 钉钉人员名单缓存有效期（毫秒）
     */
    public static final String P_DINGTALK_CACHE_TTL = "farm2.config.openplatform.dingtalk.cacheTtlMs";

    /**
     * 钉钉排班查询操作人 userId（schedule/listbyusers 的 op_user_id 必传项）
     */
    public static final String P_DINGTALK_OPUSERID = "farm2.config.openplatform.dingtalk.opUserId";
    /**
     * 是否保留第三方原始报文
     */
    public static final String P_RAW_DATA_ENABLE = "farm2.config.openplatform.rawData.enable";
    /**
     * 企微 corpId（openplatform 分组，与 farm2config.xml 定义一致）
     */
    public static final String P_WECOM_CORPID = "farm2.config.openplatform.wecom.corpId";
    /**
     * 企微 secret（openplatform 分组，与 farm2config.xml 定义一致）
     */
    public static final String P_WECOM_SECRET = "farm2.config.openplatform.wecom.secret";
    /**
     * 企微 corpId 旧参数键（存量库兼容：新键为空时回落）
     */
    public static final String P_WECOM_CORPID_LEGACY = "farm2.config.auth.wecom.corpId";
    /**
     * 企微 secret 旧参数键（存量库兼容：新键为空时回落）
     */
    public static final String P_WECOM_SECRET_LEGACY = "farm2.config.auth.wecom.secret";
    /**
     * 企微启用开关旧参数键（存量库兼容：新键为空时回落）
     */
    public static final String P_WECOM_STATE_LEGACY = "farm2.config.auth.wecom.state";

    /**
     * 默认钉钉人员名单缓存有效期（毫秒）：与默认人员拉取周期一致
     */
    public static final long DEFAULT_DINGTALK_CACHE_TTL_MS = 86400000L;

    @Autowired
    private FarmParameterInter farmParameter;

    /**
     * 渠道是否启用
     *
     * @param src 渠道
     * @return 是否启用
     */
    public boolean isEnabled(TpSource src) {
        if (src == TpSource.WECOM) {
            return getBooleanWithLegacy(P_WECOM_STATE, P_WECOM_STATE_LEGACY, false);
        }
        return getBoolean(P_DINGTALK_STATE, false);
    }

    /**
     * 校验已启用渠道的凭据（缺凭据直接抛异常，启动期暴露问题）
     *
     * @param src 渠道
     */
    public void validateCredentials(TpSource src) {
        if (src == TpSource.WECOM) {
            if (StringUtils.isBlank(getWecomCorpId()) || StringUtils.isBlank(getWecomSecret())) {
                throw new IllegalStateException("[开放平台] 企业微信渠道已启用，但 corpId / secret 未配置");
            }
            return;
        }
        if (StringUtils.isBlank(getDingtalkAppKey()) || StringUtils.isBlank(getDingtalkAppSecret())) {
            throw new IllegalStateException("[开放平台] 钉钉渠道已启用，但 appKey / appSecret 未配置");
        }
    }

    /**
     * 企微 corpId
     *
     * @return corpId
     */
    public String getWecomCorpId() {
        return getStringWithLegacy(P_WECOM_CORPID, P_WECOM_CORPID_LEGACY, "");
    }

    /**
     * 企微 secret
     *
     * @return secret
     */
    public String getWecomSecret() {
        return getStringWithLegacy(P_WECOM_SECRET, P_WECOM_SECRET_LEGACY, "");
    }

    /**
     * 钉钉 AppKey
     *
     * @return appKey
     */
    public String getDingtalkAppKey() {
        return getString(P_DINGTALK_APPKEY, "");
    }

    /**
     * 钉钉 AppSecret
     *
     * @return appSecret
     */
    public String getDingtalkAppSecret() {
        return getString(P_DINGTALK_SECRET, "");
    }

    /**
     * 钉钉人员名单缓存有效期
     * <p>
     * 钉钉 2.0 版人员拉取需逐部门调用（请求数与部门数成正比），打卡拉取复用该缓存；
     * 调小可提升人员名单时效性，代价是请求量线性上升。
     *
     * @return 毫秒
     */
    public long getDingtalkCacheTtlMs() {
        return getLong(P_DINGTALK_CACHE_TTL, DEFAULT_DINGTALK_CACHE_TTL_MS);
    }

    /**
     * 钉钉排班查询操作人 userId
     * <p>
     * {@code /topapi/attendance/schedule/listbyusers} 必传 {@code op_user_id}；
     * 实际取数权限由应用自身的「考勤组查询权限」决定，未配置时调用方退取待查人员首个。
     *
     * @return 操作人 userId，未配置返回空串
     */
    public String getDingtalkOpUserId() {
        return getString(P_DINGTALK_OPUSERID, "");
    }

    /**
     * 是否保留原始报文
     *
     * @return 是否保留
     */
    public boolean isRawDataEnabled() {
        return getBoolean(P_RAW_DATA_ENABLE, true);
    }

    /**
     * 读取字符串参数
     *
     * @param key          参数键
     * @param defaultValue 默认值
     * @return 参数值
     */
    public String getString(String key, String defaultValue) {
        String value = null;
        try {
            value = farmParameter.getStringParameter(key);
        } catch (Exception e) {
            //参数未初始化时按默认值处理，不阻断启动
            return defaultValue;
        }
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        return value.trim();
    }

    /**
     * 读取布尔参数
     *
     * @param key          参数键
     * @param defaultValue 默认值
     * @return 参数值
     */
    public boolean getBoolean(String key, boolean defaultValue) {
        String value = getString(key, null);
        if (value == null) {
            return defaultValue;
        }
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    /**
     * 读取字符串参数（新版键优先，为空时回落旧版键）
     * <p>
     * 参数键改名的兼容期：新键已在 farm2config.xml 中定义，但存量库的值仍写在旧键下，
     * 直接读新键只能拿到 XML 默认值（空串）。此处新键读不到值时回落旧键，保证存量部署不回归。
     *
     * @param key          新版参数键
     * @param legacyKey    旧版参数键
     * @param defaultValue 默认值
     * @return 参数值
     */
    private String getStringWithLegacy(String key, String legacyKey, String defaultValue) {
        String value = null;
        try {
            value = farmParameter.getStringParameterWithLegacy(key, legacyKey);
        } catch (Exception e) {
            //参数未初始化时按默认值处理，不阻断启动
            return defaultValue;
        }
        if (StringUtils.isBlank(value)) {
            return defaultValue;
        }
        return value.trim();
    }

    /**
     * 读取布尔参数（新版键优先，为空时回落旧版键）
     *
     * @param key          新版参数键
     * @param legacyKey    旧版参数键
     * @param defaultValue 默认值
     * @return 参数值
     */
    private boolean getBooleanWithLegacy(String key, String legacyKey, boolean defaultValue) {
        String value = getStringWithLegacy(key, legacyKey, null);
        if (value == null) {
            return defaultValue;
        }
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    /**
     * 读取长整数参数
     *
     * @param key          参数键
     * @param defaultValue 默认值
     * @return 参数值
     */
    public long getLong(String key, long defaultValue) {
        String value = getString(key, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
