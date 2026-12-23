package org.farm2.external.controller;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmAppException;
import org.farm2.external.controller.dto.WecomAutoCreateRequestDto;
import org.farm2.external.controller.dto.WecomAutoCreateResultDto;
import org.farm2.external.service.ExternalSyncServiceInter;
import org.farm2.luser.dao.LocalOuterDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalOuter;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 外部用户 CRUD Controller（v0.4.1 + v0.4.3 L 增强）
 * <p>
 * 6 个端点，对应前端 answer 风格 form_data / form_query：
 * <ul>
 *     <li>ROLE   /api/externaluser/query —— 列表查询（DataQueryDto → DataResult）</li>
 *     <li>GET    /api/externaluser/{id} —— 查单条</li>
 *     <li>ROLE   /api/externaluser —— 创建（自动填 ctime/cuserkey/etime/euserkey）</li>
 *     <li>PUT    /api/externaluser/{id} —— 更新（自动填 etime/euserkey）</li>
 *     <li>DELETE /api/externaluser/batch —— 批量删除（请求体为 id 列表）</li>
 *     <li>ROLE   /api/externaluser/auto-create —— v0.4.3 L 批量自动创建本地账号（详见端点 javadoc）</li>
 * </ul>
 * <p>
 * 鉴权：暂不加 {@code @PreAuthorize}（v0.4.1 后续步骤补 6 个 {@code weComSync.*} 权限点）。
 * 审计字段：直接调 {@code FarmDbFields.initInsertBean/initUpdateBean}（v0.4.1 第 ⑤ 步暂不建 LocalOuterService）。
 *
 * @author wecom-integration 2026-08-29
 */
@RestController
@RequestMapping("/api/externaluser")
@Slf4j
public class WecomExternalUserController {

    @Autowired
    private LocalOuterDao localOuterDao;

    /** v0.4.3 L：创建 LOCAL_USER */
    @Autowired
    private LocalUserServiceInter localUserServiceInter;

    /** v0.4.3 L：按 code 查 LOCAL_ORG */
    @Autowired
    private LocalOrgServiceInter localOrgServiceInter;

    /** v0.4.3 L：复用 bindLoginname 写 outer.loginname（自带 audit + 事务） */
    @Autowired
    private ExternalSyncServiceInter externalSyncServiceInter;

