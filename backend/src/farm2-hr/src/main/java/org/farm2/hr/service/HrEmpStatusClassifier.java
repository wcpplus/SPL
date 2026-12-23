package org.farm2.hr.service;

import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 员工任职状态单点分类器：员工管理筛选/富化与 LocalUserHrInfoFace 共用同一推导口径，禁止各处复制。
 * <p>
 * 口径（与用户管理前端历史兜底一致）：
 * 生命周期最新有效事件优先——1 入职=试用、2 转正=正式、3 离职、4 退休；
 * 无事件但有当前主岗（ISMAIN=1/STATE=1/ENDDATE=NONE）→ 正式(推定，inferred=true)；
 * 两者皆无 → 0 未入职（全集差集得到）。全集已在 auth 查询层排除 STATE=9 删除账号与 TYPE=9 接口账号。
 * <p>
 * 管理员账号（TYPE='3'，如 sysadmin）不是员工：仍保留在全集 universe 中（绩效"在不在册"等判断口径不变），
 * 但未入职差集（状态 0）在本类内部单点排除，员工管理/门户弹窗/合同筛选/AI 名册等所有消费方自动同口径，
 * 禁止各消费方再自行查管理员集合二次排除。
 * <p>
 * 每次 load 四条轻量全量 SQL（状态事件复用既有 getCurrentStates 全表取数、主岗只取 distinct USERKEY、
 * 入职日取 EVENT=1、管理员登录名集合），千人量级均为小结果集；不调用带维度名 N+1 的 getCurrentMainsInfo
 * （那只用于本页富化）。
 *
 * @author SPL
 */
@Component
public class HrEmpStatusClassifier {

    /** 未入职：无事件且无主岗（虚拟分类，不落库，按全集差集求） */
    public static final String STATUS_NOT_ONBOARD = "0";
    public static final String STATUS_PROBATION = "1";
    public static final String STATUS_REGULAR = "2";
    public static final String STATUS_LEAVE = "3";
    public static final String STATUS_RETIRE = "4";

    private final LocalUserServiceInter localUserService;
    private final HrEmpPositionDao hrEmpPositionDao;
    private final HrEmpLifecycleDao hrEmpLifecycleDao;
    private final HrEmpLifecycleServiceInter hrEmpLifecycleService;

    public HrEmpStatusClassifier(LocalUserServiceInter localUserService,
                                 HrEmpPositionDao hrEmpPositionDao,
                                 HrEmpLifecycleDao hrEmpLifecycleDao,
                                 HrEmpLifecycleServiceInter hrEmpLifecycleService) {
        this.localUserService = localUserService;
        this.hrEmpPositionDao = hrEmpPositionDao;
        this.hrEmpLifecycleDao = hrEmpLifecycleDao;
        this.hrEmpLifecycleService = hrEmpLifecycleService;
    }

    /** 一次性加载全员分类快照（筛选求集合、本页富化都从快照取，不在一次请求里重复全量查询） */
    public Snapshot load() {
        List<String> universeList = localUserService.findActiveLoginnames();
        Set<String> universe = new HashSet<>(universeList);
        //管理员账号（TYPE='3'）单点排除口：只从"未入职"差集剔除，不挪出 universe（在册判断口径不动）
        Set<String> adminKeys = new HashSet<>(localUserService.findAdminLoginnames());

        //最新有效事件（1试用/2正式/3离职/4退休）；全表取数后内存过滤
        Map<String, String> eventStatus = new HashMap<>();
        if (!universe.isEmpty()) {
            for (Map<String, Object> row : hrEmpLifecycleService.getCurrentStates(universeList)) {
                Object userkey = row.get("USERKEY");
                Object code = row.get("STATUSCODE");
                if (userkey != null && code != null) {
                    eventStatus.put(String.valueOf(userkey), String.valueOf(code));
                }
            }
        }

        //当前主岗（只取登录名，无维度名 N+1）
        Set<String> mainKeys = new HashSet<>(hrEmpPositionDao.findCurrentMainUserKeys());

        //入职日：EVENT=1 有效事件（不能取 getCurrentStates 的 EVENTDATE——正式员工那是转正日）
        Map<String, String> entryDates = new HashMap<>();
        for (Map<String, Object> row : hrEmpLifecycleDao.findActiveOnboardDates()) {
            Object userkey = row.get("USERKEY");
            Object eventdate = row.get("EVENTDATE");
            if (userkey != null && eventdate != null) {
                entryDates.put(String.valueOf(userkey), String.valueOf(eventdate));
            }
        }

        Map<String, String> statusCodes = new HashMap<>();
        Set<String> inferred = new HashSet<>();
        for (String userkey : universe) {
            String code = eventStatus.get(userkey);
            if (code != null) {
                statusCodes.put(userkey, code);
            } else if (mainKeys.contains(userkey)) {
                //无生命周期事件但有主岗：正式推定（老员工/手工建岗数据）
                statusCodes.put(userkey, STATUS_REGULAR);
                inferred.add(userkey);
            }
        }
        return new Snapshot(universe, statusCodes, inferred, entryDates, adminKeys);
    }

