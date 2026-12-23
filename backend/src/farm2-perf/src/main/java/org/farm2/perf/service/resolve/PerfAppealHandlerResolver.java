package org.farm2.perf.service.resolve;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.perf.dao.PerfAppealHandlerMapper;
import org.farm2.perf.domain.NameRow;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 申诉处理人解析服务（P5-R3a，详设 §20.4）。
 *
 * <p>处理人解析组件的服务层门面，三消费方统一走这里：
 * ①handler-candidates 候选人列表；②开始公示零处理人硬闸（{@link #hasHandler}）；
 * ③全部处理写口的撤权/停用硬校（{@link #isEnabledHolder}）。
 *
 * <p>默认角色/默认菜单的虚拟授权参数在本层解析为 KEYID/MENUKEY 列表下推 SQL，
 * 与 {@code ActionsServiceImpl#getActionsKeysByUserKey} 的登录装配同口径；
 * 五语义对齐说明见 {@link org.farm2.perf.dao.PerfAppealHandlerMapper} 类注释。
 *
 * @author farm2-perf
 */
@Service
public class PerfAppealHandlerResolver {

    /** 默认授权角色参数（角色 KEYID 逗号列表，虚拟合并不写 user_role） */
    public static final String PARAM_DEFAULT_ROLES = "farm2.config.permission.default.roles";
    /** 默认菜单参数（MENUKEY 逗号列表） */
    public static final String PARAM_DEFAULT_MENUS = "farm2.config.permission.default.menus";

    private final PerfAppealHandlerMapper handlerMapper;
    private final FarmParameter farmParameter;

    public PerfAppealHandlerResolver(PerfAppealHandlerMapper handlerMapper,
                                     FarmParameter farmParameter) {
        this.handlerMapper = handlerMapper;
        this.farmParameter = farmParameter;
    }

    /** 启用且持有指定动作键的全部候选人（登录名+姓名），按登录名排序。 */
    public List<NameRow> findCandidates(String actionKey) {
        return handlerMapper.findCandidates(actionKey, defaultRoleKeys(), defaultMenuKeys());
    }

    /** 启用持权候选人数；零处理人硬闸与总台 zeroHandler 软告警共用。 */
    public int handlerCount(String actionKey) {
        return handlerMapper.countCandidates(actionKey, defaultRoleKeys(), defaultMenuKeys());
    }

    /** 零处理人硬闸语义糖：候选人为 0 即 true。 */
    public boolean hasHandler(String actionKey) {
        return handlerCount(actionKey) > 0;
    }

    /**
     * 单账号启用＋持权硬校（写口四步硬校第 1/2 步合并的当前读）。
     * 账号停用、TYPE=9 接口账号、撤权均返 false；type=3 管理员与虚拟默认角色口径同 FarmActionCheck。
     */
    public boolean isEnabledHolder(String loginname, String actionKey) {
        if (StringUtils.isBlank(loginname) || StringUtils.isBlank(actionKey)) {
            return false;
        }
        return handlerMapper.countHolding(loginname, actionKey,
                defaultRoleKeys(), defaultMenuKeys()) > 0;
    }

    /** 解析默认授权角色 KEYID 列表：NONE/空白项跳过（与 ActionsServiceImpl.resolveDefaultRoles 同尺）。 */
    private List<String> defaultRoleKeys() {
        return normalize(farmParameter.getStringListParameter(PARAM_DEFAULT_ROLES));
    }

    /** 解析默认菜单 MENUKEY 列表：NONE/空白项跳过。 */
    private List<String> defaultMenuKeys() {
        return normalize(farmParameter.getStringListParameter(PARAM_DEFAULT_MENUS));
    }

    private List<String> normalize(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String item : raw) {
            if (StringUtils.isNotBlank(item) && !"NONE".equalsIgnoreCase(item.trim())) {
                out.add(item.trim());
            }
        }
        return out;
    }
}
