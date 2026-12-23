package org.farm2.external.controller;

import com.alibaba.fastjson2.JSONObject;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.farm2.external.channel.AuthChannel;
import org.farm2.external.channel.dto.ExternalUser;
import org.farm2.external.controller.dto.DingtalkSelfBindRequest;
import org.farm2.external.enums.ExternalSource;
import org.farm2.external.service.ExternalSyncServiceInter;
import org.farm2.luser.dao.LocalOuterDao;
import org.farm2.luser.domain.LocalOuter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 钉钉对接 Controller
 * <p>
 * 路径前缀 {@code /api/dingtalk/*}，与企微的 {@code /api/wecom/*} 完全隔离。
 * <p>
 * 实现 5 个端点（与 {@link WecomController} 的 OAuth 子集一一对应，交互形态完全一致）：
 * <ul>
 *     <li>{@code GET  /oauth/authorize}——构造授权 URL / 扫码二维码</li>
 *     <li>{@code GET  /oauth/prepare-scan}——钉钉端内 scan 页调，拼授权 URL</li>
 *     <li>{@code GET  /oauth/callback}——OAuth 回调（换 token → 查 LOCAL_OUTER → 写 ticket）</li>
 *     <li>{@code GET  /oauth/qrcode/{qrKey}/status}——PC 浏览器 2 秒轮询</li>
 *     <li>{@code POST /oauth/self-bind}——未绑账密时自助绑定本地账号</li>
 * </ul>
 * <p>
 * <b>与企微的关键差异</b>：
 * <ul>
 *     <li>cache 命名空间隔离：{@link FarmCacheKeys#DINGTALK_OAUTH_STATE} /
 *         {@link FarmCacheKeys#DINGTALK_OAUTH_QRKEY}</li>
 *     <li>qrKey 前缀用 {@code dq_}（企微用 {@code qr_}），便于 callback 从 state 反解 qrKey</li>
 *     <li><b>不做 auto-sync</b>：钉钉用户数据由 openplatform 统一同步
 *         （{@code /api/openplatform/pull/DINGTALK}），本模块不重复实现一套钉钉取数；
 *         未同步到 LOCAL_OUTER 时直接提示联系管理员</li>
 *     <li>失效判定兼容 openplatform 口径：钉钉侧离职/禁用记为 {@code STATE='0'}，
 *         external 侧记为 {@code STATE='9'}，两者都算失效</li>
 * </ul>
 * 鉴权：5 个端点都在 {@code /api/dingtalk/oauth/**} 下，自动复用 SecurityConfig +
 * farm2.properties 的 permitAll / free-url 配置（无需新增鉴权规则）。
 *
 * @author farm2-dingtalk-login
 */
@RestController
@RequestMapping("/api/dingtalk")
@Slf4j
public class DingtalkController {

    /**
     * 钉钉端内点应用登录的固定 state 串
     * <p>
     * 区别于扫码模式（random + qrKey 后缀），端内模式用固定串 "app_login"。
     * <p>
     * <b>为什么固定串安全（无 CSRF 风险）</b>：钉钉 OAuth code 只能由用户主动在钉钉端内
     * 完成授权拿到，攻击者无法预先伪造；callback 拿到 code 后调钉钉接口换真实 userid，
     * 伪造的 code 会失败。所以固定 state 不会引入"诱导受害者点恶意链接"类的 CSRF 风险。
     */
    private static final String APP_LOGIN_STATE = "app_login";

    /** 钉钉扫码登录 qrKey 前缀（与企微的 {@code qr_} 区分） */
    private static final String QR_KEY_PREFIX = "dq_";

    /** OAuth 回调页路由（前端注册），用于从 redirectUri 反解站点根地址 */
    private static final String CALLBACK_PATH = "/oauth/dingtalk-callback";

    /** 钉钉端内扫码页路由（前端注册） */
    private static final String SCAN_PATH_PREFIX = "/dingtalk-scan/";

    @Autowired
    private ExternalSyncServiceInter syncService;

    /**
     * AuthChannel 注入（显式 Qualifier 指定钉钉实现，避免与企微实现产生
     * {@code NoUniqueBeanDefinitionException}）
     */
    @Autowired
    @Qualifier("dingtalkAuthChannel")
    private AuthChannel authChannel;

    /** callback 时反查 LOCAL_OUTER（按 source + exuserid 找绑定关系） */
    @Autowired
    private LocalOuterDao localOuterDao;

    /** BOUND 路径查 LocalUser（生成 ticket 写 FarmCaches） */
    @Autowired
    private LocalUserServiceInter localUserServiceInter;

    /**
     * OAuth 授权 URL 构造
     * <p>
     * <b>两种模式</b>：
     * <ul>
     *     <li><b>A. 浏览器直接 OAuth</b>（不带 qrKey）：返 authorizeUrl + state，前端直接跳转钉钉。
     *         callback 走完 → 返 ticket → 前端跳 {@code /sso/login?ticket=...} 写 cookie 到当前浏览器。</li>
     *     <li><b>B. 真扫码登录</b>（带 qrKey）：返 qrcodeUrl + qrKey，qrcodeUrl 是 SKC 业务 URL
     *         （{@code /dingtalk-scan/{qrKey}}），用户在钉钉扫该二维码 → 钉钉端打开 SKC 业务页
     *         → 该页面自动跳钉钉 OAuth → callback 走完后写 {@code cache[qrKey] = ticket}
     *         → PC 浏览器轮询 {@code /qrcode/{qrKey}/status} 拿 ticket → 跳
     *         {@code /sso/login?ticket=...} 写 cookie 到 <b>PC 浏览器</b>。</li>
     * </ul>
     * <p>
     * <b>state 校验</b>：用 {@link FarmCaches} 存 state，key=state，TTL 5 分钟
     * （参见 {@link FarmCacheKeys#DINGTALK_OAUTH_STATE}）。
     */
    @GetMapping("/oauth/authorize")
    public FarmResponseResult oauthAuthorize(@RequestParam String redirectUri,
                                             @RequestParam(required = false) String qrKey,
                                             @RequestParam(required = false, defaultValue = "false") boolean appLogin) {
        // 分隔符用 . 而非 #（# 在 URL 中是 hash fragment 会被浏览器截断）
        // state 编码：A 模式 = pure random；B 模式 = "random.qrKey"（callback 解析）
        // 端内模式 = "app_login"（固定串，跳过 callback CSRF 校验）
        String randomPart = FarmUUID.getUUID32();
        String state;
        boolean isScanMode = qrKey != null && !qrKey.isBlank();
        if (isScanMode) {
            state = randomPart + "." + qrKey;
        } else if (appLogin) {
            state = APP_LOGIN_STATE;
        } else {
            state = randomPart;
        }
        // 存 state → state 自身（验证时取 key+value 双匹配；端内模式不写）
        if (!appLogin) {
            FarmCaches.getInstance().putCacheData(state, state, FarmCacheKeys.DINGTALK_OAUTH_STATE);
        }
        JSONObject data = new JSONObject();
        if (!isScanMode) {
            // A / 端内模式：直接返钉钉 URL 让浏览器跳
            String url = authChannel.buildAuthorizeUrl(redirectUri, state);
            data.put("authorizeUrl", url);
            data.put("mode", appLogin ? "APP_LOGIN" : "OAUTH_DIRECT");
        } else {
            // B 模式：返业务 URL（/dingtalk-scan/{qrKey}）作为二维码内容
            String baseUrl = redirectUri.replaceFirst(java.util.regex.Pattern.quote(CALLBACK_PATH) + "$", "");
            String qrcodeUrl = baseUrl + SCAN_PATH_PREFIX + qrKey;
            // 初始化 qrKey 状态 = WAITING
            FarmCaches.getInstance().putCacheData(qrKey, "WAITING", FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
            data.put("qrcodeUrl", qrcodeUrl);
            data.put("qrKey", qrKey);
            data.put("mode", "QRCODE_SCAN");
        }
        data.put("state", state);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 扫码登录准备端点（钉钉端内 scan 页面调用）
     * <p>
     * 流程：scan 页面（{@code /dingtalk-scan/{qrKey}}）调本端点 →
     * 生成 state 编码 qrKey（"random.dq_xxx"）+ 存 state + 写 cache[qrKey]="WAITING"
     * → 返 { authorizeUrl } → scan 页面跳钉钉 OAuth → callback 解析 state 拿 qrKey → 走 B 模式
     * <p>
     * 不调本端点直接拼钉钉 URL 的话：callback 拿不到 qrKey，PC 浏览器轮询不到 ticket。
     */
    @GetMapping("/oauth/prepare-scan")
    public FarmResponseResult prepareScan(@RequestParam String qrKey,
                                          @RequestParam String redirectUri) {
        if (qrKey == null || qrKey.isBlank()) {
            throw new RuntimeException("qrKey 不能为空");
        }
        // 1) 初始化 qrKey 状态 = WAITING
        FarmCaches.getInstance().putCacheData(qrKey, "WAITING", FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
        // 2) 生成 state 编码 qrKey（用 . 而非 #，避免 URL hash fragment 截断）
        String randomPart = FarmUUID.getUUID32();
        String state = randomPart + "." + qrKey;
        // 3) 存 state（callback 校验）
        FarmCaches.getInstance().putCacheData(state, state, FarmCacheKeys.DINGTALK_OAUTH_STATE);
        // 4) 拼钉钉 URL
        String authorizeUrl = authChannel.buildAuthorizeUrl(redirectUri, state);
        JSONObject data = new JSONObject();
        data.put("authorizeUrl", authorizeUrl);
        data.put("state", state);
        data.put("qrKey", qrKey);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * OAuth 回调（钉钉登录成功后跳回 SKC）
     * <p>
     * 流程：
     * <ol>
     *     <li>校验 state（防 CSRF，5 分钟过期）</li>
     *     <li>用 code 换钉钉用户信息（code → 用户级 token → unionId → userid）</li>
     *     <li>按 (source='DINGTALK', exuserid) 查 LOCAL_OUTER
     *         <ul>
     *             <li>未同步（找不到）→ bindStatus=NOT_SYNCED（提示管理员先同步钉钉通讯录）</li>
     *             <li>未绑账密（找到 + loginname 空）→ bindStatus=UNBOUND</li>
     *             <li>已绑账密（找到 + loginname 非空）→ bindStatus=BOUND + 生成 ticket 写 FarmCaches
     *                 （如带 qrKey 则同时写 cache[qrKey] = ticket，供 PC 浏览器轮询用）</li>
     *         </ul>
     *     </li>
     * </ol>
     * <p>
     * A 模式：前端用 ticket 调 {@code /api/login/sso/login} 拿 cookie。
     * B 模式（扫码）：PC 浏览器轮询 {@code /qrcode/{qrKey}/status} 拿 ticket → 跳 {@code /sso/login?ticket=...}。
     */
    @GetMapping("/oauth/callback")
    public FarmResponseResult oauthCallback(@RequestParam String code, @RequestParam String state) {
        // 1) state 校验（端内模式放行，跳过 cache CSRF 校验）
        boolean isAppLogin = APP_LOGIN_STATE.equals(state);
        if (!isAppLogin) {
            String savedState = FarmCaches.getInstance().getCacheData(state, FarmCacheKeys.DINGTALK_OAUTH_STATE);
            FarmCaches.getInstance().removeCacheData(state, FarmCacheKeys.DINGTALK_OAUTH_STATE);
            if (savedState == null) {
                throw new RuntimeException("OAuth state 无效或已过期（5 分钟），请重新发起授权");
            }
            if (!savedState.equals(state)) {
                throw new RuntimeException("OAuth state 不匹配（CSRF 防护）");
            }
        } else {
            log.info("钉钉 OAuth callback: app_login 模式（钉钉端内点应用），跳过 state cache 校验");
        }

        // 1.5) B 模式：state 编码 "random.dq_xxx"（用 . 而非 #，避免 URL hash fragment 截断）
        String qrKey = null;
        if (state.contains(".")) {
            int lastDot = state.lastIndexOf(".");
            String tail = state.substring(lastDot + 1);
            if (tail.startsWith(QR_KEY_PREFIX)) {
                qrKey = tail;
            }
        }
        // 端内模式生成临时 qrKey（让 UNBOUND 路径能走 self-bind 端点）
        if (isAppLogin) {
            qrKey = "app_" + FarmUUID.getUUID32();
            log.info("钉钉 OAuth callback: app_login 模式生成临时 qrKey={}", qrKey);
        }

        // 2) 用 code 换钉钉用户信息（捕获钉钉 API 错误，结构化返回 bindStatus=ERROR，前端能直接展示）
        ExternalUser user;
        try {
            user = authChannel.getUserByCode(code);
        } catch (RuntimeException e) {
            Integer errcode = extractErrcode(e.getMessage());
            String errmsg = extractErrmsg(e.getMessage());
            log.error("钉钉 OAuth callback: 钉钉 API 调用失败: errcode={}, errmsg={}", errcode, errmsg, e);
            JSONObject errData = new JSONObject();
            errData.put("bindStatus", "ERROR");
            if (errcode != null) {
                errData.put("errcode", errcode);
            }
            errData.put("errmsg", errmsg != null ? errmsg : e.getMessage());
            errData.put("message", errmsg != null ? errmsg
                    : (e.getMessage() != null ? e.getMessage() : "钉钉 API 调用失败"));
            if (qrKey != null) {
                errData.put("qrKey", qrKey);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, errData);
        }
        String exuserid = user.getExuserid();
        log.info("钉钉 OAuth callback: exuserid={}, qrKey={}", exuserid, qrKey);

        // 3) 反查 LOCAL_OUTER（钉钉渠道数据由 openplatform 同步）
        LocalOuter outer = localOuterDao.findBySourceAndExuserid(ExternalSource.DINGTALK.name(), exuserid);
        JSONObject data = new JSONObject();
        data.put("exuserid", exuserid);

        if (outer == null) {
            // 钉钉不做 auto-sync：数据源在 openplatform，需管理员先同步钉钉通讯录
            if (qrKey != null && !isAppLogin) {
                FarmCaches.getInstance().putCacheData(qrKey, "NOT_SYNCED:" + exuserid, FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
            }
            data.put("bindStatus", "NOT_SYNCED");
            data.put("qrKey", qrKey);
            data.put("message", "该钉钉用户未在 SKC 同步，请联系管理员先同步钉钉通讯录");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }

        // 本地已标失效（STATE='9' external 口径 / STATE='0' openplatform 口径）的账号拦截
        if (isInvalidState(outer.getState())) {
            log.info("钉钉 OAuth callback: LOCAL_OUTER 已失效, exuserid={}, state={}", exuserid, outer.getState());
            data.put("bindStatus", "ERROR");
            data.put("qrKey", qrKey);
            data.put("message", "该钉钉账号已失效（已被移出企业或禁用），请联系管理员");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }

        String loginname = outer.getLoginname();
        if (loginname == null || loginname.isBlank()) {
            // 路径 2: 未绑账密
            if (qrKey != null) {
                FarmCaches.getInstance().putCacheData(qrKey, "UNBOUND:" + outer.getId(), FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
            }
            data.put("bindStatus", "UNBOUND");
            data.put("qrKey", qrKey);
            data.put("outerId", outer.getId());
            data.put("exname", outer.getExname());
            data.put("message", isAppLogin
                    ? "该钉钉账号尚未绑定本地账号，请输入账密完成绑定"
                    : "该钉钉账号尚未绑定本地账号，请联系管理员");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }

        // 路径 1: 已绑账密 → 生成 ticket 写 FarmCaches
        LocalUser cuser = localUserServiceInter.getLocalUserByLoginName(loginname);
        if (cuser == null) {
            throw new RuntimeException("LOCAL_OUTER.LOGINNAME=" + loginname + " 在 LOCAL_USER 不存在（数据不一致）");
        }
        String ticket = "TICKET-" + FarmUUID.getUUID32();
        FarmCaches.getInstance().putCacheData(ticket, cuser, FarmCacheKeys.API_TICKET_USER);

        // B 模式：qrKey → ticket（PC 浏览器轮询拿）
        if (qrKey != null) {
            FarmCaches.getInstance().putCacheData(qrKey, ticket, FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
            log.info("钉钉 OAuth callback: qrKey={} → ticket={}", qrKey, ticket);
        }

        data.put("bindStatus", "BOUND");
        data.put("loginname", loginname);
        data.put("exname", outer.getExname());
        data.put("ticket", ticket);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 扫码登录状态轮询端点（PC 浏览器用）
     * <p>
     * 流程：PC 浏览器每 2 秒调一次，看 {@code qrKey} 对应状态：
     * <ul>
     *     <li>WAITING — 还没扫（继续轮询）</li>
     *     <li>NOT_SYNCED:xxx — 扫了但钉钉用户未同步</li>
     *     <li>UNBOUND:xxx — 扫了但未绑账密</li>
     *     <li>TICKET-xxx — 扫了且已绑账密（拿 ticket 跳 /sso/login 写 cookie）</li>
     *     <li>EXPIRED — 超时（60 秒）</li>
     * </ul>
     * <p>
     * 一旦返 ticket 状态，cache[qrKey] 立即删除（防泄漏）。
     */
    @GetMapping("/oauth/qrcode/{qrKey}/status")
    public FarmResponseResult qrcodeStatus(@PathVariable String qrKey) {
        String value = FarmCaches.getInstance().getCacheData(qrKey, FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
        JSONObject data = new JSONObject();
        data.put("qrKey", qrKey);
        if (value == null) {
            // 不存在或已过期
            data.put("status", "EXPIRED");
            data.put("message", "二维码已过期，请刷新页面重新扫码");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if ("WAITING".equals(value)) {
            data.put("status", "WAITING");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if (value.startsWith("NOT_SYNCED:")) {
            // NOT_SYNCED 是中间态：**不**删 cache，等自绑流程覆盖成 ticket
            data.put("status", "NOT_SYNCED");
            data.put("exuserid", value.substring("NOT_SYNCED:".length()));
            data.put("message", "该钉钉用户未在 SKC 同步，请联系管理员先同步钉钉通讯录");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if (value.startsWith("UNBOUND:")) {
            // UNBOUND 是中间态：**不**移除 cache——自绑还要用它写 TICKET 进去
            data.put("status", "UNBINDING");
            data.put("outerId", value.substring("UNBOUND:".length()));
            data.put("message", "请在钉钉端内完成自助绑定");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if (value.startsWith("TICKET-")) {
            data.put("status", "BOUND");
            data.put("ticket", value);
            FarmCaches.getInstance().removeCacheData(qrKey, FarmCacheKeys.DINGTALK_OAUTH_QRKEY);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        // 兜底
        data.put("status", "WAITING");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 钉钉扫码登录用户自助绑定
     * <p>
     * 调用方：钉钉端内 callback 页（匿名用户，未登录 SKC），处于 UNBOUND 中间态时弹出表单提交。
     * 流程：Service.selfBindLoginname 校验 qrKey → 失败计数 → 密码校验 → 改 LOCAL_OUTER → 写 ticket
     * → PC 浏览器轮询命中 BOUND 走 /sso/login 写 cookie。
     * <p>
     * 鉴权：本端点放在 {@code /api/dingtalk/oauth/**} 下，自动复用 SecurityConfig + farm2.properties
     * 的 permitAll / free-url 配置（无需新增鉴权规则）。
     */
    @PostMapping("/oauth/self-bind")
    public FarmResponseResult selfBind(@Valid @RequestBody DingtalkSelfBindRequest req) {
        String ticket = syncService.selfBindLoginname(ExternalSource.DINGTALK,
                req.getQrKey(), req.getLoginname(), req.getCode(), req.getPassword());
        JSONObject data = new JSONObject();
        data.put("bindStatus", "BOUND");
        data.put("ticket", ticket);
        data.put("message", "绑定成功！请回到电脑端继续操作");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 失效状态判定（兼容两套口径）
     * <ul>
     *     <li>{@code '9'}——external 模块口径（企微侧已删除/禁用）</li>
     *     <li>{@code '0'}——openplatform 模块口径（钉钉侧离职/禁用）</li>
     * </ul>
     */
    private static boolean isInvalidState(String state) {
        if (state == null) {
            return false;
        }
        return "9".equals(state) || "0".equals(state);
    }

    /**
     * 从 {@link org.farm2.external.channel.dingtalk.DingtalkHttpUtils} 抛出的 RuntimeException message 中提取 errcode
     * <p>
     * message 格式：{@code "钉钉 API 业务失败: errcode={n}, errmsg={s}, url={u}"} 或
     * {@code "钉钉 API HTTP 失败: status={n}, url={u}"}（后者无 errcode，返 null）。
     * <p>
     * 不用正则：手写 char 扫描更精确，避免 errmsg 中意外字符（括号、点）干扰匹配。
     */
    private static Integer extractErrcode(String msg) {
        if (msg == null) {
            return null;
        }
        int i = msg.indexOf("errcode=");
        if (i < 0) {
            return null;
        }
        int start = i + "errcode=".length();
        int end = start;
        while (end < msg.length() && Character.isDigit(msg.charAt(end))) {
            end++;
        }
        if (end == start) {
            return null;
        }
        try {
            return Integer.parseInt(msg.substring(start, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 从 {@link org.farm2.external.channel.dingtalk.DingtalkHttpUtils} 抛出的 RuntimeException message 中提取 errmsg
     * <p>
     * 取 {@code errmsg=} 之后到 {@code ", url="} 之前的子串（不存在的逗号位置就取到 message 末尾）。
     */
    private static String extractErrmsg(String msg) {
        if (msg == null) {
            return null;
        }
        int i = msg.indexOf("errmsg=");
        if (i < 0) {
            return null;
        }
        int start = i + "errmsg=".length();
        int end = msg.indexOf(", url=", start);
        if (end < 0) {
            end = msg.length();
        }
        String errmsg = msg.substring(start, end);
        return errmsg.isEmpty() ? null : errmsg;
    }
}
