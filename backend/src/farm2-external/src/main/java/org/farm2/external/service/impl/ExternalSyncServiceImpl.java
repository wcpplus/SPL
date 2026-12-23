package org.farm2.external.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.external.channel.dto.ExternalOrg;
import org.farm2.external.channel.dto.ExternalUser;
import org.farm2.external.channel.dto.PageResult;
import org.farm2.external.channel.wecom.WecomOrgChannel;
import org.farm2.external.channel.wecom.WecomUserChannel;
import org.farm2.external.enums.ExternalSource;
import org.farm2.external.service.ExternalSyncServiceInter;
import org.farm2.external.service.SyncResult;
import org.farm2.luser.dao.LocalOuterDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalOuter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 外部系统同步 Service 异步实现（v0.4.1）
 * <p>
 * 接口签名保持兼容（{@code syncOrgs(s) / syncUsers(s) / bindLoginname(o,l)}），
 * 但 syncOrgs/syncUsers 改为"立即返回 STARTED + processKey"模式：
 * <ol>
 *     <li>同步方法生成 processKey → 写初始进度 → 启动异步线程</li>
 *     <li>立即返回 {@code SyncResult{status=STARTED, processKey}}</li>
 *     <li>前端识别 STARTED 后轮询 {@code /api/process/stream?key=processKey&type=SYNC_WECOM}</li>
 *     <li>异步线程：拉外部系统数据 → 写本地表 → 循环更新进度 → 完成 setProcessEnd + emit(SYNC)</li>
 * </ol>
 *
 * @author wecom-integration 2026-08-29
 */
@Service
@Slf4j
public class ExternalSyncServiceImpl implements ExternalSyncServiceInter {

    /** v0.4.1 v1 已支持的渠道白名单（v1.1 加 DINGTALK / FEISHU 时改这里） */
    private static final Set<ExternalSource> SUPPORTED_SOURCES = EnumSet.of(ExternalSource.WECOM);

    /** 企微 /cgi-bin/user/list 一次性返回所有成员，本类一页拉完 */
    private static final int USER_PAGE_SIZE = 10000;

    /**
     * v0.4.2 D：多级部门递归深度上限
     * <p>
     * 防御企微误配"无限子部门"导致堆栈爆 / 卡死；正常企业层级 ≤ 5 足够。
     * 超过则该分支停拉，记 WARN 日志，不影响其他分支。
     */
    private static final int MAX_ORG_DEPTH = 5;

    @Autowired
    private WecomOrgChannel wecomOrgChannel;
    @Autowired
    private WecomUserChannel wecomUserChannel;
    /** 跨模块 Service 调用（写 LOCAL_ORG 走 farm2-auth（原 farm2-local-user）的 Service，保持分层正确） */
    @Autowired
    private LocalOrgServiceInter localOrgServiceInter;
    @Autowired
    private LocalUserServiceInter localUserServiceInter;
    @Autowired
    private LocalOuterDao localOuterDao;

    @Override
    public SyncResult syncOrgs(ExternalSource source) {
        validateSource(source);
        String processKey = "org_" + FarmUUID.getUUID32();
        FarmProcessUtils.setProcess(processKey, FarmProcessTypeEnum.SYNC_WECOM, 1, "开始同步部门...");

        // v0.4.1 修复：主线程拿用户传进 new Thread（异步线程不继承 ThreadLocal）
        FarmUserContext mainUser = currentUser();
        new Thread(() -> doSyncOrgs(processKey, mainUser), "wecom-sync-orgs-" + processKey).start();

        SyncResult result = new SyncResult();
        result.setStatus("STARTED");
        result.setProcessKey(processKey);
        result.setStartTime(System.currentTimeMillis());
        return result;
    }