    /** 全员分类快照（不可变视图） */
    public static class Snapshot {
        private final Set<String> universe;
        private final Map<String, String> statusCodes;
        private final Set<String> inferredKeys;
        private final Map<String, String> entryDates;
        private final Set<String> adminKeys;

        Snapshot(Set<String> universe, Map<String, String> statusCodes,
                 Set<String> inferredKeys, Map<String, String> entryDates,
                 Set<String> adminKeys) {
            this.universe = Collections.unmodifiableSet(universe);
            this.statusCodes = Collections.unmodifiableMap(statusCodes);
            this.inferredKeys = Collections.unmodifiableSet(inferredKeys);
            this.entryDates = Collections.unmodifiableMap(entryDates);
            this.adminKeys = Collections.unmodifiableSet(adminKeys);
        }

        /** 员工全集（已排除 STATE=9/TYPE=9；管理员账号仍在其中，在册判断口径不变） */
        public Set<String> universe() {
            return universe;
        }

        /** 管理员账号集合（TYPE='3'，排除逻辑删除）；未入职差集已在 {@link #userkeysByStatuses} 内部吃掉，供口径透明/复用 */
        public Set<String> adminKeys() {
            return adminKeys;
        }

        /** 状态码 1/2/3/4；未入职（0）不在 map 中 */
        public Map<String, String> statusCodes() {
            return statusCodes;
        }

        /** 正式推定员工集合（无事件、有主岗） */
        public Set<String> inferredKeys() {
            return inferredKeys;
        }

        /** 入职日 yyyyMMdd（EVENT=1）；无入职事件无此键 */
        public Map<String, String> entryDates() {
            return entryDates;
        }

        /**
         * 按状态码集合求员工并集：1/2/3/4 按分类 map 收集，0=全集中无状态码者（未入职差集），
         * 未入职差集内部单点排除管理员账号（adminKeys），消费方无需再排。
         * 多码之间是"或"（勾选试用+正式看到两类人）。
         */
        public Set<String> userkeysByStatuses(Set<String> codes) {
            Set<String> result = new HashSet<>();
            if (codes == null || codes.isEmpty()) {
                return result;
            }
            for (String code : codes) {
                if (STATUS_NOT_ONBOARD.equals(code)) {
                    for (String userkey : universe) {
                        if (!statusCodes.containsKey(userkey) && !adminKeys.contains(userkey)) {
                            result.add(userkey);
                        }
                    }
                } else {
                    statusCodes.forEach((k, v) -> {
                        if (v.equals(code)) {
                            result.add(k);
                        }
                    });
                }
            }
            return result;
        }

        /** 入职日在 [from, to]（yyyyMMdd 含边界，null 端不限）的员工集合；无入职日者不命中 */
        public Set<String> userkeysByEntryDate(String from, String to) {
            Set<String> result = new HashSet<>();
            entryDates.forEach((k, d) -> {
                if ((from == null || d.compareTo(from) >= 0) && (to == null || d.compareTo(to) <= 0)) {
                    result.add(k);
                }
            });
            return result;
        }
    }
}
