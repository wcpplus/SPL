package org.farm2.luser.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.face.LocalUserDeleteVeto;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.F2Event;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.exception.FarmAppException;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiUserDto;
import org.farm2.luser.dto.api.ApiUsersDto;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
public class LocalUserServiceImpl implements LocalUserServiceInter {

    /**
     * 是否在无授权时自动添加sysadmin为当前用户
     */
    @Value("${farm2.conf.disdel.userids}")
    private String disableDeleteUserIds;
    @Autowired
    private UserRoleDao userRoleDao;
    @Autowired
    private LocalUserDao localUserDao;
    @Autowired
    FarmParameter farmParameter;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    @Autowired
    private RoleServiceInter roleServiceImpl;

    @Autowired
    private LocalOrgDao localOrgDao;

    /**
     * 账号删除扩展校验（业务模块实现；无实现时 Spring 注入空列表）
     */
    @Autowired
    private List<LocalUserDeleteVeto> deleteVetoes;

    /** 联系方式（v0.17.0）：物理删用户时级联清理；只依赖 Dao 无循环依赖风险 */
    @Autowired
    private org.farm2.luser.service.LocalContactsServiceInter localContactsServiceImpl;

    @Transactional
    @Override
    public LocalUser insertLocalUserEntity(LocalUser user) {
        FarmDbFields.initInsertBean(user, FarmUserContextLoader.getCurrentUser());
        FarmBeanUtils.runFunctionByBlank(user.getType(), "1", user::setType);
        FarmBeanUtils.runFunctionByBlank(user.getPhotoid(), "11", user::setPhotoid);
        if (localUserDao.isExist(user.getId(), "LOGINNAME", user.getLoginname())) {
            throw new FarmAppException(I18n.msg("登录名已经存在：?", user.getLoginname()));
        }
        localUserDao.insert(encodePassword(user));
        Farm2Events.builder(F2EObjectT.USER, user.getId(), F2EActionT.ADD).emit();
        return user;
    }

    @Transactional
    @Override
    public LocalUser editLocalUserEntity(LocalUser user) {
        LocalUser saveUser = getLocalUserById(user.getId());
        FarmExceptionUtils.throwNullEx(saveUser, I18n.msg("用户不存在:?", user.getId()));
        saveUser.setName(user.getName());
        saveUser.setNote(user.getNote());
        saveUser.setOrgid(user.getOrgid());
        saveUser.setType(user.getType());
        if (user.getType().equals("9")) {
            saveUser.setIps(user.getIps());
        } else {
            saveUser.setIps("");
        }
        if (!Objects.equals(saveUser.getPhotoid(), user.getPhotoid())) {
            if (StringUtils.isNotBlank(saveUser.getPhotoid()) && saveUser.getPhotoid().length() == 32) {
                //旧的id
                resourceFileServiceImpl.cancel(saveUser.getPhotoid(), Farm2RegisteTypeEnum.FARM2_LOCAL_USER, saveUser.getId());
            }
            if (StringUtils.isNotBlank(user.getPhotoid()) && user.getPhotoid().length() == 32) {
                //新的id
                resourceFileServiceImpl.submit(user.getPhotoid(), Farm2RegisteTypeEnum.FARM2_LOCAL_USER, saveUser.getId());
            }
        }
        saveUser.setPhotoid(user.getPhotoid());
        saveUser.setState(user.getState());
        saveUser.setLoginname(user.getLoginname());
        if (localUserDao.isExist(user.getId(), "LOGINNAME", user.getLoginname())) {
            throw new FarmAppException(I18n.msg("登录名已经存在：?", user.getLoginname()));
        }
        FarmDbFields.initUpdateBean(saveUser, FarmUserContextLoader.getCurrentUser());
        if (saveUser.getType().equals("4")) {
            saveUser.setState("8");
        }
        localUserDao.update(saveUser);
        Farm2Events.builder(F2EObjectT.USER, user.getId(), F2EActionT.UPDATE).emit();
        return saveUser;
    }