    private void doSyncOrgs(String processKey, FarmUserContext user) {
        SyncResult r = new SyncResult();
        r.setStartTime(System.currentTimeMillis());
        try {
            // 1) 递归拉全树（v0.4.2 D：取代 v0.4.1 的"只拉根"）
            Map<String, ExternalOrg> allOrgs = new LinkedHashMap<>();
            collectAllOrgs(null, 0, allOrgs);
            r.setTotal(allOrgs.size());
            if (allOrgs.isEmpty()) {
                r.setStatus("SUCCESS");
                return;
            }

            // 2) 拓扑排序：父先于子（保证 insert 顺序稳定）
            List<ExternalOrg> sorted = sortByDepth(allOrgs);

            // 3) 第一轮：insert / update（parentid 暂存 null，依赖第二轮回写）
            Map<String, String> exdeptidToLocalId = new HashMap<>(sorted.size() * 2);
            int idx = 0;
            for (ExternalOrg ext : sorted) {
                idx++;
                int percent = Math.max(1, idx * 100 / sorted.size());
                int depth = depthOf(ext, allOrgs);
                FarmProcessUtils.setProcess(processKey, FarmProcessTypeEnum.SYNC_WECOM, percent,
                        "同步部门 L" + depth + " " + idx + "/" + sorted.size() + ": " + ext.getName());
                try {
                    String code = "WECOM_" + ext.getExdeptid();
                    LocalOrg existing = localOrgServiceInter.getLocalOrgByCode(code);
                    LocalOrg target;
                    if (existing == null) {
                        // 插入：CODE = "WECOM_<exdeptid>"，SOURCE = "WECOM"（v0.4.1 ADR D6）
                        target = new LocalOrg();
                        target.setCode(code);
                        target.setName(ext.getName());
                        target.setSource("WECOM");
                        // v0.4.1 修复：手动填 audit 字段（绕开 service 内部 null user）
                        String userKey = user != null ? user.getLoginname() : "wecom-sync-anonymous";
                        target.setEuserkey(userKey);
                        target.setCuserkey(userKey);
                        localOrgServiceInter.insertLocalOrgEntity(target);
                        r.setInserted(r.getInserted() + 1);
                    } else if ("WECOM".equals(existing.getSource())) {
                        // 存在 + WECOM 来源：更新 name
                        existing.setName(ext.getName());
                        localOrgServiceInter.editLocalOrgEntity(existing);
                        target = existing;
                        r.setUpdated(r.getUpdated() + 1);
                    } else {
                        // 存在 + 非 WECOM 来源（如 LOCAL）：跳过（CODE 锁定 SOURCE，不允许改）
                        r.getErrors().add("部门 " + code + " SOURCE=" + existing.getSource() + " 跳过");
                        r.setSkipped(r.getSkipped() + 1);
                        continue;
                    }
                    exdeptidToLocalId.put(ext.getExdeptid(), target.getId());
                } catch (Exception e) {
                    log.warn("部门 {} 同步失败: {}", ext.getExdeptid(), e.getMessage());
                    r.getErrors().add("部门 " + ext.getExdeptid() + " 失败: " + e.getMessage());
                }
            }

            // 4) 第二轮：回写 parentid（父先于子已保证父 LocalOrg.id 在 Map 中）
            int linked = 0;
            int linkSkipped = 0;
            for (ExternalOrg ext : sorted) {
                if (ext.getParentExdeptid() == null) {
                    continue;  // 根部门无父
                }
                String localId = exdeptidToLocalId.get(ext.getExdeptid());
                if (localId == null) {
                    continue;  // 跳过的部门
                }
                String parentExdeptid = ext.getParentExdeptid();
                String parentLocalId = exdeptidToLocalId.get(parentExdeptid);
                if (parentLocalId == null) {
                    // D3 决策：父不在 Map（被跳过/异常）→ 挂到已知最根祖先
                    String rootEx = findRootExdeptid(ext, allOrgs);
                    parentLocalId = rootEx == null ? null : exdeptidToLocalId.get(rootEx);
                    if (parentLocalId == null) {
                        log.warn("doSyncOrgs: 部门 {} 父 {} 找不到本地映射，跳过 parentid 回写", ext.getExdeptid(), parentExdeptid);
                        linkSkipped++;
                        continue;
                    }
                }
                LocalOrg org = localOrgServiceInter.getLocalOrgById(localId);
                if (org != null && !parentLocalId.equals(org.getParentid())) {
                    org.setParentid(parentLocalId);
                    localOrgServiceInter.editLocalOrgEntity(org);
                    // editLocalOrgEntity 不会自动重算 treecode（已知项目约定），需显式刷
                    localOrgServiceInter.rebuildTreeCode(localId);
                    linked++;
                }
            }
            log.info("doSyncOrgs: parentid 回写完毕, linked={}, skipped={}", linked, linkSkipped);

            r.setStatus(r.getErrors().isEmpty() ? "SUCCESS" : "PARTIAL");
        } catch (Exception e) {
            log.error("syncOrgs 整体失败", e);
            r.getErrors().add(e.getMessage());
            r.setStatus("FAIL");
        } finally {
            r.setEndTime(System.currentTimeMillis());
            FarmProcessUtils.setProcessEnd(processKey, FarmProcessTypeEnum.SYNC_WECOM,
                    "完成 " + r.getTotal() + " 个部门, 新增 " + r.getInserted() + ", 更新 " + r.getUpdated()
                            + ", 跳过 " + r.getSkipped() + ", 失败 " + r.getErrors().size()
                            + " (耗时 " + r.getDurationMs() + "ms)");
            Farm2Events.builder(F2EObjectT.USER, processKey, F2EActionT.SYNC).operator(user).emit();
        }
    }

