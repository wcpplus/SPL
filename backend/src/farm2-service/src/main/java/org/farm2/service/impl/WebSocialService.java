package org.farm2.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.domain.MinAppInfo;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.skc.domain.SkcKnow;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Component
@Slf4j
public class WebSocialService {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;

    /**
     * 加载社交业务模型信息
     *
     * @param f2EObjectT
     * @param appid
     * @return
     */
    public MinAppInfo getMinAppInfo(F2EObjectT f2EObjectT, String appid) {
        MinAppInfo info = new MinAppInfo();
        if (f2EObjectT.equals(F2EObjectT.KNOW)) {
            SkcKnow skcknow = skcKnowServiceImpl.getSkcKnowById(appid);
            info.setTitle(skcknow.getTitle());
            info.setId(skcknow.getId());
            info.setCuser(farmUserService.getMinUserByLoginName(skcknow.getCuserkey()));
            return info;
        }
        throw new RuntimeException("未注册社交业务模型信息");
    }

    /**
     * 解析社交业务对象的作者登录名（用于评价等事件携带对象用户）。
     * 未注册的模型或对象不存在时返回 null，不影响业务本身。
     *
     * @param appModel
     * @param appid
     * @return 对象作者登录名；无法解析时返回 null
     */
    public String getAppCuserKey(F2EObjectT appModel, String appid) {
        try {
            MinAppInfo info = getMinAppInfo(appModel, appid);
            if (info.getCuser() != null) {
                return info.getCuser().getLoginname();
            }
        } catch (Exception e) {
            log.warn("解析评价对象作者失败，事件将不携带对象用户:" + appModel + ":" + appid, e);
        }
        return null;
    }

    /**
     * 发送一个分享的知识消息
     *
     * @param appId
     * @param appModel
     * @param roleKeys
     */
    /**
     * 分享知识：展开目标角色→按人去重→逐人发布 KNOW.SHARE 事件。
     * <p>站内通知由"事件消息注册"的规则触发（动作执行人=收件人，接收人选"事件触发者"）。
     *
     * @return 实际收件人数（同一人命中多角色只计一次）
     */
    @Transactional
    public int sendShareToMsg(String appId, String appModel, List<String> roleKeys) {
        if (!F2EObjectT.KNOW.name().equals(appModel)) {
            return 0;
        }
        SkcKnow know = skcKnowServiceImpl.getSkcKnowById(appId);
        if (know == null || StringUtils.isBlank(know.getTitle())) {
            return 0;
        }
        var sharer = FarmUserContextLoader.getCurrentUser();
        String sharerKey = sharer != null ? sharer.getLoginname() : "NONE";
        String sharerName = sharer != null && sharer.getName() != null ? sharer.getName() : sharerKey;

        //展开角色→按人去重（多角色命中同一人只通知一次）
        Set<String> receivers = new LinkedHashSet<>();
        for (String roleKey : roleKeys) {
            if (StringUtils.isNotBlank(roleKey)) {
                Set<String> userKeys = farmUserService.getUserkeysByRole(roleKey);
                if (userKeys != null) {
                    receivers.addAll(userKeys);
                }
            }
        }

        int num = 0;
        for (String receiverKey : receivers) {
            try {
                Farm2Events.builder(F2EObjectT.KNOW, appId, F2EActionT.SHARE)
                        .subject(know.getTitle())
                        .content(sharerName + " 分享了知识「" + know.getTitle() + "」")
                        .text("sharer", sharerKey)
                        .text("sharer_name", sharerName)
                        .operatorLoginName(receiverKey)
                        //对象属主=知识作者，保持"对象作者"路由语义
                        .objectOwner(know.getCuserkey())
                        .emit();
                num++;
            } catch (Exception e) {
                //单个收件人发布失败不连累其余人
                log.warn("知识分享事件发布失败，跳过该收件人: receiver={} know={} {}",
                        receiverKey, appId, e.getMessage());
            }
        }
        return num;
    }
}