    /**
     * 员工 Excel 导入更新行专用：只改 姓名/组织机构/备注 + audit 字段。
     * <p>
     * 刻意不复用 {@link #editLocalUserEntity(LocalUser)}：后者会处理用户类型和状态，
     * 员工批量更新不应顺手改变账号 TYPE / STATE。
     * 与 {@link #editLocalUserOrgid(String, String, FarmUserContext)} 同款取舍；
     * 导入更新属低频人工操作，保留一条 USER.UPDATE 审计事件（objectId=登录名，与 Controller 口径一致）。
     */
    @Transactional
    @Override
    public void editLocalUserByImport(String loginname, String name, String orgid, String note) {
        LocalUser user = localUserDao.findByLoginname(loginname);
        if (user == null) {
            throw new FarmAppException(I18n.msg("用户不存在:?", loginname));
        }
        user.setName(name);
        if (StringUtils.isNotBlank(orgid)) {
            user.setOrgid(orgid);
        }
        user.setNote(note);
        FarmDbFields.initUpdateBean(user, FarmUserContextLoader.getCurrentUser());
        localUserDao.update(user);
        Farm2Events.builder(F2EObjectT.USER, loginname, F2EActionT.UPDATE).emit();
    }

    /**
     * v0.4.3：仅更新用户所属组织（外部系统同步对齐用）
     * <p>
     * 刻意不复用 {@link #editLocalUserEntity(LocalUser)}：后者会处理用户类型和状态，
     * 避免编辑用户时的 TYPE / STATE 处理在同步场景批量调用中造成用户被误停用。
     * 本方法只改 ORGID + audit 字段，不发 UPDATE 事件（批量同步会刷事件表，audit 字段已够溯源）。
     */
    @Transactional
    @Override
    public void editLocalUserOrgid(String loginname, String orgid, FarmUserContext opUser) {
        if (StringUtils.isBlank(loginname) || StringUtils.isBlank(orgid)) {
            return;
        }
        LocalUser user = localUserDao.findByLoginname(loginname);
        if (user == null || Objects.equals(user.getOrgid(), orgid)) {
            // 用户不存在或组织无变化：跳过，避免无意义 UPDATE
            return;
        }
        user.setOrgid(orgid);
        FarmDbFields.initUpdateBean(user, opUser);
        localUserDao.update(user);
        // 清登录名缓存（USER_BY_KEY 以 loginname 为 key，10 分钟 TTL），避免读到旧 ORGID
        FarmCaches.getInstance().removeCacheData(loginname, FarmCacheKeys.USER_BY_KEY);
    }

    /**
     * v0.4.3：禁用（停用）本地用户，STATE 置 '8'（外部用户管理批量操作用）
     */
    @Transactional
    @Override
    public boolean disableLocalUser(String loginname, FarmUserContext opUser) {
        if (StringUtils.isBlank(loginname)) {
            return false;
        }
        LocalUser user = localUserDao.findByLoginname(loginname);
        if (user == null || "8".equals(user.getState())) {
            // 用户不存在或已停用：幂等跳过
            return false;
        }
        user.setState("8");
        FarmDbFields.initUpdateBean(user, opUser);
        localUserDao.update(user);
        // 清登录名缓存，避免停用后 10 分钟内仍读到"启用"
        FarmCaches.getInstance().removeCacheData(loginname, FarmCacheKeys.USER_BY_KEY);
        return true;
    }

    /**
     * v0.4.1：启用本地用户（入职办理恢复账号用），与 disableLocalUser 对称
     */
    @Transactional
    @Override
    public boolean enableLocalUser(String loginname, FarmUserContext opUser) {
        if (StringUtils.isBlank(loginname)) {
            return false;
        }
        LocalUser user = localUserDao.findByLoginname(loginname);
        if (user == null || "1".equals(user.getState())) {
            // 用户不存在或已启用：幂等跳过
            return false;
        }
        if ("9".equals(user.getState())) {
            throw new RuntimeException(I18n.msg("已删除用户不能启用:?", loginname));
        }
        user.setState("1");
        FarmDbFields.initUpdateBean(user, opUser);
        localUserDao.update(user);
        FarmCaches.getInstance().removeCacheData(loginname, FarmCacheKeys.USER_BY_KEY);
        return true;
    }

    @Transactional
    @Override
    public LocalUser getLocalUserById(String id) {
        return localUserDao.findById(id);
    }

    @Override
    public List<LocalUser> getLocalUsers(DataQuery query) {
        return localUserDao.queryData(query.setCount(false)).getData(LocalUser.class);
    }


    /**
     * 加密登录密码(用户无密码时更新默认密码)
     *
     * @param user
     * @return
     */
    private LocalUser encodePassword(LocalUser user) {
        FarmBeanUtils.runFunctionByBlank(user.getPassword(), farmParameter.getStringParameter("farm2.config.password.default"), user::setPassword);
        FarmPasswordEncoder encoder = new FarmPasswordEncoder();
        user.setPassword(encoder.encodeDbPassword(user.getPassword()));
        user.setEncode(encoder.getEncodeModelName());
        return user;
    }