    /**
     * v0.4.2 D：递归拉企微部门树到 {@code out}（LinkedHashMap 保留插入序）
     * <p>
     * 深度上限 {@link #MAX_ORG_DEPTH}：防企微误配"无限子部门"导致堆栈爆。
     * 超过则记 WARN 不再下钻，不抛错。
     * <p>
     * 防环：若 exdeptid 已在 Map 中（异常配置的循环引用）则跳过。
     *
     * @param parentExdeptid 父部门外部 ID；null = 根
     * @param depth          当前递归深度（根=0）
     * @param out            输出 Map（exdeptid → ExternalOrg）
     */
    private void collectAllOrgs(String parentExdeptid, int depth, Map<String, ExternalOrg> out) {
        if (depth > MAX_ORG_DEPTH) {
            log.warn("collectAllOrgs: 超过最大深度 {}, parent={}，停止下钻", MAX_ORG_DEPTH, parentExdeptid);
            return;
        }
        List<ExternalOrg> subs;
        try {
            subs = wecomOrgChannel.listSubOrgs(parentExdeptid);
        } catch (Exception e) {
            log.warn("collectAllOrgs: 拉子部门失败, parent={}, err={}", parentExdeptid, e.getMessage());
            return;
        }
        for (ExternalOrg org : subs) {
            if (out.containsKey(org.getExdeptid())) {
                log.warn("collectAllOrgs: 检测到循环引用, exdeptid={}", org.getExdeptid());
                continue;
            }
            out.put(org.getExdeptid(), org);
            collectAllOrgs(org.getExdeptid(), depth + 1, out);
        }
    }

    /**
     * v0.4.2 D：拓扑排序（父先于子）<br>
     * 算法：先算每个 exdeptid 在树中的深度（0=根），按深度升序排，深度相同的按 exdeptid 字典序。
     * <p>
     * 这是稳定排序的近似：依赖父先于子的拓扑序保证 insert 顺序。
     * 对单父多子的企业部门树足够。
     */
    private List<ExternalOrg> sortByDepth(Map<String, ExternalOrg> all) {
        Map<String, Integer> depthMap = new HashMap<>(all.size() * 2);
        for (ExternalOrg org : all.values()) {
            int d = 0;
            String p = org.getParentExdeptid();
            // 防环：已算过直接用
            while (p != null && !depthMap.containsKey(p)) {
                ExternalOrg parent = all.get(p);
                if (parent == null) break;
                d++;
                if (d > MAX_ORG_DEPTH + 1) {
                    log.warn("sortByDepth: 检测到异常深度链, exdeptid={}", org.getExdeptid());
                    break;
                }
                p = parent.getParentExdeptid();
            }
            if (p != null && depthMap.containsKey(p)) {
                d += depthMap.get(p) + 1;
            }
            depthMap.put(org.getExdeptid(), d);
        }
        return all.values().stream()
                .sorted(Comparator
                        .<ExternalOrg>comparingInt(o -> depthMap.getOrDefault(o.getExdeptid(), 0))
                        .thenComparing(ExternalOrg::getExdeptid))
                .collect(Collectors.toList());
    }

    /**
     * v0.4.2 D：算一个部门在树中的深度（根=0）
     */
    private int depthOf(ExternalOrg org, Map<String, ExternalOrg> all) {
        int d = 0;
        String p = org.getParentExdeptid();
        int safety = 0;
        while (p != null && all.containsKey(p) && safety++ < MAX_ORG_DEPTH + 2) {
            d++;
            p = all.get(p).getParentExdeptid();
        }
        return d;
    }

    /**
     * v0.4.2 D：找 org 已知最根祖先 exdeptid（D3 决策：父不在 Map 时回退到此值）
     * <p>
     * 沿 parentExdeptid 链向上，直到父不在 Map 为止，返回最后一个有父的 exdeptid。
     * safety 限制：防意外死循环。
     */
    private String findRootExdeptid(ExternalOrg org, Map<String, ExternalOrg> all) {
        String cur = org.getParentExdeptid();
        String last = null;
        int safety = 0;
        while (cur != null && all.containsKey(cur) && safety++ < MAX_ORG_DEPTH + 2) {
            last = cur;
            cur = all.get(cur).getParentExdeptid();
        }
        return last;
    }

    @Override
    public SyncResult syncUsers(ExternalSource source) {
        validateSource(source);
        String processKey = "user_" + FarmUUID.getUUID32();
        FarmProcessUtils.setProcess(processKey, FarmProcessTypeEnum.SYNC_WECOM, 1, "开始同步成员...");

        // v0.4.1 修复：主线程拿用户传进 new Thread
        FarmUserContext mainUser = currentUser();
        new Thread(() -> doSyncUsers(processKey, mainUser), "wecom-sync-users-" + processKey).start();

        SyncResult result = new SyncResult();
        result.setStatus("STARTED");
        result.setProcessKey(processKey);
        result.setStartTime(System.currentTimeMillis());
        return result;
    }

