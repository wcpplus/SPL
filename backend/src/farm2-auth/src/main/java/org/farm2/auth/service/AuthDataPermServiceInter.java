package org.farm2.auth.service;

import org.farm2.auth.domain.AuthDataPerm;
import org.farm2.auth.dto.AuthDataPermAddDto;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 数据级授权服务（通用资源ACL）。
 * <p>
 * 由 farm2-know 的 SkcPermissionService 抽取而来，为各业务模块提供"主体(用户/角色)→资源"的
 * 数据级权限支撑。appmodel/permmodel/objmodel 均为业务自定义的字符串模型值（如 know 模块的
 * KNOW_READ/KNOW_CREAT/TYPE_MNG），通用核心不绑定具体枚举。
 * <p>
 * 注意：本服务不感知任何业务资源树（如知识分类树）。需要"授权同步到子节点"等树递归场景时，
 * 由业务适配层自行展开资源 id 集合后逐条调用本服务。
 */
public interface AuthDataPermServiceInter {

    /**
     * 插入授权（同资源+同权限模型+同主体的旧授权先删后插，避免重复）。
     * apptitle 为空时兜底为 appid——通用核心不查询业务表解析标题，标题由调用方传入。
     */
    public AuthDataPerm insertDataPerm(AuthDataPerm perm);

    public AuthDataPerm editDataPermEntity(AuthDataPerm perm);

    public void delDataPerm(String id);

    public AuthDataPerm getDataPermById(String id);

    public List<AuthDataPerm> getDataPerms(DataQuery query);

    public DataResult searchDataPerm(DataQuery query);

    public int getDataPermNum(DataQuery query);

    /**
     * 获得一个资源的授权数量（带缓存）
     */
    public int getPermNum(String appId, String appModel, String permModel, boolean isCache);

    /**
     * 统计一个资源的授权数量（不走缓存，供遍历场景使用）
     */
    public int countPerms(String appid, String appModel, String permModel);

    /**
     * 批量授权：objkey 支持逗号分隔多主体，逐个插入
     */
    public void addPermissions(AuthDataPermAddDto dto);

    /**
     * 按 id 批量删除授权
     */
    public void delPermissions(List<String> ids);

    /**
     * 按 资源+权限模型+主体 组合删除授权（树递归删除场景由业务层展开资源id后调用）
     */
    public void delPermByAppObj(String appid, String permModel, String objmodel, String objkey);

    /**
     * 删除一个资源的全部授权（资源被删除时由业务层调用，如删除知识分类）
     */
    public void delPermsByApp(String appid);

    /**
     * 获得一批资源上的授权主体keys（带缓存）
     */
    public Set<String> getAppObjkeys(Set<String> appids, String appModel, String permModel, boolean isByCache);

    /**
     * 获得主体被授权的资源id集合（带缓存）
     */
    public Set<String> getAppidsByObj(String objkey, String permModel, String appModel, boolean isByCache);

    /**
     * 获得用户（含其全部角色）被授权的资源id集合（带缓存）
     */
    public Set<String> getUserAppids(String userkey, String permModel, String appModel, boolean isCache);

    /**
     * 拷贝一个资源的所有授权到另一个资源
     */
    public void copyPermissionTo(String appidSource, String appidTarget, String appTitleTarget, String appModel);
}
