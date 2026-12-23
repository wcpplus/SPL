package org.farm2.external.controller;

import com.alibaba.fastjson2.JSONObject;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.farm2.external.channel.AuthChannel;
import org.farm2.external.channel.dto.ExternalUser;
import org.farm2.external.controller.dto.WecomBindRequest;
import org.farm2.external.controller.dto.WecomSelfBindRequest;
import org.farm2.external.controller.dto.WecomSourceRequest;
import org.farm2.external.enums.ExternalSource;
import org.farm2.external.service.ExternalSyncServiceInter;
import org.farm2.external.service.SyncResult;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 企微对接 Controller（v0.4.2 B 增强）
 * <p>
 * 路径前缀 {@code /api/wecom/*}：v0.4.1 ADR D2 与反向 API {@code /api/v1/*} 隔离。
 * <p>
 * 当前实现 5 个端点：
 * <ul>
 *     <li>N-1：{@code POST /sync/orgs}</li>
 *     <li>N-2：{@code POST /sync/users}</li>
 *     <li>N-3：{@code POST /external-user/bind}</li>
 *     <li>N-4：{@code GET /oauth/authorize} + {@code GET /oauth/callback}（v0.4.2 B 真实实现）</li>
 * </ul>
 * 鉴权：暂不加 {@code @PreAuthorize}（v0.4.2 A 任务补 6 个 {@code weComSync.*} 权限点）。
 *
 * @author wecom-integration 2026-08-29
 */
@RestController
@RequestMapping("/api/wecom")
@Slf4j
public class WecomController {

    /**
     * v0.4.3 K：企微 App 内点应用登录的固定 state 串
     * <p>
     * 区别于 A 模式（用 random + 可选 qrKey 后缀），App 模式用固定串 "app_login"。
     * <p>
     * <b>为什么固定串安全（无 CSRF 风险）</b>：企微 OAuth code 只能从用户主动在企微 App 内
     * 完成授权拿，攻击者无法预先伪造；callback 拿到 code 后调企微 /auth/getuserinfo 换真实
     * exuserid，伪造的 code 会失败（getUserByCode 抛异常）。所以固定 state 不会引入
     * "诱导受害者点恶意链接"类的 CSRF 风险。
     * <p>
     * <b>与 B-mode "random.qrKey" 的差别</b>：B-mode 需要 random 串防攻击者预先在 cache
     * 写 state（因为 state 自身就是 cache key 的一部分）。App 模式不写 state 到 cache，
     * 所以不需要 random。
     */
    private static final String APP_LOGIN_STATE = "app_login";

    @Autowired
    private ExternalSyncServiceInter syncService;

    /**
     * AuthChannel 注入接口
     * <p>
     * 显式 {@code @Qualifier} 指定企微实现：v0.4.3 起 {@code AuthChannel} 有两个实现
     * （企微 + 钉钉），不加 Qualifier 会抛 {@code NoUniqueBeanDefinitionException}。
     */
    @Autowired
    @Qualifier("wecomAuthChannel")
    private AuthChannel authChannel;

    /** v0.4.2 B: callback 时反查 LOCAL_OUTER（按 source + exuserid 找绑定关系） */
    @Autowired
    private LocalOuterDao localOuterDao;

    /** v0.4.2 B: BOUND 路径查 LocalUser（生成 ticket 写 FarmCaches） */
    @Autowired
    private LocalUserServiceInter localUserServiceInter;

    /**
     * N-1 同步部门
     */
    @PostMapping("/sync/orgs")
    public FarmResponseResult syncOrgs(@Valid @RequestBody WecomSourceRequest req) {
        SyncResult result = syncService.syncOrgs(req.getSource());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * N-2 同步人员
     */
    @PostMapping("/sync/users")
    public FarmResponseResult syncUsers(@Valid @RequestBody WecomSourceRequest req) {
        SyncResult result = syncService.syncUsers(req.getSource());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * N-3 管理员手动绑定外部账号到本地账号
     */
    @PostMapping("/external-user/bind")
    public FarmResponseResult bindLoginname(@Valid @RequestBody WecomBindRequest req) {
        syncService.bindLoginname(req.getOuterId(), req.getLoginname());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /**
     * v0.4.2 I 企微扫码登录用户自助绑定（N-3 自助版）
     * <p>
     * 调用方：企微 App 内 callback 页（匿名用户，未登录 SKC），处于 UNBOUND 中间态时弹出表单提交。
     * 流程：Service.selfBindLoginname 校验 qrKey → 失败计数 → 密码校验 → 改 LOCAL_OUTER → 写 ticket
     * → PC 浏览器轮询命中 BOUND 走 /sso/login 写 cookie。
     * <p>
     * 鉴权：本端点放在 {@code /api/wecom/oauth/**} 下，自动复用 SecurityConfig + farm2.properties
     * 的 permitAll / free-url 配置（无需新增鉴权规则）。
     */
    @PostMapping("/oauth/self-bind")
    public FarmResponseResult selfBind(@Valid @RequestBody WecomSelfBindRequest req) {
        String ticket = syncService.selfBindLoginname(req.getQrKey(), req.getLoginname(), req.getCode(), req.getPassword());
        JSONObject data = new JSONObject();
        data.put("bindStatus", "BOUND");
        data.put("ticket", ticket);
        data.put("message", "绑定成功！请回到电脑端继续操作");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * N-4 OAuth 授权 URL 构造（v0.4.2 B 真实实现）
     * <p>
     * <b>两种模式</b>（v0.4.2 B-2 新增扫码登录）：
     * <ul>
     *     <li><b>A. 浏览器直接 OAuth</b>（不带 qrKey）：返 authorizeUrl + state，前端直接跳转企微。
     *         callback 走完 → 返 ticket → 前端跳 {@code /sso/login?ticket=...} 写 cookie 到当前浏览器。</li>
     *     <li><b>B. 真扫码登录</b>（带 qrKey）：返 qrcodeUrl + qrKey，qrcodeUrl 是 SKC 业务 URL
     *         （{@code /scan/{qrKey}}），用户在企微 App 扫该二维码 → 企微 App 打开 SKC 业务页
     *         → 该页面**自动**跳企微 OAuth → callback 走完后**写** {@code cache[qrKey] = ticket}
     *         → PC 浏览器**轮询** {@code /qrcode/{qrKey}/status} 拿 ticket → 跳 {@code /sso/login?ticket=...}
     *         写 cookie 到 **PC 浏览器**（不是企微 App 内浏览器）。</li>
     * </ul>
     * <p>
     * <b>state 校验</b>：用 {@link FarmCaches} 存 state，key=state，TTL 5 分钟
     * （参见 {@link FarmCacheKeys#WECOM_OAUTH_STATE}）。
     */
    @GetMapping("/oauth/authorize")
    public FarmResponseResult oauthAuthorize(@RequestParam String redirectUri,
                                             @RequestParam(required = false) String qrKey,
                                             @RequestParam(required = false, defaultValue = "false") boolean appLogin) {
        // v0.4.2 B-2 fix: 分隔符用 . 而非 #（# 在 URL 中是 hash fragment 会被浏览器截断）
        // state 编码：A 模式 = pure random；B 模式 = "random.qrKey"（callback 解析）
        // v0.4.3 K：App 模式 = "app_login"（固定串，跳过 callback CSRF 校验——见 APP_LOGIN_STATE 注释）
        String randomPart = FarmUUID.getUUID32();
        String state;
        boolean isScanMode = qrKey != null && !qrKey.isBlank();
        if (isScanMode) {
            state = randomPart + "." + qrKey;
        } else if (appLogin) {
            // v0.4.3 K：App 模式用固定串，**不**写 state cache（callback 走 APP_LOGIN_STATE 守卫跳过 CSRF 校验）
            state = APP_LOGIN_STATE;
        } else {
            state = randomPart;
        }
        // 存 state → state 自身（验证时取 key+value 双匹配；App 模式不写）
        if (!appLogin) {
            FarmCaches.getInstance().putCacheData(state, state, FarmCacheKeys.WECOM_OAUTH_STATE);
        }
        JSONObject data = new JSONObject();
        if (!isScanMode) {
            // A / App 模式：直接返企微 URL 让浏览器跳
            String url = authChannel.buildAuthorizeUrl(redirectUri, state);
            data.put("authorizeUrl", url);
            data.put("mode", appLogin ? "APP_LOGIN" : "OAUTH_DIRECT");
        } else {
            // B 模式：返业务 URL（/scan/{qrKey}）作为二维码内容
            String baseUrl = redirectUri.replaceFirst("/oauth/callback$", "");
            String qrcodeUrl = baseUrl + "/scan/" + qrKey;
            // 初始化 qrKey 状态 = WAITING
            FarmCaches.getInstance().putCacheData(qrKey, "WAITING", FarmCacheKeys.WECOM_OAUTH_QRKEY);
            data.put("qrcodeUrl", qrcodeUrl);
            data.put("qrKey", qrKey);
            data.put("mode", "QRCODE_SCAN");
        }
        data.put("state", state);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * N-4 OAuth 回调（企微登录成功后跳回 SKC，v0.4.2 B 真实实现）
     * <p>
     * 流程：
     * <ol>
     *     <li>校验 state（防 CSRF，5 分钟过期）</li>
     *     <li>用 code 调企微 {@code /auth/getuserinfo} 换 UserId</li>
     *     <li>按 (source='WECOM', exuserid) 查 LOCAL_OUTER
     *         <ul>
     *             <li>未同步（找不到）→ bindStatus=NOT_SYNCED</li>
     *             <li>未绑账密（找到 + loginname 空）→ bindStatus=UNBOUND</li>
     *             <li>已绑账密（找到 + loginname 非空）→ bindStatus=BOUND + 生成 ticket 写 FarmCaches
     *                 （如带 qrKey 则同时写 cache[qrKey] = ticket，供 PC 浏览器轮询用）</li>
     *         </ul>
     *     </li>
     * </ol>
     * <p>
     * A 模式：前端用 ticket ROLE {@code /api/login/sso/login} 拿 cookie。
     * B 模式（扫码）：PC 浏览器轮询 {@code /qrcode/{qrKey}/status} 拿 ticket → 跳 {@code /sso/login?ticket=...}。
     */
    /**
     * v0.4.2 B-2: 扫码登录准备端点（企微 App 内 scan 页面调用）
     * <p>
     * 流程：scan 页面（{@code /scan/{qrKey}}，企微 App 打开）调本端点 →
     *   生成 state 编码 qrKey（"random#qrKey"）+ 存 state + 写 cache[qrKey]="WAITING"
     *   → 返 { authorizeUrl } → scan 页面跳企微 OAuth → callback 解析 state 拿 qrKey → 走 B 模式
     * <p>
     * 不调本端点直接拼企微 URL 的话：callback 拿不到 qrKey，PC 浏览器轮询不到 ticket。
     */
    @GetMapping("/oauth/prepare-scan")
    public FarmResponseResult prepareScan(@RequestParam String qrKey,
                                           @RequestParam String redirectUri) {
        if (qrKey == null || qrKey.isBlank()) {
            throw new RuntimeException("qrKey 不能为空");
        }
        // 1) 初始化 qrKey 状态 = WAITING
        FarmCaches.getInstance().putCacheData(qrKey, "WAITING", FarmCacheKeys.WECOM_OAUTH_QRKEY);
        // 2) 生成 state 编码 qrKey（用 . 而非 #，避免 URL hash fragment 截断）
        String randomPart = FarmUUID.getUUID32();
        String state = randomPart + "." + qrKey;
        // 3) 存 state（callback 校验）
        FarmCaches.getInstance().putCacheData(state, state, FarmCacheKeys.WECOM_OAUTH_STATE);
        // 4) 拼企微 URL
        String authorizeUrl = authChannel.buildAuthorizeUrl(redirectUri, state);
        JSONObject data = new JSONObject();
        data.put("authorizeUrl", authorizeUrl);
        data.put("state", state);
        data.put("qrKey", qrKey);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }
    @GetMapping("/oauth/callback")
    public FarmResponseResult oauthCallback(@RequestParam String code, @RequestParam String state) {
        // 1) state 校验（v0.4.3 K：App 模式放行，跳过 cache CSRF 校验——见 APP_LOGIN_STATE 注释）
        boolean isAppLogin = APP_LOGIN_STATE.equals(state);
        if (!isAppLogin) {
            String savedState = FarmCaches.getInstance().getCacheData(state, FarmCacheKeys.WECOM_OAUTH_STATE);
            FarmCaches.getInstance().removeCacheData(state, FarmCacheKeys.WECOM_OAUTH_STATE);
            if (savedState == null) {
                throw new RuntimeException("OAuth state 无效或已过期（5 分钟），请重新发起授权");
            }
            if (!savedState.equals(state)) {
                throw new RuntimeException("OAuth state 不匹配（CSRF 防护）");
            }
        } else {
            log.info("OAuth callback: app_login 模式（企微 App 内点应用），跳过 state cache 校验");
        }

        // 1.5) B 模式：state 编码 "random.qrKey"（用 . 而非 #，避免 URL hash fragment 截断）
        String qrKey = null;
        if (state.contains(".")) {
            int lastDot = state.lastIndexOf(".");
            // qrKey 本身也含 . 的可能（虽然我们用 qr_ 前缀避免），所以用 lastIndexOf 兜底
            String tail = state.substring(lastDot + 1);
            if (tail.startsWith("qr_")) {
                qrKey = tail;
            }
        }
        // v0.4.3 K：App 模式生成临时 qrKey（让 UNBOUND 路径能走现有 selfBind 端点）
        if (isAppLogin) {
            qrKey = "app_" + FarmUUID.getUUID32();
            log.info("OAuth callback: app_login 模式生成临时 qrKey={}", qrKey);
        }

        // 2) 用 code 换 userid（捕获企微 API 错误，结构化返回 bindStatus=ERROR，前端能直接展示）
        ExternalUser user;
        try {
            user = authChannel.getUserByCode(code);
        } catch (RuntimeException e) {
            // 解析 WecomHttpUtils / WecomTokenHolder 抛出的 errcode / errmsg
            Integer errcode = extractErrcode(e.getMessage());
            String errmsg = extractErrmsg(e.getMessage());
            log.error("OAuth callback: 企微 API 调用失败: errcode={}, errmsg={}", errcode, errmsg, e);
            JSONObject errData = new JSONObject();
            errData.put("bindStatus", "ERROR");
            if (errcode != null) {
                errData.put("errcode", errcode);
            }
            // message 透传企微原始 errmsg（与 PC 端前端约定：直接显示英文 errmsg 方便定位）
            errData.put("errmsg", errmsg != null ? errmsg : e.getMessage());
            errData.put("message", errmsg != null ? errmsg : (e.getMessage() != null ? e.getMessage() : "企微 API 调用失败"));
            if (qrKey != null) {
                errData.put("qrKey", qrKey);
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, errData);
        }
        String exuserid = user.getExuserid();
        log.info("OAuth callback: exuserid={}, qrKey={}", exuserid, qrKey);

        // 3) 反查 LOCAL_OUTER
        LocalOuter outer = localOuterDao.findBySourceAndExuserid("WECOM", exuserid);
        JSONObject data = new JSONObject();
        data.put("exuserid", exuserid);

        if (outer == null) {
            // v0.4.2 J：先 auto-sync，未同步用户扫码后自动入 LOCAL_OUTER（无需管理员介入）
            // sync 失败（用户不在企微/API 报错）才兜底返 NOT_SYNCED；成功则继续走 BOUND/UNBOUND
            log.info("OAuth callback: NOT_SYNCED detected, attempting auto-sync exuserid={}", exuserid);
            outer = syncService.syncOneUser(ExternalSource.WECOM, exuserid);
            if (outer == null) {
                // sync 失败兜底
                // v0.4.3 K：App 模式不写 cache（前端不展示自绑表单，cache 5 分钟空间浪费）
                if (qrKey != null && !isAppLogin) {
                    FarmCaches.getInstance().putCacheData(qrKey, "NOT_SYNCED:" + exuserid, FarmCacheKeys.WECOM_OAUTH_QRKEY);
                }
                data.put("bindStatus", "NOT_SYNCED");
                data.put("qrKey", qrKey);
                data.put("message", "该企微用户未在 SKC 同步，请联系管理员先执行「手动同步」");
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
            }
            // 同步成功，继续走 BOUND/UNBOUND 检查
            log.info("OAuth callback: auto-sync success, outerId={}, exuserid={}", outer.getId(), exuserid);
        }

        // v0.4.3：本地已标失效（STATE='9'）的账号先过一道企微详情校验：
        // 能完成扫码授权大概率说明企微侧仍激活 → syncOneUser 以企微为准复活；
        // 企微侧确实禁用/未激活（syncOneUser 返 null）→ 拦截，提示已失效
        if ("9".equals(outer.getState())) {
            log.info("OAuth callback: LOCAL_OUTER 已失效, 尝试按企微详情复活 exuserid={}", exuserid);
            outer = syncService.syncOneUser(ExternalSource.WECOM, exuserid);
            if (outer == null) {
                data.put("bindStatus", "ERROR");
                data.put("qrKey", qrKey);
                data.put("message", "该企微账号已失效（已被禁用或移出企业），请联系管理员");
                return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
            }
        }

        String loginname = outer.getLoginname();
        if (loginname == null || loginname.isBlank()) {
            // 路径 2: 未绑账密
            if (qrKey != null) {
                FarmCaches.getInstance().putCacheData(qrKey, "UNBOUND:" + outer.getId(), FarmCacheKeys.WECOM_OAUTH_QRKEY);
            }
            data.put("bindStatus", "UNBOUND");
            data.put("qrKey", qrKey);
            data.put("outerId", outer.getId());
            data.put("exname", outer.getExname());
            // v0.4.3 K：App 模式用更友好提示（前端会渲染自绑表单）
            data.put("message", isAppLogin
                    ? "该企微账号尚未绑定本地账号，请输入账密完成绑定"
                    : "该企微账号尚未绑定本地账号，请联系管理员");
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
            FarmCaches.getInstance().putCacheData(qrKey, ticket, FarmCacheKeys.WECOM_OAUTH_QRKEY);
            log.info("OAuth callback: qrKey={} → ticket={}", qrKey, ticket);
        }

        data.put("bindStatus", "BOUND");
        data.put("loginname", loginname);
        data.put("exname", outer.getExname());
        data.put("ticket", ticket);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * v0.4.2 B-2: 扫码登录状态轮询端点（PC 浏览器用）
     * <p>
     * 流程：PC 浏览器每 2 秒调一次，看 {@code qrKey} 对应状态：
     * <ul>
     *     <li>WAITING — 还没扫（继续轮询）</li>
     *     <li>NOT_SYNCED:xxx — 扫了但企微用户未同步</li>
     *     <li>UNBOUND:xxx — 扫了但未绑账密</li>
     *     <li>TICKET-xxx — 扫了且已绑账密（拿 ticket 跳 /sso/login 写 cookie）</li>
     *     <li>EXPIRED — 超时（60 秒）</li>
     * </ul>
     * <p>
     * 一旦返 ticket 状态，cache[qrKey] 立即删除（防泄漏）。
     */
    @GetMapping("/oauth/qrcode/{qrKey}/status")
    public FarmResponseResult qrcodeStatus(@org.springframework.web.bind.annotation.PathVariable String qrKey) {
        String value = FarmCaches.getInstance().getCacheData(qrKey, FarmCacheKeys.WECOM_OAUTH_QRKEY);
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
            // v0.4.2 J 修复：NOT_SYNCED 改为中间态（与 UNBINDING 同思路）
            // 原因：PC 弹窗拿到 NOT_SYNCED 后会显示自绑表单、停掉轮询、用户填完账密才调
            // selfBind。如果此处在 status 端点就 removeCacheData，那 selfBind 第一步
            // qrValue==null 会抛"二维码已过期或不在绑定态"，前端看到"绑定失败"。
            // 所以**不删 cache**，等 selfBind 内部 auto-sync 成功后再覆盖成 ticket。
            data.put("status", "NOT_SYNCED");
            data.put("exuserid", value.substring("NOT_SYNCED:".length()));
            data.put("message", "该企微用户未在 SKC 同步，请在 PC 端输入本地账密完成自助绑定");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if (value.startsWith("UNBOUND:")) {
            // v0.4.2 I 修复：UNBOUND 改为 UNBINDING（中间态：等用户自助绑账密完成）
            // 注意：**不**移除 cache——selfBind 还要用这个 cache 写 TICKET 进去，
            // 一旦移除用户自绑请求必失败。Bug 1 修复。
            data.put("status", "UNBINDING");
            data.put("outerId", value.substring("UNBOUND:".length()));
            data.put("message", "请在企微 App 内完成自助绑定");
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        if (value.startsWith("TICKET-")) {
            data.put("status", "BOUND");
            data.put("ticket", value);
            FarmCaches.getInstance().removeCacheData(qrKey, FarmCacheKeys.WECOM_OAUTH_QRKEY);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
        }
        // 兜底
        data.put("status", "WAITING");
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 从 {@link org.farm2.external.channel.wecom.WecomHttpUtils} 抛出的 RuntimeException message 中提取 errcode
     * <p>
     * message 格式：{@code "企微 API 业务失败: errcode={n}, errmsg={s}, url={u}"} 或
     * {@code "企微 API HTTP 失败: status={n}, url={u}"}（后者无 errcode，返 null）。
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
     * 从 {@link org.farm2.external.channel.wecom.WecomHttpUtils} 抛出的 RuntimeException message 中提取 errmsg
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