    private void doSyncUsers(String processKey, FarmUserContext user) {
        SyncResult r = new SyncResult();
        r.setStartTime(System.currentTimeMillis());
        try {
            // 企微 /cgi-bin/user/list 一次性返回所有成员（含手机/邮箱），offset=0 + limit=大值一页拉完
            PageResult<ExternalUser> page = wecomUserChannel.listUsers(null, 0, USER_PAGE_SIZE);
            List<ExternalUser> users = page.getItems();
            r.setTotal(users == null ? 0 : users.size());
            int idx = 0;
            int total = Math.max(1, users == null ? 0 : users.size());
            // v0.4.3：本次拉到的"已激活"成员集合（企微 status=1）。
            // 企微禁用(2)/未激活(4) 与"查无此人"统一视为失效，在循环结束后批量置 STATE='9'
            Set<String> activeExuserIds = new HashSet<>();
            if (users != null) {
                for (ExternalUser ext : users) {
                    idx++;
                    int percent = Math.max(1, idx * 100 / total);
                    FarmProcessUtils.setProcess(processKey, FarmProcessTypeEnum.SYNC_WECOM, percent,
                            "同步成员 " + idx + "/" + users.size() + ": " + ext.getName());
                    // v0.4.3：非激活成员不入库（新面孔直接跳过；老记录由最后的批量置失效环节统一处理）
                    if (ext.getStatus() != null && !"1".equals(ext.getStatus())) {
                        r.setSkipped(r.getSkipped() + 1);
                        continue;
                    }
                    activeExuserIds.add(ext.getExuserid());
                    try {
                        LocalOuter existing = localOuterDao.findBySourceAndExuserid("WECOM", ext.getExuserid());
                        if (existing == null) {
                            // 插入：SOURCE='WECOM' + exuserid + exdeptid + exname；loginname 留空（管理员手动绑）
                            LocalOuter outer = new LocalOuter();
                            outer.setSource("WECOM");
                            outer.setExuserid(ext.getExuserid());
                            outer.setExdeptid(ext.getExdeptid());
                            outer.setExname(ext.getName());
                            outer.setState("1");
                            FarmDbFields.initInsertBean(outer, user);
                            localOuterDao.insert(outer);
                            r.setInserted(r.getInserted() + 1);
                        } else {
                            // 存在：更新 exname/exdeptid（loginname 不动，保留管理员手动绑的关联）
                            existing.setExdeptid(ext.getExdeptid());
                            existing.setExname(ext.getName());
                            // v0.4.3：复活——上次被标失效的成员本次又在企微激活列表中出现
                            if ("9".equals(existing.getState())) {
                                existing.setState("1");
                                log.info("doSyncUsers: 成员 {} 复活（失效→正常）", ext.getExuserid());
                            }
                            FarmDbFields.initUpdateBean(existing, user);
                            localOuterDao.update(existing);
                            r.setUpdated(r.getUpdated() + 1);
                            // v0.4.3：已绑账密的用户挂载到企微部门对应组织（覆盖式对齐）
                            if (existing.getLoginname() != null && !existing.getLoginname().isBlank()) {
                                try {
                                    attachUserToOrg(ExternalSource.WECOM, existing.getLoginname(), ext.getExdeptid(), user);
                                } catch (Exception e) {
                                    // 挂载失败不影响外部账号本身的同步结果，单独记错误
                                    log.warn("成员 {} 挂载组织失败: {}", ext.getExuserid(), e.getMessage());
                                    r.getErrors().add("成员 " + ext.getExuserid() + " 挂载组织失败: " + e.getMessage());
                                }
                            }
                        }
                    } catch (Exception e) {
                        log.warn("成员 {} 同步失败: {}", ext.getExuserid(), e.getMessage());
                        r.getErrors().add("成员 " + ext.getExuserid() + " 失败: " + e.getMessage());
                    }
                }
            }
            // v0.4.3：批量置失效——把"本地正常但本次不在企微激活集合里"的记录置 STATE='9'
            // 安全闸：仅当整批拉取完全成功（无行级错误且真的拉到人）才执行，
            // 否则 PARTIAL/空结果（企微 API 抖动、token 失效）会大面积误标失效
            if (r.getErrors().isEmpty() && r.getTotal() > 0) {
                r.setInvalidated(invalidateMissingActives(activeExuserIds, user));
            } else if (r.getTotal() > 0) {
                log.warn("doSyncUsers: 本次同步存在行级错误（{} 条），跳过失效标记，防误标", r.getErrors().size());
            }
            r.setStatus(r.getErrors().isEmpty() ? "SUCCESS" : "PARTIAL");
        } catch (Exception e) {
            log.error("syncUsers 整体失败", e);
            r.getErrors().add(e.getMessage());
            r.setStatus("FAIL");
        } finally {
            r.setEndTime(System.currentTimeMillis());
            FarmProcessUtils.setProcessEnd(processKey, FarmProcessTypeEnum.SYNC_WECOM,
                    "完成 " + r.getTotal() + " 个成员, 新增 " + r.getInserted() + ", 更新 " + r.getUpdated()
                            + ", 跳过 " + r.getSkipped() + ", 失效 " + r.getInvalidated()
                            + ", 失败 " + r.getErrors().size()
                            + " (耗时 " + r.getDurationMs() + "ms)");
            Farm2Events.builder(F2EObjectT.USER, processKey, F2EActionT.SYNC).operator(user).emit();
        }
    }

