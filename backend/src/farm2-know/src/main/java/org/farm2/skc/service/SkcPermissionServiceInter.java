package org.farm2.skc.service;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.skc.domain.SkcPermission;
import org.farm2.skc.dto.SkcDelPermDto;
import org.farm2.skc.dto.SkcPermissionAddDto;
import org.farm2.skc.enums.FarmPermAppModelEnum;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;

import java.util.List;
import java.util.Set;

/**
 * 授权信息
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
public interface SkcPermissionServiceInter {

    public SkcPermission insertPermission(SkcPermission skcPermission);

    public SkcPermission editSkcPermissionEntity(SkcPermission skcPermission);

    public void delSkcPermission(String id);

    public SkcPermission getSkcPermissionById(String id);

    public List<SkcPermission> getSkcPermissions(DataQuery query);

    public DataResult searchSkcPermission(DataQuery query);

    public int getSkcPermissionNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 获得一个资源的授权数量
     *
     * @param appId
     * @param farmPermAppModelEnum
     * @param farmPermModelEnum
     * @return
     */
    public int getPermNum(String appId, FarmPermAppModelEnum farmPermAppModelEnum, FarmPermModelEnum farmPermModelEnum, boolean isCache);

    public void addPermissions(SkcPermissionAddDto skcPermissionDto);

    public void delSkcPermission(SkcDelPermDto ids);

    /**
     * 删除一个资源的全部授权（资源被删除时调用，如删除知识分类）
     *
     * @param appid 资源id
     */
    public void delSkcPermissionsByAppid(String appid);

    /**
     * 获得分类知识ids
     *
     * @param typeids
     * @return
     */
    public Set<String> getTypeKnowids(Set<String> typeids, boolean isByCache);


    /**
     * 获得分类授权的授权对象ids
     *
     * @param typeids   分类ids
     * @param permModel 授权类型
     * @param isByCache 是否缓存
     * @return
     */
    public Set<String> getTypeObjkeys(Set<String> typeids, FarmPermModelEnum permModel, boolean isByCache);

    /**
     * 获得用户的授权分类
     *
     * @param userkey
     * @param isContainParentids 是否包含上级节点
     * @return
     */
    public Set<String> getUserTypeids(String userkey, FarmPermModelEnum permModel, boolean isByCache, boolean isContainNoPermission, boolean isContainParentids);


    /**
     * 获得用户的阅读知识id
     *
     * @param userkey
     * @param isByCache
     * @return
     */
    public Set<String> getUserReadKnowids(String userkey, boolean isByCache);

    /**
     * 通用权限服务：获得用户授权的业务对象
     *
     * @param userkey
     * @param permModel 业务类型
     * @return
     */
    public Set<String> getUserAppids(String userkey, FarmPermModelEnum permModel
            , FarmPermAppModelEnum appModel, boolean isCache);

    /**
     * 获得用户的知识阅读分类id
     *
     * @param userkey
     * @param isByCache
     * @return
     */
    public Set<String> getUserReadTypeids(String userkey, boolean isByCache);

    /**
     * 获得用户的知识创建分类id
     *
     * @param userkey
     * @param isByCache
     * @return
     */
    public Set<String> getUserWriteTypeids(String userkey, boolean isByCache);

    /**
     * 获得角色的授权分类
     *
     * @param roleKeys
     * @param farmPermModelEnum
     * @param isByCache             是否读取缓存
     * @param isContainNoPermission 是否包含默认授权
     * @return
     */
    public Set<String> getRolesPermissionTypeIds(Set<String> roleKeys, FarmPermModelEnum farmPermModelEnum, boolean isByCache, boolean isContainNoPermission);

    /**
     * 拷贝一个应用所有权限，到另外一个应用
     *
     * @param appidSource
     * @param appidTarget
     */
    public void copyPermissionTo(String appidSource, String appidTarget,String appTitleTarget, FarmPermAppModelEnum appModel);

    /**
     * 当前用户是否可管理全部分类（超级管理员）
     *
     * @return
     */
    public boolean isCurrentUserTypeSuperMng();

    /**
     * 当前用户被直接授权「分类管理」(TYPE_MNG)的分类treecode集合。
     * 子孙分类通过treecode前缀匹配继承管理权，无需逐节点授权。
     *
     * @param isByCache 是否读取缓存
     * @return
     */
    public Set<String> getCurrentUserMngTypeTreecodes(boolean isByCache);

    /**
     * 当前用户可管理的分类id集合（直接授权分类+全部子孙分类）。
     * 用于列表查询过滤；超级管理员场景请用isCurrentUserTypeSuperMng短路，不要依赖本方法返回全量。
     *
     * @param isByCache 是否读取缓存
     * @return
     */
    public Set<String> getCurrentUserMngTypeids(boolean isByCache);

    /**
     * 当前用户是否可管理指定分类（超管放行；普通用户按TYPE_MNG授权+子孙继承判定）。
     * 根节点(NONE/空)仅超级管理员可管理。
     *
     * @param typeid 分类id，根节点传NONE或空
     * @return
     */
    public boolean isCurrentUserCanMngType(String typeid);

    /**
     * 校验当前用户对指定分类的管理权，无权限抛出异常
     *
     * @param typeid 分类id，根节点传NONE或空
     */
    public void checkCurrentUserTypeMngPop(String typeid);

    /**
     * 当前用户是否可管理指定知识。
     * 规则：超级管理员可管理全部；普通用户只要对知识的任一归属分类有管理权（TYPE_MNG授权+子孙继承）即可管理；
     * 无分类的（私有）知识不归任何分类管理员管，仅超级管理员可管理。
     *
     * @param knowid 知识id
     * @return
     */
    public boolean isCurrentUserCanMngKnow(String knowid);

    /**
     * 校验当前用户对指定知识的管理权，无权限抛出异常
     *
     * @param knowid 知识id
     */
    public void checkCurrentUserKnowMngPop(String knowid);
}
