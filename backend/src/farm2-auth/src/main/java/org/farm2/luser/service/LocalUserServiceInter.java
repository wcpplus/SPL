package org.farm2.luser.service;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiUserDto;
import org.farm2.luser.dto.api.ApiUsersDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;

public interface LocalUserServiceInter {

    public LocalUser insertLocalUserEntity(LocalUser user);

    public LocalUser editLocalUserEntity(LocalUser user);

    /**
     * v0.4.3：仅更新用户所属组织（外部系统同步对齐用）
     * <p>
     * 与 {@link #editLocalUserEntity(LocalUser)} 不同，本方法只改 ORGID + audit 字段并清用户缓存，
     * <strong>不</strong>修改用户 TYPE / STATE，适用于外部系统（企微）
     * 同步时把已绑定用户强制对齐到外部部门对应的本地组织。
     *
     * @param loginname 用户登录名（用户不存在或 orgid 无变化时静默跳过）
     * @param orgid     目标组织 ID（LOCAL_ORG.ID）
     * @param opUser    操作人（写 audit 字段；匿名场景可为 null）
     */
    public void editLocalUserOrgid(String loginname, String orgid, FarmUserContext opUser);

    /**
     * v0.4.3：禁用（停用）本地用户，STATE 置 '8'
     * <p>
     * 轻量更新（与 {@link #editLocalUserOrgid} 同款）：只改 STATE + audit 字段并清用户缓存，
     * <strong>不</strong>走 {@link #editLocalUserEntity} 的用户类型 / 头像逻辑。
     * 停用后用户无法登录，可在用户管理中改回启用。
     *
     * @param loginname 用户登录名
     * @param opUser    操作人（写 audit 字段；匿名场景可为 null）
     * @return true=已停用；false=用户不存在或已是停用状态（幂等跳过）
     */
    public boolean disableLocalUser(String loginname, FarmUserContext opUser);

    /**
     * v0.4.1：启用本地用户，STATE 置 '1'（与 {@link #disableLocalUser} 对称；入职办理同事务调用）
     *
     * @param loginname 用户登录名
     * @param opUser    操作人（写 audit 字段；匿名场景可为 null）
     * @return true=已启用；false=用户不存在或已是启用状态（幂等跳过）
     */
    public boolean enableLocalUser(String loginname, FarmUserContext opUser);

    public void delLocalUser(String id);

    public void delLocalUserBylogic(String id);

    public LocalUser getLocalUserById(String id);

    public List<LocalUser> getLocalUsers(DataQuery query);

    public DataResult searchLocalUser(DataQuery query);

    /** 员工名册全集登录名（排除删除账号 STATE=9 与接口账号 TYPE=9）；HR 员工管理分类差集使用 */
    public List<String> findActiveLoginnames();

    /** 全部登录名（含已删除/接口账号）——员工导入预检专用（与写入查重 isExist 同口径） */
    public List<String> findAllLoginnames();

    /** 管理员账号登录名集合（TYPE='3'，排除逻辑删除）；HR 门户"未入职"差集使用 */
    public List<String> findAdminLoginnames();

    public int getLocalUserNum(DataQuery query);

    public LocalUser getLocalUserByLoginName(String loginname);

    public LocalUser getLocalUserByLoginName(String loginname, boolean isCache);

    public void reSetPassword(String userid, String rawPassword, boolean isDefaultPwd);

    /**
     * 通过dbpassword更新用户的密码
     *
     * @param loginname
     * @param newSysPassword
     */
    public void resetPasswordByDbPassword(String loginname, String newSysPassword);

    /**
     * 更新登录时间
     *
     * @param loginname
     */
    public void updateLoginTime(String loginname);

    public long getUserAllNum();

    /**
     * 员工 Excel 导入更新行专用轻量编辑：只改 姓名/组织机构(空=不改)/备注。
     * 不含 editLocalUserEntity 的用户类型 / 状态处理（避免批量导入误改账号状态）。
     */
    public void editLocalUserByImport(String loginname, String name, String orgid, String note);

    public List<LocalOrg> getLocalOrgs(String loginname);

    public void syncUsers(ApiUsersDto users, LocalUser apiUser);

    public void syncUser(ApiUserDto user, LocalUser apiUser, String time14);
}