    @Override
    @Transactional
    public void bindLoginname(String outerId, String loginname) {
        // 完整可写：LOCAL_OUTER 更新 LOGINNAME
        LocalOuter outer = localOuterDao.findById(outerId);
        if (outer == null) {
            throw new FarmAppException(I18n.msg("外部账号不存在:?", outerId));
        }
        // v0.4.3：失效账号（企微侧已删除/禁用/未激活）一律禁止绑定/改绑
        if ("9".equals(outer.getState())) {
            throw new FarmAppException(I18n.msg("该外部账号已失效（企微侧已删除或禁用），不能绑定"));
        }
        if (loginname == null || loginname.isBlank()) {
            throw new FarmAppException(I18n.msg("登录名不能为空"));
        }
        // v0.4.2 I：补 TODO，校验 loginname 在 LOCAL_USER 中存在（与 selfBindLoginname 一致）
        if (localUserServiceInter.getLocalUserByLoginName(loginname) == null) {
            throw new FarmAppException(I18n.msg("本地用户不存在:?", loginname));
        }
        outer.setLoginname(loginname);
        FarmDbFields.initUpdateBean(outer, currentUser());
        localOuterDao.update(outer);
        // v0.4.3：绑定后立即把用户挂载到企微部门对应组织（覆盖式对齐）
        attachUserToOrg(sourceOf(outer), loginname, outer.getExdeptid(), currentUser());
        log.info("ExternalOuter bindLoginname: outerId={}, loginname={}", outerId, loginname);
    }

    /**
     * v0.4.3：把已绑账密的外部账号对应本地用户挂载到外部渠道部门对应的本地组织
     * <p>
     * 规则（产品确认 2026-09-16）：
     * <ul>
     *     <li><b>允许覆盖</b>：用户原组织与企微不一致时强制对齐（覆盖 LOCAL_USER.ORGID），
     *         目的是与企业微信组织架构保持一致</li>
     *     <li><b>部门未同步则跳过</b>：{@code LOCAL_ORG.CODE = "{SOURCE}_<exdeptid>"} 找不到时
     *         不挂载、不报错（部门由 syncOrgs 负责，可能尚未执行）</li>
     * </ul>
     * 复用 {@code LocalUserServiceInter#editLocalUserOrgid}（轻量更新，不改用户类型和状态）。
     *
     * @param loginname 已绑定的本地用户登录名
     * @param source    外部渠道（决定 LOCAL_ORG.CODE 前缀：WECOM_ / DINGTALK_）
     * @param exdeptid  外部部门 ID（LOCAL_OUTER.EXDEPTID）
     * @param opUser    操作人（audit 字段；匿名场景传合成 user 或 null）
     */
    private void attachUserToOrg(ExternalSource source, String loginname, String exdeptid, FarmUserContext opUser) {
        if (loginname == null || loginname.isBlank() || exdeptid == null || exdeptid.isBlank()) {
            return;
        }
        // LOCAL_ORG.CODE 格式 = "{SOURCE}_{exdeptid}"（企微 WECOM_xxx / 钉钉 DINGTALK_xxx）
        String orgCode = (source == null ? ExternalSource.WECOM : source).name() + "_" + exdeptid;
        LocalOrg org = localOrgServiceInter.getLocalOrgByCode(orgCode);
        if (org == null) {
            log.info("attachUserToOrg: 部门 {} 未同步，跳过 loginname={}", orgCode, loginname);
            return;
        }
        localUserServiceInter.editLocalUserOrgid(loginname, org.getId(), opUser);
    }

    /**
     * 从 LOCAL_OUTER.SOURCE 反推渠道枚举（历史数据里 SOURCE 可能非枚举值，兼容回落企微）
     */
    private ExternalSource sourceOf(LocalOuter outer) {
        if (outer == null || outer.getSource() == null || outer.getSource().isBlank()) {
            return ExternalSource.WECOM;
        }
        try {
            return ExternalSource.valueOf(outer.getSource().trim());
        } catch (IllegalArgumentException e) {
            return ExternalSource.WECOM;
        }
    }

    /**
     * v0.4.3：批量置失效——本地 STATE='1' 但本次不在企微激活集合里的记录置 STATE='9'
     * <p>
     * 覆盖两种场景（语义统一为"该外部身份当前不能用于登录/绑定 SKC"）：
     * <ul>
     *     <li>企微侧已删除/退出企业（user/list 查无此人）</li>
     *     <li>企微侧已禁用/未激活（user/list 里有但 status≠1，本次未入活跃集合）</li>
     * </ul>
     * 调用方须保证仅在整批拉取完全成功时调用（防 API 抖动大面积误标）。
     * 失效记录保留 LOGINNAME 绑定关系，企微侧恢复激活后下次同步自动复活（STATE 回 '1'）。
     *
     * @param activeExuserIds 本次同步拉到的已激活成员 exuserid 集合
     * @param user            操作人（audit 字段）
     * @return 本次置为失效的条数
     */
    private int invalidateMissingActives(Set<String> activeExuserIds, FarmUserContext user) {
        List<LocalOuter> currents = localOuterDao.findActiveBySource("WECOM");
        int n = 0;
        for (LocalOuter o : currents) {
            if (activeExuserIds.contains(o.getExuserid())) {
                continue;
            }
            o.setState("9");
            FarmDbFields.initUpdateBean(o, user);
            localOuterDao.update(o);
            n++;
            log.info("invalidateMissingActives: {} ({}) 置为已失效", o.getExuserid(), o.getExname());
        }
        return n;
    }