    /**
     * 更新用户密码
     *
     * @param user
     * @return
     */
    private LocalUser encodePassword(LocalUser user, String rawPassword) {
        FarmPasswordEncoder encoder = new FarmPasswordEncoder();
        user.setPassword(encoder.encodeDbPassword(rawPassword));
        user.setEncode(encoder.getEncodeModelName());
        return user;
    }

    @Transactional
    @Override
    public DataResult searchLocalUser(DataQuery query) {
        DataResult result = localUserDao.queryData(query);
        return result;
    }

    @Override
    public List<String> findActiveLoginnames() {
        return localUserDao.findActiveLoginnames();
    }

    @Override
    public List<String> findAllLoginnames() {
        return localUserDao.findAllLoginnames();
    }

    @Override
    public List<String> findAdminLoginnames() {
        return localUserDao.findAdminLoginnames();
    }

    @Override
    public int getLocalUserNum(DataQuery query) {
        return localUserDao.countData(query);
    }

    @Override
    public LocalUser getLocalUserByLoginName(String loginname) {
        return localUserDao.findByLoginname(loginname);
    }

    @Override
    public LocalUser getLocalUserByLoginName(String loginname, boolean isCache) {
        return FarmCaches.getInstance().getCacheData(loginname, FarmCacheKeys.USER_BY_KEY, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return localUserDao.findByLoginname(loginname);
            }
        }, isCache);
    }

    @Transactional
    @Override
    public void reSetPassword(String userid, String rawPassword, boolean isDefaultPwd) {
        LocalUser saveUser = getLocalUserById(userid);
        FarmExceptionUtils.throwNullEx(saveUser, I18n.msg("用户不存在:?", userid));
        encodePassword(saveUser, rawPassword);
        FarmDbFields.initUpdateBean(saveUser, FarmUserContextLoader.getCurrentUser());
        if (isDefaultPwd) {
            saveUser.setPwdtime("");//密码更新时间
        } else {
            saveUser.setPwdtime(FarmTimeTool.getTimeDate14());//密码更新时间
        }
        localUserDao.update(saveUser);
        Farm2Events.builder(F2EObjectT.USER, saveUser.getLoginname(), F2EActionT.UPDATE_PASSWORD).emit();
    }

    @Transactional
    @Override
    public void resetPasswordByDbPassword(String loginname, String dbPassword) {
        LocalUser user = getLocalUserByLoginName(loginname);
        FarmExceptionUtils.throwNullEx(user, I18n.msg("用户不存在:?", loginname));
        FarmDbFields.initUpdateBean(user, FarmUserContextLoader.getCurrentUser());
        user.setPassword(dbPassword);
        user.setPwdtime(FarmTimeTool.getTimeDate14());//密码更新时间
        localUserDao.update(user);
        Farm2Events.builder(F2EObjectT.USER, user.getLoginname(), F2EActionT.UPDATE_PASSWORD).emit();
    }

    @Override
    @Transactional
    public void updateLoginTime(String loginname) {
        LocalUser user = localUserDao.findByLoginname(loginname);
        user.setLogintime(FarmTimeTool.getTimeDate14());
        localUserDao.update(user);
    }

    @Override
    public long getUserAllNum() {
        return localUserDao.countData(new DataQuery().addRule(new DBRule("state", "1", "=")));
    }

    @Override
    public List<LocalOrg> getLocalOrgs(String loginname) {
        LocalUser user = getLocalUserByLoginName(loginname);
        LocalOrg org = localOrgDao.findById(user.getOrgid());
        if (org == null) {
            return List.of();
        }
        List<LocalOrg> orgs = localOrgDao.find(DBRuleList.getInstance()
                .add(new WhereInRule("ID", FarmStringUtils.splitStringByLength(org.getTreecode(), 32).stream().collect(Collectors.toSet())))
                .toList());
        orgs.sort((n1, n2) -> n1.getTreecode().length() - n2.getTreecode().length());
        return orgs;
    }

    @Transactional
    @Override
    public void syncUsers(ApiUsersDto users, LocalUser apiUser) {
        if (!"9".equals(apiUser.getType())) {
            throw new RuntimeException("非接口用户无法执行同步操作: " + apiUser.getName());
        }
        String loginName = apiUser.getLoginname();
        if (StringUtils.isBlank(loginName)) {
            throw new RuntimeException("接口用户 loginname 为空");
        }
        // 本次同步时间戳
        String time = FarmTimeTool.getTimeDate14();
        for (ApiUserDto dto : users.getUsers()) {
            //插入或更新
            syncUser(dto, apiUser, time);
        }
        //删除用户
        List<LocalUser> delUsers = getLocalUsers(DataQuery.getInstance().setPageSize(5000)
                .addRule(new DBRule("A.CUSERKEY", apiUser.getLoginname(), "="))
                .addRule(new DBRule("A.ETIME", time, "!="))
        );
        for (LocalUser user : delUsers) {
            delLocalUserBylogic(user.getId());
        }
    }

    @Transactional
    @Override
    public void syncUser(ApiUserDto userDto, LocalUser apiUser, String time) {
        LocalUser user = getLocalUserByLoginName(userDto.getLoginName());
        if (user == null) {
            //插入
            user = new LocalUser();
            user.setName(userDto.getName());
            user.setEtime(time);
            user.setLoginname(userDto.getLoginName());
            LocalOrg org = localOrgDao.findByCode(userDto.getOrgCode());
            if (org != null) {
                user.setOrgid(org.getId());
            } else {
                user.setOrgid("");
            }
            user.setState("1");
            user.setCuserkey(apiUser.getLoginname());
            user.setEuserkey(apiUser.getLoginname());
            user.setType("1");
            insertLocalUserEntity(user);
        } else {
            //更新
            user.setName(userDto.getName());
            user.setEtime(time);
            user.setEuserkey(apiUser.getLoginname());
            user.setLoginname(userDto.getLoginName());
            LocalOrg org = localOrgDao.findByCode(userDto.getOrgCode());
            if (org != null) {
                user.setOrgid(org.getId());
            }
            editLocalUserEntity(user);
        }
    }

    @Transactional
    @Override
    public void delLocalUser(String id) {
        LocalUser user = localUserDao.findById(id);
        resourceFileServiceImpl.cancel(user.getPhotoid(), Farm2RegisteTypeEnum.FARM2_LOCAL_USER, user.getId());
        if (StringUtils.isNotBlank(disableDeleteUserIds)) {
            String[] stringArray = disableDeleteUserIds.split(",");
            if (Arrays.asList(stringArray).contains(id)) {
                log.warn(I18n.msg("用户id为?的用户被禁止删除！", id));
                return;
            }
        }
        //业务模块删除校验（如 HR 数据未清理则拒绝，避免台账孤儿与同名账号数据附身）
        runDeleteVetoes(user.getLoginname());
        userRoleDao.delete(DBRule.getInstance("USERKEY", user.getLoginname(), "=").getRules());
        //联系方式随用户物理清理（逻辑删 delLocalUserBylogic 已先把联系方式 LOGINNAME 改成带后缀新名，
        //因此走到物理删时按当前 loginname 能正确清到，且不会附身同名新账号）
        localContactsServiceImpl.cascadeDeleteByLoginname(user.getLoginname());
        localUserDao.deleteById(id);

    }

    @Transactional
    @Override
    public void delLocalUserBylogic(String id) {
        LocalUser user = localUserDao.findById(id);
        if (StringUtils.isNotBlank(disableDeleteUserIds)) {
            String[] stringArray = disableDeleteUserIds.split(",");
            if (Arrays.asList(stringArray).contains(id)) {
                log.warn(I18n.msg("用户id为?的用户被禁止删除！", id));
                return;
            }
        }
        if (!user.getState().equals("9")) {
            //业务模块删除校验（必须在改名/删除前用原 loginname 校验）
            runDeleteVetoes(user.getLoginname());
            userRoleDao.delete(DBRule.getInstance("USERKEY", user.getLoginname(), "=").getRules());
            user.setState("9");
            String oldLoginname = user.getLoginname();
            String newLoginname = oldLoginname + FarmUUID.getUUID32().substring(16);
            user.setLoginname(newLoginname);
            localUserDao.update(user);
            //联系方式归属跟随改名：防同名新账号附身旧手机/邮箱（PII 错挂），也保后续物理删级联可清理
            localContactsServiceImpl.reassignByLoginname(oldLoginname, newLoginname);
        } else {
            delLocalUser(id);
        }
    }

    /**
     * 执行业务模块注册的账号删除校验，任一否决即抛出
     */
    private void runDeleteVetoes(String loginname) {
        for (LocalUserDeleteVeto veto : deleteVetoes) {
            String reason = veto.vetoDelete(loginname);
            if (StringUtils.isNotBlank(reason)) {
                throw new FarmAppException(reason);
            }
        }
    }
}
