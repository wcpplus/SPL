package org.farm2.main.cecurity.service;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.service.ActionsServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * 自定义权限校验方法，作用在controller注解上
 *
 * 预置权限：SYS.login:必须登录
 *
 * 判定顺序（对每个待校验 key，大写、整串匹配）：
 * 1. 精确授权：用户持有与 key 完全相等的权限 → 通过；
 * 2. 隐式通配：框架级隐式 key（见 FarmImplicitActions）→ 始终通过（豁免收窄）；
 * 3. 配置通配：用户持有的角色配置通配 key 能匹配时，仅当该 key 不是
 *    "具体权限点"（权限节点上显式定义的非通配 key）才通过——
 *    一旦某动作被配成具体权限点，通配符不再收口，必须显式授权。
 */
@Component("farmAction")
public class FarmActionCheck implements ActionPermissionFace {
    @Autowired
    private ActionsServiceInter actionsServiceImpl;

    @Override
    public boolean has(String... keys) {
        FarmUserContext userContext = FarmUserContextLoader.getCurrentUser();
        if (Arrays.stream(keys).toList().contains("SYS.login")) {
            if (!FarmUserContextLoader.isLogin()) {
                throw new RuntimeException("登录状态异常,请立即登录系统");
            }
            if (keys.length == 1) {
                //仅包含SYS.login的时候，直接通过
                return true;
            }
        }
        if (userContext != null && userContext.getType().equals("3")) {
            //管理员有权限
            return true;
        }
        List<String> userkeys = null;
        if (userContext == null) {
            userkeys = new ArrayList<>();
        } else {
            userkeys = userContext.getActions();
        }
        boolean isNeedLogin = FarmParameter.getInstance().getBooleanParameter("farm2.config.permission.login.need");
        //框架级隐式通配 key（全员基础浏览能力，豁免具体权限点收窄）
        List<String> implicitKeys = new ArrayList<>();
        if (!isNeedLogin || (isNeedLogin && userContext != null)) {
            implicitKeys.addAll(FarmImplicitActions.KEYS);
        }
        //具体权限点全集（命中则配置通配不放行）
        Set<String> concretePoints = actionsServiceImpl.getConcreteActionKeys();
        for (String key : keys) {
            String target = key.trim().toUpperCase();
            //1.精确授权
            for (String actionKey : userkeys) {
                if (actionKey.trim().toUpperCase().equals(target)) {
                    return true;
                }
            }
            //2.隐式通配（框架级，全覆盖）
            for (String pattern : implicitKeys) {
                if (matchWildcard(target, pattern)) {
                    return true;
                }
            }
            //3.配置通配：目标已被定义为具体权限点则不收口
            if (concretePoints.contains(target)) {
                continue;
            }
            for (String actionKey : userkeys) {
                if (actionKey.contains("*") && matchWildcard(target, actionKey)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 通配匹配：pattern 中的 * 转为 .*，按整串正则匹配（不区分大小写，调用方均大写）
     */
    private boolean matchWildcard(String targetUpper, String pattern) {
        String regex = pattern.trim().toUpperCase().replace("*", ".*");
        return targetUpper.matches(regex);
    }
}