    /**
     * v0.4.2 I：企微用户扫码登录时自助绑定本地账号
     * <p>
     * 流程（与 {@code WecomController.oauthCallback} 的 BOUND 分支尾段同构）：
     * <ol>
     *     <li>校验 {@code qrKey} 必须处于 {@code "UNBOUND:{outerId}"} 中间态
     *         （保证本次请求来自"未绑 → 自助绑"路径，杜绝 CSRF/劫持）</li>
     *     <li>每 exuserId 3 次错锁 5 分钟（防爆破；key 隔离避免与他人互锁）</li>
     *     <li>查 LOCAL_USER + 双 SHA256 密码校验（与 {@code /api/login/auth} 同款）</li>
     *     <li>改 LOCAL_OUTER.loginname + 写 cache[qrKey] = ticket</li>
     *     <li>PC 浏览器 2s 轮询命中 BOUND → 走 {@code /sso/login} 写 cookie → 进首页</li>
     * </ol>
     * <p>
     * <b>关于"覆盖已绑"防御</b>：cache 校验已经保证只接受 UNBOUND 中间态的 qrKey，
     * 所以进入本方法时 LOCAL_OUTER 必然处于"未绑账密"状态（callback 阶段已校验），
     * 无需在方法内再做"已绑禁止覆盖"检查（参见 v0.4.2 I 设计评审结论）。
     *
     * @return 登录 ticket（写 cache 后返回值，前端可用于跳转 /sso/login 写 cookie）
     */
    @Override
    @Transactional
    public String selfBindLoginname(String qrKey, String loginname, String code, String password) {
        // 企微渠道的历史签名，向后兼容（等价于 source=WECOM）
        return selfBindLoginname(ExternalSource.WECOM, qrKey, loginname, code, password);
    }
    
