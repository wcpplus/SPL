package org.farm2.main.cecurity.service;

import java.util.List;

/**
 * 登录用户隐式权限（框架级，非角色配置）。
 * <p>
 * 这批通配 key 原由 {@link FarmActionCheck} 在校验时临时追加，不随
 * /api/current/user 下发，导致前端无法实现同口径的按钮显隐。现抽为常量：
 * <ul>
 *   <li>随 /api/current/user 一并下发（implicitActions 字段）；</li>
 *   <li><b>始终全覆盖、豁免"具体权限点收窄"规则</b>——管理员在对应域配了
 *       具体权限节点，不影响全体登录用户的框架基础浏览能力。</li>
 * </ul>
 */
public class FarmImplicitActions {
    public static final List<String> KEYS = List.of(
            "search*", "wknow*", "wtag*", "resourcefile*", "wchat*", "wtype*");
}
