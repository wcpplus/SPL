package org.farm2.external.service;

import org.farm2.external.enums.ExternalSource;
import org.farm2.luser.domain.LocalOuter;

/**
 * 外部系统同步 Service 接口
 * <p>
 * v0.4.1 5 个核心功能的 Service 层入口：
 * <ul>
 *     <li>N-1 手动同步部门（{@link #syncOrgs(ExternalSource)}）</li>
 *     <li>N-2 手动同步人员（{@link #syncUsers(ExternalSource)}）</li>
 *     <li>N-3 外部用户菜单中"绑定本地账号"（{@link #bindLoginname(String, String)}）</li>
 *     <li>v0.4.2 I：企微扫码登录用户自助绑定（{@link #selfBindLoginname(String, String, String, String)}）</li>
 *     <li>v0.4.2 J：扫码登录时按需自动同步单个用户（{@link #syncOneUser(ExternalSource, String)}）</li>
 * </ul>
 * N-4 OAuth 授权走 {@link org.farm2.external.channel.AuthChannel}，不在本接口范围。
 *
 * @author wecom-integration 2026-08-29
 */
public interface ExternalSyncServiceInter {

    /**
     * 同步部门（v0.4.1 N-1）
     * <p>
     * 拉取外部系统部门列表，按 (SOURCE, CODE) 去重后写入 LOCAL_ORG。
     */
    SyncResult syncOrgs(ExternalSource source);

    /**
     * 同步人员（v0.4.1 N-2）
     * <p>
     * 拉取外部系统人员列表，按 (SOURCE, EXUSERID) 去重后写入 LOCAL_OUTER。
     * <strong>不</strong>自动建 LOCAL_USER（v0.4.1 ADR D5），LOGINNAME 留空待管理员手动绑定。
     * <p>
     * v0.4.3 起：对已绑 LOGINNAME 的外部账号，同步时把对应 LOCAL_USER.ORGID 强制对齐到
     * 企微部门对应的本地组织（{@code LOCAL_ORG.CODE = "WECOM_<exdeptid>"}，覆盖式；
     * 部门未同步则跳过）。
     * <p>
     * v0.4.3 起 STATE 语义（二值）：{@code 1}=正常（企微已激活）、{@code 9}=已失效
     * （企微已删除/退出企业/禁用/未激活，统一口径）。同步只入库已激活成员；
     * 整批拉取完全成功时，把"本地正常但本次不在企微激活集合"的记录批量置 {@code 9}
     * （PARTIAL 不执行，防 API 抖动误标）；下次同步重新出现的失效记录自动复活回 {@code 1}。
     * STATE='9' 的记录禁止扫码登录、管理员绑定与自助绑定。
     */
    SyncResult syncUsers(ExternalSource source);

    /**
     * 管理员手动绑定外部账号到本地账号（v0.4.1 N-3）
     * <p>
     * v0.4.3 起：绑定成功后立即把该用户挂载到企微部门对应的本地组织（覆盖式对齐；
     * 部门未同步则跳过）。
     *
     * @param outerId  LOCAL_OUTER 主键 ID
     * @param loginname LOCAL_USER.LOGINNAME（v0.4.1 ADR D4：LOGINNAME 关联）
     */
    void bindLoginname(String outerId, String loginname);