    /**
     * v0.4.3：多渠道自助绑定本地账号（企微 / 钉钉共用一套自绑语义）
     * <p>
     * 与企微版流程完全同构（校验 UNBOUND 中间态 → 失败计数 → 双 SHA256 密码校验 →
     * 改 LOCAL_OUTER.LOGINNAME → 写 cache[qrKey]=ticket），差别在<b>渠道相关的 cache 命名空间</b>：
     * qrKey 状态与失败计数按渠道隔离，避免两个渠道的 qrKey / 失败计数互相污染。
     * <p>
     * 钉钉<b>不做</b> auto-sync：钉钉用户数据由 openplatform 统一同步
     * （{@code /api/openplatform/pull/DINGTALK}），本模块不重复实现一套钉钉取数；
     * 未同步时直接提示联系管理员。
     *
     * @return 登录 ticket（写 cache 后返回值，前端可用于跳转 /sso/login 写 cookie）
     */
    @Override
    @Transactional
    public String selfBindLoginname(ExternalSource source, String qrKey, String loginname, String code, String password) {
        ExternalSource channel = source == null ? ExternalSource.WECOM : source;
        // 渠道相关 cache 命名空间隔离：qrKey 状态 / 失败计数各渠道独立
        FarmCacheKeys qrKeyCache = channel == ExternalSource.DINGTALK
                ? FarmCacheKeys.DINGTALK_OAUTH_QRKEY : FarmCacheKeys.WECOM_OAUTH_QRKEY;
        FarmCacheKeys failCache = channel == ExternalSource.DINGTALK
                ? FarmCacheKeys.DINGTALK_SELF_BIND_FAIL : FarmCacheKeys.WECOM_SELF_BIND_FAIL;
        String failKeyPrefix = channel.name() + "_SELF_BIND_FAIL:";
        String channelLabel = channel == ExternalSource.DINGTALK ? "钉钉" : "企微";
    
        // 1) qrKey 校验：必须处于 "UNBOUND:{outerId}"（I 任务）或 "NOT_SYNCED:{exuserId}"（J 任务后 PC 兜底）
        String qrValue = FarmCaches.getInstance().getCacheData(qrKey, qrKeyCache);
        if (qrValue == null) {
            throw new FarmAppException("二维码已过期或不在绑定态，请重新扫码");
        }
    
        LocalOuter outer;
        if (qrValue.startsWith("UNBOUND:")) {
            // 路径 A：I 任务自绑流，LOCAL_OUTER 已存在（callback 阶段建过）
            String outerId = qrValue.substring("UNBOUND:".length());
            outer = localOuterDao.findById(outerId);
            if (outer == null) {
                throw new FarmAppException("外部账号不存在");
            }
            // v0.4.3：失效账号（外部侧已删除/禁用）一律禁止自助绑定
            // 兼容两套失效口径：'9'（external/企微）与 '0'（openplatform/钉钉离职）
            if ("9".equals(outer.getState())
                    || (channel == ExternalSource.DINGTALK && "0".equals(outer.getState()))) {
                throw new FarmAppException("该" + channelLabel + "账号已失效，请联系管理员");
            }
        } else if (qrValue.startsWith("NOT_SYNCED:")) {
            // 路径 B：v0.4.2 J 后 PC 兜底自绑——callback 阶段 auto-sync 失败，PC 用户主动重试
            // 这里再做一次 syncOneUser（幂等：成功就 insert，失败抛异常被外层 catch 返 null）
            String exuserId = qrValue.substring("NOT_SYNCED:".length());
            if (channel != ExternalSource.WECOM) {
                // 钉钉渠道不做 auto-sync：数据源在 openplatform，需管理员先同步钉钉通讯录
                throw new FarmAppException("钉钉账号尚未同步到本系统，请联系管理员先同步钉钉通讯录");
            }
            outer = syncOneUser(ExternalSource.WECOM, exuserId);
            if (outer == null) {
                throw new FarmAppException("企微用户同步失败，请稍后重试或联系管理员");
            }
            // sync 成功，cache[qrKey] 切到 UNBOUND 状态，后续流程与路径 A 汇合
            FarmCaches.getInstance().putCacheData(qrKey, "UNBOUND:" + outer.getId(), qrKeyCache);
            log.info("selfBindLoginname: PC 兜底自绑先 auto-sync, outerId={}, exuserid={}", outer.getId(), exuserId);
        } else {
            throw new FarmAppException("二维码已过期或不在绑定态，请重新扫码");
        }
    
        String exuserId = outer.getExuserid();
    
        // 3) 失败次数检查（每 exuserId 3 次错锁 5 分钟）
        String failKey = failKeyPrefix + exuserId;
        Integer failCount = FarmCaches.getInstance().getCacheData(failKey, failCache);
        if (failCount != null && failCount >= 3) {
            throw new FarmAppException("操作过于频繁，请 5 分钟后再试");
        }
    
        // 4) 查 LOCAL_USER + 双 SHA256 密码校验（与 /api/login/auth 同款）
        LocalUser user = localUserServiceInter.getLocalUserByLoginName(loginname);
        FarmPasswordEncoder encoder = new FarmPasswordEncoder();
        boolean ok = user != null
                && "1".equals(user.getState())
                && !Set.of("4", "9").contains(user.getType())
                && encoder.matches(password, FarmPasswordEncoder.getSaltByCode(code), user.getPassword());
        if (!ok) {
            // 失败：计数 +1（idle 5 分钟自动过期，无需手动清）
            int newCount = (failCount == null ? 0 : failCount) + 1;
            FarmCaches.getInstance().putCacheData(failKey, newCount, failCache);
            // 不区分"用户名不存在/密码错"（防用户名枚举），统一返回登录错
            throw new FarmAppException(FarmPasswordEncoder.MATCHES_FALSEMSG);
        }
    
        // 5) 更新 LOCAL_OUTER.loginname
        FarmUserContext opUser = synthUser(channel.name().toLowerCase() + "-self-bind", exuserId, channelLabel + "自助绑定");
        outer.setLoginname(loginname);
        FarmDbFields.initUpdateBean(outer, opUser);
        localOuterDao.update(outer);
        // v0.4.3：自助绑定成功后立即把用户挂载到外部部门对应组织（覆盖式对齐）
        attachUserToOrg(channel, loginname, outer.getExdeptid(), opUser);
    
        // 6) 写 cache[ticket] = user（与 oauthCallback BOUND 路径同构，/sso/login 读得到）
        //    写 cache[qrKey] = ticket（覆盖原 UNBOUND 标记，PC 浏览器轮询命中 BOUND 走 /sso/login）
        String ticket = "TICKET-" + FarmUUID.getUUID32();
        FarmCaches.getInstance().putCacheData(ticket, user, FarmCacheKeys.API_TICKET_USER);
        FarmCaches.getInstance().putCacheData(qrKey, ticket, qrKeyCache);
    
        // 7) 成功：清失败计数
        FarmCaches.getInstance().removeCacheData(failKey, failCache);
    
        log.info("selfBindLoginname: source={}, exuserId={}, loginname={}, outerId={}, ticket={}",
                channel, exuserId, loginname, outer.getId(), ticket);
        return ticket;
    }