    /** 列表查询 */
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto queryDto) {
        DataQuery query = DataQuery.getInstance(queryDto);
        // 前端默认检索框（外部ID|姓名）的规则 key='default' 是占位标记，必须展开为真实列；
        // 否则 "DEFAULT" 保留字会被当列名拼进 SQL（WHERE 1=1 AND DEFAULT LIKE ...）导致 MySQL 语法错误
        query.setRuleAsSql("default", " and (A.EXNAME like ? or A.EXUSERID like ?)", FarmDbLikeModel.ALL);
        // 高级查询"绑定状态"（BINDSTATE）是虚拟条件：绑定态由 LOGINNAME 是否为空派生（不落库），
        // 前端规则模型表达不了复合条件，这里展开为真实 SQL 片段（固定拼接，无注入风险）
        Object bindState = query.getRuleValue("BINDSTATE");
        query.removeRule("BINDSTATE");
        if ("1".equals(bindState)) {
            query.addRule(new SqlRule("and (A.LOGINNAME is not null and A.LOGINNAME != '')"));
        } else if ("0".equals(bindState)) {
            query.addRule(new SqlRule("and (A.LOGINNAME is null or A.LOGINNAME = '')"));
        }
        DataResult result = localOuterDao.queryData(query);
        fillUserState(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * v0.4.3：为列表行追加 USERSTATE（绑定的 LOCAL_USER.STATE），前端"用户状态"列用
     * <p>
     * 逐行按 LOGINNAME 查（isCache=true 走 USER_BY_KEY 10 分钟缓存，避免列表页 N+1 压 DB；
     * 代价是本地账号启停变更最长 10 分钟后才在列表反映，展示场景可接受）。
     * 未绑定（LOGINNAME 为空）或本地用户不存在时不放 USERSTATE，前端显示 "—"。
     */
    private void fillUserState(DataResult result) {
        if (result.getData() == null) {
            return;
        }
        for (Map<String, Object> row : result.getData()) {
            Object loginname = row.get("LOGINNAME");
            if (loginname == null || StringUtils.isBlank(loginname.toString())) {
                continue;
            }
            LocalUser u = localUserServiceInter.getLocalUserByLoginName(loginname.toString(), true);
            if (u != null) {
                row.put("USERSTATE", u.getState());
            }
        }
    }

    /** 查单条 */
    @GetMapping("/{id}")
    public FarmResponseResult getById(@PathVariable String id) {
        LocalOuter entity = localOuterDao.findById(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /** 更新 */
    @PutMapping("/{id}")
    public FarmResponseResult update(@PathVariable String id, @RequestBody LocalOuter entity) {
        entity.setId(id);
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        localOuterDao.update(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量删除 */
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelete(@RequestBody List<String> ids) {
        for (String id : ids) {
            localOuterDao.deleteById(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * v0.4.3 L 批量自动创建本地用户
     * <p>
     * 对选中的 LOCAL_OUTER 记录（每条）：
     * <ol>
     *     <li>EXNAME → 小写拼音（{@code FarmStringUtils.convertToLowerPinyin}）→ 重名循环加 _2/_3/...（最多 99 次）</li>
     *     <li>调 {@code localUserServiceInter.insertLocalUserEntity} 建 LOCAL_USER
     *         （默认密码 111111、state="1"、type="1"，事务内自动填 audit）</li>
     *     <li>按 code="WECOM_{exdeptid}" 查 LOCAL_ORG，找不到则 ORGID 留空（不报错）</li>
     *     <li>复用 {@code externalSyncServiceInter.bindLoginname} 回写 outer.loginname</li>
     * </ol>
     * <p>
     * 单条独立事务 + try-catch 错误隔离：一条失败不影响其他。整体方法<b>不</b>标 @Transactional
     * （大事务会回滚已成功）。重名查重用 {@code isCache=false} 绕开脏缓存。
     * <p>
     * <b>关键不变量</b>：
     * <ul>
     *     <li>已绑账密的 outer → 跳过（status=SKIPPED），不计入 failed</li>
     *     <li>EXNAME 为空 → 跳过（status=SKIPPED），message="EXNAME 为空，无法生成 loginname"</li>
     *     <li>EXDEPTID 为空 / 对应机构未同步 → orgBound=false，<b>仍 CREATED 成功</b></li>
     *     <li>重名超过 99 次 → 计入 failed（极小概率）</li>
     * </ul>
     * <p>
     * 鉴权：与现有 5 个端点保持一致，暂不加 @PreAuthorize。
     */
    @PostMapping("/auto-create")
    public FarmResponseResult autoCreate(@RequestBody @Valid WecomAutoCreateRequestDto request) {
        WecomAutoCreateResultDto result = new WecomAutoCreateResultDto();
        List<String> outerIds = request.getOuterIds();
        result.setTotal(outerIds == null ? 0 : outerIds.size());
        if (outerIds == null || outerIds.isEmpty()) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        for (String outerId : outerIds) {
            WecomAutoCreateResultDto.Item item = new WecomAutoCreateResultDto.Item();
            item.setOuterId(outerId);
            try {
                // 1) 查 outer
                LocalOuter outer = localOuterDao.findById(outerId);
                if (outer == null) {
                    throw new FarmAppException(I18n.msg("外部账号不存在:?" + outerId));
                }
                item.setExname(outer.getExname());

                // v0.4.3：失效账号（企微侧已删除/禁用）→ 跳过，不为它建本地账号
                if ("9".equals(outer.getState())) {
                    item.setStatus("SKIPPED");
                    item.setMessage("外部账号已失效（企微侧已删除或禁用）");
                    result.getResults().add(item);
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }

                // 2) 已绑账密 → 跳过（不计入 failed）
                if (StringUtils.isNotBlank(outer.getLoginname())) {
                    item.setStatus("SKIPPED");
                    item.setLoginname(outer.getLoginname());
                    item.setMessage("已绑定本地账号，跳过");
                    result.getResults().add(item);
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }

                // 3) EXNAME 必填
                if (StringUtils.isBlank(outer.getExname())) {
                    item.setStatus("SKIPPED");
                    item.setMessage("EXNAME 为空，无法生成 loginname");
                    result.getResults().add(item);
                    result.setSkipped(result.getSkipped() + 1);
                    continue;
                }

                // 4) 转小写拼音
                String basePinyin = FarmStringUtils.convertToLowerPinyin(outer.getExname());
                if (StringUtils.isBlank(basePinyin)) {
                    throw new FarmAppException("拼音转换失败：EXNAME=" + outer.getExname());
                }

                // 5) 重名循环：base / base_2 / base_3 / ... 最多 99 次
                String finalLoginname = basePinyin;
                for (int i = 2; i <= 100; i++) {
                    if (localUserServiceInter.getLocalUserByLoginName(finalLoginname, false) == null) {
                        break;
                    }
                    finalLoginname = basePinyin + "_" + i;
                }
                if (localUserServiceInter.getLocalUserByLoginName(finalLoginname, false) != null) {
                    throw new FarmAppException("重名超过 99 次，无法生成可用 loginname（base=" + basePinyin + "）");
                }

                // 6) 建 LocalUser（password 留空 → service 内部自动用 farm2.config.password.default）
                LocalUser newUser = new LocalUser();
                newUser.setLoginname(finalLoginname);
                newUser.setName(outer.getExname());
                newUser.setType("1");
                newUser.setState("1");

                // 7) 机构绑定（找不到不报错，留空）
                if (StringUtils.isNotBlank(outer.getExdeptid())) {
                    String orgCode = "WECOM_" + outer.getExdeptid();
                    LocalOrg org = localOrgServiceInter.getLocalOrgByCode(orgCode);
                    if (org != null) {
                        newUser.setOrgid(org.getId());
                        item.setOrgBound(true);
                        item.setOrgId(org.getId());
                    } else {
                        item.setOrgBound(false);
                        item.setMessage("机构未同步: " + orgCode);
                    }
                } else {
                    item.setOrgBound(false);
                    item.setMessage("EXDEPTID 为空");
                }

                LocalUser created = localUserServiceInter.insertLocalUserEntity(newUser);

                // 8) 回写 outer.loginname（复用 bindLoginname，含 @Transactional + audit）
                externalSyncServiceInter.bindLoginname(outerId, created.getLoginname());

                // 9) 成功
                item.setStatus("CREATED");
                item.setLoginname(created.getLoginname());
                item.setUserId(created.getId());
                result.getResults().add(item);
                result.setSuccess(result.getSuccess() + 1);

            } catch (Exception e) {
                log.warn("autoCreate 单条失败: outerId={}, exname={}, err={}",
                        outerId, item.getExname(), e.getMessage());
                WecomAutoCreateResultDto.ErrorItem err = new WecomAutoCreateResultDto.ErrorItem();
                err.setOuterId(outerId);
                err.setExname(item.getExname());
                err.setReason(e.getMessage());
                result.getErrors().add(err);
                result.setFailed(result.getFailed() + 1);
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * v0.4.3：批量禁用绑定的本地用户（LOCAL_USER.STATE 置 '8'，可在用户管理中恢复启用）
     * <p>
     * 跳过规则（SKIPPED，不计失败）：未绑定 / 绑定的是当前登录账号（防自锁）/
     * 本地用户不存在 / 已是停用状态。
     */
    @PostMapping("/batch-disable-user")
    public FarmResponseResult batchDisableUser(@RequestBody @Valid WecomAutoCreateRequestDto request) {
        String currentLoginname = currentLoginname();
        WecomAutoCreateResultDto result = newBatchResult(request);
        if (result.getTotal() == 0) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        for (String outerId : request.getOuterIds()) {
            WecomAutoCreateResultDto.Item item = new WecomAutoCreateResultDto.Item();
            item.setOuterId(outerId);
            try {
                LocalOuter outer = localOuterDao.findById(outerId);
                if (outer == null) {
                    throw new FarmAppException(I18n.msg("外部账号不存在:?", outerId));
                }
                item.setExname(outer.getExname());
                item.setLoginname(outer.getLoginname());
                if (StringUtils.isBlank(outer.getLoginname())) {
                    skipItem(result, item, "未绑定本地账号");
                    continue;
                }
                if (outer.getLoginname().equals(currentLoginname)) {
                    skipItem(result, item, "不能禁用当前登录账号");
                    continue;
                }
                LocalUser u = localUserServiceInter.getLocalUserByLoginName(outer.getLoginname(), false);
                if (u == null) {
                    skipItem(result, item, "本地用户不存在");
                    continue;
                }
                if ("8".equals(u.getState())) {
                    skipItem(result, item, "已是停用状态");
                    continue;
                }
                localUserServiceInter.disableLocalUser(outer.getLoginname(), FarmUserContextLoader.getCurrentUser());
                item.setStatus("SUCCESS");
                item.setMessage("已停用");
                result.getResults().add(item);
                result.setSuccess(result.getSuccess() + 1);
            } catch (Exception e) {
                failItem(result, item, "batchDisableUser", e);
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * v0.4.3：批量删除绑定的本地用户（逻辑删除 delLocalUserBylogic，与「用户管理」页面一致）
     * <p>
     * 删除成功后<b>自动解除</b>外部账号的绑定关系（LOGINNAME 置 NULL），
     * 否则列表会显示绑定了不存在的人。
     * <p>
     * 跳过规则（SKIPPED，不计失败）：未绑定 / 绑定的是当前登录账号（防自锁）/
     * 本地用户已不存在（此时也顺带解绑，清理悬空绑定）。
     */
    @PostMapping("/batch-delete-user")
    public FarmResponseResult batchDeleteUser(@RequestBody @Valid WecomAutoCreateRequestDto request) {
        String currentLoginname = currentLoginname();
        WecomAutoCreateResultDto result = newBatchResult(request);
        if (result.getTotal() == 0) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        for (String outerId : request.getOuterIds()) {
            WecomAutoCreateResultDto.Item item = new WecomAutoCreateResultDto.Item();
            item.setOuterId(outerId);
            try {
                LocalOuter outer = localOuterDao.findById(outerId);
                if (outer == null) {
                    throw new FarmAppException(I18n.msg("外部账号不存在:?", outerId));
                }
                item.setExname(outer.getExname());
                item.setLoginname(outer.getLoginname());
                if (StringUtils.isBlank(outer.getLoginname())) {
                    skipItem(result, item, "未绑定本地账号");
                    continue;
                }
                if (outer.getLoginname().equals(currentLoginname)) {
                    skipItem(result, item, "不能删除当前登录账号");
                    continue;
                }
                LocalUser u = localUserServiceInter.getLocalUserByLoginName(outer.getLoginname(), false);
                if (u == null) {
                    // 悬空绑定：用户已不在，顺带解绑清理
                    clearBinding(outer.getId(), currentLoginname);
                    skipItem(result, item, "本地用户不存在，已自动解绑");
                    continue;
                }
                localUserServiceInter.delLocalUserBylogic(u.getId());
                // delLocalUserBylogic 对 disableDeleteUserIds 保护名单只记日志静默返回（不抛异常），
                // 必须复查 STATE 确认真的删了，否则不能解绑（避免"用户还在、绑定没了"的不一致）
                LocalUser after = localUserServiceInter.getLocalUserByLoginName(outer.getLoginname(), false);
                if (after != null && !"9".equals(after.getState())) {
                    throw new FarmAppException("该用户受系统保护（disableDeleteUserIds），禁止删除");
                }
                clearBinding(outer.getId(), currentLoginname);
                item.setStatus("SUCCESS");
                item.setMessage("本地用户已删除（逻辑删除），绑定已解除");
                result.getResults().add(item);
                result.setSuccess(result.getSuccess() + 1);
            } catch (Exception e) {
                failItem(result, item, "batchDeleteUser", e);
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * v0.4.3：批量解绑本地用户（LOGINNAME 置 NULL，不删除任何账号）
     * <p>
     * 跳过规则（SKIPPED，不计失败）：未绑定（无需解绑）。
     */
    @PostMapping("/batch-unbind")
    public FarmResponseResult batchUnbind(@RequestBody @Valid WecomAutoCreateRequestDto request) {
        String currentLoginname = currentLoginname();
        WecomAutoCreateResultDto result = newBatchResult(request);
        if (result.getTotal() == 0) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        for (String outerId : request.getOuterIds()) {
            WecomAutoCreateResultDto.Item item = new WecomAutoCreateResultDto.Item();
            item.setOuterId(outerId);
            try {
                LocalOuter outer = localOuterDao.findById(outerId);
                if (outer == null) {
                    throw new FarmAppException(I18n.msg("外部账号不存在:?", outerId));
                }
                item.setExname(outer.getExname());
                item.setLoginname(outer.getLoginname());
                if (StringUtils.isBlank(outer.getLoginname())) {
                    skipItem(result, item, "未绑定本地账号，无需解绑");
                    continue;
                }
                clearBinding(outer.getId(), currentLoginname);
                item.setStatus("SUCCESS");
                item.setMessage("已解除与 " + outer.getLoginname() + " 的绑定");
                result.getResults().add(item);
                result.setSuccess(result.getSuccess() + 1);
            } catch (Exception e) {
                failItem(result, item, "batchUnbind", e);
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** v0.4.3：批量操作公用——初始化结果对象（total = outerIds.size()） */
    private WecomAutoCreateResultDto newBatchResult(WecomAutoCreateRequestDto request) {
        WecomAutoCreateResultDto result = new WecomAutoCreateResultDto();
        List<String> outerIds = request.getOuterIds() == null ? List.of() : request.getOuterIds();
        result.setTotal(outerIds.size());
        return result;
    }

    /** v0.4.3：批量操作公用——记一条 SKIPPED */
    private void skipItem(WecomAutoCreateResultDto result, WecomAutoCreateResultDto.Item item, String message) {
        item.setStatus("SKIPPED");
        item.setMessage(message);
        result.getResults().add(item);
        result.setSkipped(result.getSkipped() + 1);
    }

    /** v0.4.3：批量操作公用——记一条失败（错误隔离，单条失败不影响其他） */
    private void failItem(WecomAutoCreateResultDto result, WecomAutoCreateResultDto.Item item, String op, Exception e) {
        log.warn("{} 单条失败: outerId={}, exname={}, err={}", op, item.getOuterId(), item.getExname(), e.getMessage());
        WecomAutoCreateResultDto.ErrorItem err = new WecomAutoCreateResultDto.ErrorItem();
        err.setOuterId(item.getOuterId());
        err.setExname(item.getExname());
        err.setReason(e.getMessage());
        result.getErrors().add(err);
        result.setFailed(result.getFailed() + 1);
    }

    /** v0.4.3：批量操作公用——解除绑定（LOGINNAME 置 NULL + audit 字段） */
    private void clearBinding(String outerId, String opLoginname) {
        localOuterDao.clearLoginname(outerId, FarmTimeTool.getTimeDate14(),
                opLoginname == null ? "wecom-batch-op" : opLoginname);
    }

    /** v0.4.3：批量操作公用——当前登录人 loginname（匿名返 null） */
    private String currentLoginname() {
        return FarmUserContextLoader.getCurrentUser() == null ? null
                : FarmUserContextLoader.getCurrentUser().getLoginname();
    }
}