    /**
     * v0.4.2 I：企微用户扫码登录时自助绑定本地账号
     * <p>
     * 流程（详见 {@code ExternalSyncServiceImpl#selfBindLoginname}）：
     * <ol>
     *     <li>校验 qrKey（必须处于 "UNBOUND:{outerId}" 中间态，5 分钟 TTL）</li>
     *     <li>失败次数检查（每 exuserId 3 次错锁 5 分钟，防爆破）</li>
     *     <li>查 LOCAL_USER + 双 SHA256 密码校验（与 /api/login/auth 同款）</li>
     *     <li>改 LOCAL_OUTER.loginname → 写 cache[qrKey] = ticket</li>
     *     <li>PC 浏览器原本就在 2s 轮询 /qrcode/{qrKey}/status，命中 BOUND → 走 /sso/login</li>
     * </ol>
     *
     * @param qrKey    扫码登录中间态 key（callback 阶段写入）
     * @param loginname 要绑定的本地用户登录名
     * @param code     /api/login/info 返回的 webcode.code（用于服务端 getSaltByCode）
     * @param password 客户端编码后的 webPassword（双 SHA256 哈希）
     * @return 登录 ticket（写 cache 后同时返回，便于前端跳转 /sso/login 写 cookie）
     */
    String selfBindLoginname(String qrKey, String loginname, String code, String password);

    /**
     * v0.4.3：多渠道自助绑定本地账号（企微 / 钉钉共用一套自绑语义）
     * <p>
     * 与 {@link #selfBindLoginname(String, String, String, String)} 流程完全同构，差别仅在
     * <b>渠道相关的 cache 命名空间</b>：qrKey 状态与失败计数按渠道隔离，避免两个渠道的
     * qrKey / 失败计数互相污染。
     * <p>
     * 渠道差异：
     * <ul>
     *     <li>企微（WECOM）：qrKey 状态用 {@code WECOM_OAUTH_QRKEY}，失败计数用 {@code WECOM_SELF_BIND_FAIL}；
     *         LOCAL_OUTER 不存在时可在 callback 阶段按需 auto-sync（{@code syncOneUser}）</li>
     *     <li>钉钉（DINGTALK）：qrKey 状态用 {@code DINGTALK_OAUTH_QRKEY}，失败计数用 {@code DINGTALK_SELF_BIND_FAIL}；
     *         <b>不做</b> auto-sync——钉钉用户数据由 openplatform 统一同步（{@code /api/openplatform/pull/DINGTALK}），
     *         本模块不再重复实现一套钉钉取数</li>
     * </ul>
     *
     * @param source    外部渠道（{@link ExternalSource#WECOM} / {@link ExternalSource#DINGTALK}）
     * @param qrKey     扫码登录中间态 key（callback 阶段写入）
     * @param loginname 要绑定的本地用户登录名
     * @param code      /api/login/info 返回的 webcode.code（用于服务端 getSaltByCode）
     * @param password  客户端编码后的 webPassword（双 SHA256 哈希）
     * @return 登录 ticket（写 cache 后同时返回，便于前端跳转 /sso/login 写 cookie）
     */
    String selfBindLoginname(ExternalSource source, String qrKey, String loginname, String code, String password);

    /**
     * v0.4.2 J：按 exuserid 同步单个外部用户到 LOCAL_OUTER
     * <p>
     * 用于 callback 检测到 LOCAL_OUTER 没记录时，按需拉一次企微用户详情并写入本地。
     * 与 {@link #syncUsers(ExternalSource)} 全员拉取不同，{@code syncOneUser} 只调
     * {@code /cgi-bin/user/get} 拿一个用户，**不**同步部门 LOCAL_ORG。
     * <p>
     * 返回值语义：
     * <ul>
     *     <li>非 null：同步成功（含"已存在"双检命中；v0.4.3 起若已存在记录为 STATE='9'
     *         而企微侧当前激活，会顺带复活回 '1'），调用方可继续走 BOUND/UNBOUND 检查</li>
     *     <li>null：同步失败（用户不在企微/API 报错/超时/参数异常；v0.4.3 起含企微禁用/未激活），
     *         调用方应返 NOT_SYNCED 兜底</li>
     * </ul>
     *
     * @param source   外部系统类型（v0.4.2 J 仅支持 WECOM）
     * @param exuserid 企微 userid（已在 callback 阶段由 getUserByCode 验证合法）
     * @return 同步后的 LOCAL_OUTER（含 ID 可用于 cache 写 UNBOUND 标记），失败返 null
     */
    LocalOuter syncOneUser(ExternalSource source, String exuserid);
}