    /**
     * v0.4.2 J：按 exuserid 同步单个外部用户（callback 检测到 NOT_SYNCED 时按需触发）
     * <p>
     * 流程：
     * <ol>
     *     <li>调企微 {@code /cgi-bin/user/get?userid={exuserid}} 拿用户详情</li>
     *     <li><b>双检</b> LOCAL_OUTER：可能在并发场景下已被另一流程插入（幂等保证）</li>
     *     <li>不存在则插入 LOCAL_OUTER（exname/exdeptid，loginname 留空）</li>
     * </ol>
     * <p>
     * <b>不</b>同步部门 LOCAL_ORG（与 v0.4.1 syncUsers 行为一致）—— 部门由 v0.4.2 D 任务的多级递归单独管。
     * 插入后 LOCAL_OUTER.exdeptid 可能指向尚未同步的部门，这是已存在问题，不在本任务范围。
     * <p>
     * <b>关于 audit 字段</b>：与 selfBind 一样，callback 阶段 currentUser() 为 null，
     * 用 {@code "wecom-auto-sync:WoXxxY"} 合成 user 填 euserkey/cuserkey，便于审计回溯。
     *
     * @return 同步成功（含"已存在"）返 LocalOuter；失败（用户不在企微/API 报错/超时/参数异常）返 null
     */
    @Override
    public LocalOuter syncOneUser(ExternalSource source, String exuserid) {
        validateSource(source);
        if (exuserid == null || exuserid.isBlank()) {
            return null;
        }
        try {
            // 1) 调企微拿用户详情（getUser 内部 WecomHttpUtils.get 失败会抛 RuntimeException）
            ExternalUser extUser = wecomUserChannel.getUser(exuserid);
            if (extUser == null || extUser.getExuserid() == null) {
                log.warn("syncOneUser: 企微返回空用户, exuserid={}", exuserid);
                return null;
            }
            // v0.4.3：企微禁用(2)/未激活(4) 视为失效，不同步（与批量同步口径一致）
            if (extUser.getStatus() != null && !"1".equals(extUser.getStatus())) {
                log.warn("syncOneUser: 企微成员非激活状态 status={}, exuserid={}", extUser.getStatus(), exuserid);
                return null;
            }
            // 2) 双检 LOCAL_OUTER（并发场景下另一个 callback 可能已插入）
            LocalOuter existing = localOuterDao.findBySourceAndExuserid("WECOM", extUser.getExuserid());
            if (existing != null) {
                // v0.4.3：复活——本地已标失效但企微侧当前激活（能拿到企微详情即说明可用）
                if ("9".equals(existing.getState())) {
                    existing.setState("1");
                    FarmDbFields.initUpdateBean(existing, synthUser("wecom-auto-sync", exuserid, "企微自动同步"));
                    localOuterDao.update(existing);
                    log.info("syncOneUser: 成员复活（失效→正常）, exuserid={}, outerId={}", exuserid, existing.getId());
                }
                log.info("syncOneUser: LOCAL_OUTER 已存在, exuserid={}, outerId={}", extUser.getExuserid(), existing.getId());
                return existing;
            }
            // 3) 插入 LOCAL_OUTER
            LocalOuter outer = new LocalOuter();
            outer.setSource("WECOM");
            outer.setExuserid(extUser.getExuserid());
            outer.setExdeptid(extUser.getExdeptid());
            outer.setExname(extUser.getName());
            outer.setState("1");
            // v0.4.2 J：与 selfBind 一样用 synth user 填 audit（callback 阶段 currentUser() 为 null）
            FarmDbFields.initInsertBean(outer, synthUser("wecom-auto-sync", extUser.getExuserid(), "企微自动同步"));
            localOuterDao.insert(outer);
            log.info("syncOneUser: inserted outerId={}, exuserid={}, exname={}", outer.getId(), extUser.getExuserid(), extUser.getName());
            return outer;
        } catch (Exception e) {
            // 失败兜底：用户不在企微（errcode 60011）、网络超时、token 失效等
            log.warn("syncOneUser failed: exuserid={}, err={}", exuserid, e.getMessage());
            return null;
        }
    }

    /**
     * v0.4.2 I/J：自助绑定/自动同步场景下 currentUser() 为 null（匿名调用），构造一个合成 user 用于 audit 字段
     * <p>
     * 优先返回真实 currentUser()（如果有登录 SKC 的管理员触发）；否则用 {@code tag:exuserId} 合成。
     *
     * @param tag   业务标签，如 {@code "wecom-self-bind"} / {@code "wecom-auto-sync"}（写入 LOGINNAME 字段，便于审计筛选）
     * @param exuserId 企微 userid（写入 LOGINNAME 字段后段，便于溯源到具体哪次扫码）
     * @param name  中文显示名（写入 NAME 字段，审计报表里人眼可读）
     */
    private FarmUserContext synthUser(String tag, String exuserId, String name) {
        FarmUserContext ctx = currentUser();
        if (ctx != null) {
            return ctx;
        }
        FarmUserContext synth = new FarmUserContext();
        synth.setLoginname(tag + ":" + exuserId);
        synth.setName(name);
        return synth;
    }

    private FarmUserContext currentUser() {
        return FarmUserContextLoader.getCurrentUser();
    }

    private void validateSource(ExternalSource source) {
        if (source == null) {
            throw new FarmAppException(I18n.msg("外部系统类型不能为空"));
        }
        if (!SUPPORTED_SOURCES.contains(source)) {
            throw new FarmAppException(I18n.msg("v0.4.1 仅支持:?渠道，当前:?（v1 only）",
                    SUPPORTED_SOURCES, source));
        }
    }
}
