package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.domain.FlowRuntimeInstance;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.service.dto.AppInfoDto;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.domain.SkcKnowVersion;
import org.farm2.skc.domain.SkcTag;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcKnowVersionServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 处理前台图标icon
 */
@Component
@Slf4j
public class WebEventService {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcKnowVersionServiceInter skcKnowVersionServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private FlowInstanceDao flowInstanceDao;

    /**
     * 通过事件对象ID获取事件对象title
     */
    public String getObjTitle(String objType, String objId) {
        AppInfoDto dto = getAppInfo(objType, objId);
        if (dto != null) {
            return dto.getTitle();
        }
        return null;
    }

    /**
     * 事件对象类型码转中文（P8-2 事件日志列表转义）。
     * 枚举是唯一事实源，含 @Deprecated 历史值仍带 title；查不到时回退原码不抛异常。
     */
    public String getObjectTypeTitle(String objType) {
        if (objType == null) {
            return null;
        }
        for (F2EObjectT t : F2EObjectT.values()) {
            if (t.name().equals(objType)) {
                return t.getTitle();
            }
        }
        return objType;
    }

    /**
     * 动作类型码转中文（P8-2 事件日志列表转义），找不到时回退原码。
     */
    public String getActionTypeTitle(String actionType) {
        if (actionType == null) {
            return null;
        }
        for (F2EActionT a : F2EActionT.values()) {
            if (a.name().equals(actionType)) {
                return a.getTitle();
            }
        }
        return actionType;
    }

    /**
     * 支持事件、社交类型的业务信息获取
     *
     * @return 业务信息
     */
    public AppInfoDto getAppInfo(String appKey, String appId) {
        AppInfoDto appInfo = new AppInfoDto();
        if (F2EObjectT.ORG.name().equals(appKey)) {
            LocalOrg org = localOrgServiceImpl.getLocalOrgById(appId);
            if (org != null) {
                appInfo.setTitle(org.getName());
                appInfo.setId(org.getId());
                appInfo.setUserKey(org.getCuserkey());
                return appInfo;
            }
        }
        if (F2EObjectT.FLOW_INSTANCE.name().equals(appKey)) {
            FlowRuntimeInstance instance = flowInstanceDao.findById(appId);
            if (instance != null) {
                appInfo.setTitle(instance.getTitle());
                appInfo.setId(instance.getId());
                appInfo.setUserKey(instance.getStarterkey());
                return appInfo;
            }
        }
        if (F2EObjectT.KNOW.name().equals(appKey)) {
            SkcKnow know = skcKnowServiceImpl.getSkcKnowById(appId, true);
            if (know != null) {
                appInfo.setTitle(know.getTitle());
                appInfo.setId(know.getId());
                appInfo.setUrl("/knowview/" + know.getId());
                appInfo.setUserKey(know.getCuserkey());
                return appInfo;
            }
        }
        if (F2EObjectT.TAG.name().equals(appKey)) {
            SkcTag tag = skcTagServiceImpl.getTagByNameOrKey(appId);
            if (tag != null) {
                appInfo.setTitle(tag.getName());
                appInfo.setId(tag.getTagkey());
                appInfo.setUserKey(tag.getCuserkey());
                return appInfo;
            }
        }
        if (F2EObjectT.KNOW_VERSION.name().equals(appKey)) {
            SkcKnowVersion version = skcKnowVersionServiceImpl.getSkcKnowVersionById(appId);
            if (version != null) {
                appInfo.setTitle(version.getTitle());
                appInfo.setId(version.getId());
                appInfo.setUserKey(version.getCuserkey());
                return appInfo;
            }
        }
        return null;
    }
}
