package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * F6-2 注册行定位公共件：按注册 key（REGKEY）短缓存定位 + 接口账号白名单；
 * F6-3 起事件身份（EVENTKEY）反查同收口于本类。
 *
 * <p>逐行处理器、Excel 服务、开放查询端点与事件注入 Handle 共用同一套定位口径，
 * 避免逻辑双份漂移。REGKEY 路径未命中不缓存 null（防缓存空值语义歧义）；
 * EVENTKEY 路径空列表入缓存挡事件洪流；缓存撕毁由注册行四写路径负责。
 *
 * @author farm2-perf
 */
@Component
public class PerfRegisterLocator {

    private final PerfDataRegisterDao registerDao;

    public PerfRegisterLocator(PerfDataRegisterDao registerDao) {
        this.registerDao = registerDao;
    }

    /** 启用注册行（STATE=1）：缓存命中直接返回，未命中查库并回填；无命中返 null */
    public PerfDataRegister locateEnabled(String regKey) {
        if (regKey == null || regKey.isBlank()) {
            return null;
        }
        String key = PerfDataConstants.regKeyCacheKey(regKey);
        FarmCaches caches = FarmCaches.getInstance();
        Object cached = caches.isCacheData(key, FarmCacheKeys.PERF_DATA_REGISTER)
                ? caches.getCacheData(key, FarmCacheKeys.PERF_DATA_REGISTER) : null;
        if (cached instanceof PerfDataRegister reg) {
            return reg;
        }
        PerfDataRegister found = registerDao.findEnabledByRegKey(regKey);
        if (found != null) {
            caches.putCacheData(key, found, FarmCacheKeys.PERF_DATA_REGISTER);
        }
        return found;
    }

    /** 同 regKey 非删除态（1/0）注册行：启用查询 miss 后据此区分停用与从未注册 */
    public PerfDataRegister locateActive(String regKey) {
        if (regKey == null || regKey.isBlank()) {
            return null;
        }
        return registerDao.findActiveByRegKey(regKey);
    }

    /**
     * F6-3 事件通用绑定：按事件身份查全部启用注册行，读穿透短缓存。
     *
     * <p>事件总线是高频通道、绝大多数外部事件无人绑定，故<b>空列表同样缓存</b>，
     * 避免无关事件逐条打库；注册行新建/改绑/删除的四写路径均精准撕毁本 key
     * （{@link PerfDataConstants#eventCacheKey}），绑定热生效不受空缓存影响。
     * 列表结构不可变（add/remove 拒绝），但元素实体为缓存共享对象，
     * 元素级只读靠调用方约定——事件链路只允许 getter，禁止 set 回写。
     */
    public List<PerfDataRegister> locateByEventKey(String eventKey) {
        if (eventKey == null || eventKey.isBlank()) {
            return List.of();
        }
        String key = PerfDataConstants.eventCacheKey(eventKey);
        FarmCaches caches = FarmCaches.getInstance();
        Object cached = caches.isCacheData(key, FarmCacheKeys.PERF_DATA_REGISTER)
                ? caches.getCacheData(key, FarmCacheKeys.PERF_DATA_REGISTER) : null;
        if (cached instanceof List<?> list) {
            return list.stream()
                    .filter(PerfDataRegister.class::isInstance)
                    .map(PerfDataRegister.class::cast)
                    .toList();
        }
        List<PerfDataRegister> found = List.copyOf(registerDao.findEnabledByEventKey(eventKey));
        caches.putCacheData(key, found, FarmCacheKeys.PERF_DATA_REGISTER);
        return found;
    }

    /**
     * 开放接口注册行清单：仅启用（STATE=1）且当前接口账号可用的注册行，
     * 可选注册名包含匹配/主体类型精确过滤，按位次升序。
     *
     * <p>停用（0）、软删（9，findAllActive 本就不返）、他账号白名单专属行一律不出现，
     * 连存在性都不外露，与推送行级 ACCOUNT_NOT_ALLOWED、停用 REGISTER_DISABLED 口径同源。
     * 注册行为治理配置、量级为几十到几百行，全表内存过滤可接受，故不新增 SQL 路径。
     */
    public List<PerfDataRegister> listEnabledAllowed(String apiUser, String regName, String subjectType) {
        String nameFilter = regName == null ? null : regName.trim();
        String typeFilter = subjectType == null ? null : subjectType.trim();
        return registerDao.findAllActive().stream()
                .filter(reg -> PerfDataConstants.REG_STATE_ACTIVE.equals(reg.getState()))
                .filter(reg -> isAccountAllowed(reg, apiUser))
                .filter(reg -> nameFilter == null || nameFilter.isEmpty()
                        || (reg.getRegname() != null && reg.getRegname().contains(nameFilter)))
                .filter(reg -> typeFilter == null || typeFilter.isEmpty()
                        || typeFilter.equals(reg.getSubjecttype()))
                .sorted(Comparator.comparing(PerfDataRegister::getSortcode,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** 接口账号白名单：ALLOWEDUSERS 空=任意账号放行；非空时 loginname 必须在清单内 */
    public boolean isAccountAllowed(PerfDataRegister register, String apiUser) {
        String raw = register.getAllowedusers();
        if (raw == null || raw.isBlank()) {
            return true;
        }
        List<String> allowed = JSON.parseArray(raw, String.class);
        return apiUser != null && allowed.contains(apiUser);
    }
}
