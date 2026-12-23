package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dao.HrCheckinRecordDao;
import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.dao.LocalOuterDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalOuter;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.openplatform.api.OpenApiDataHandle;
import org.farm2.openplatform.dto.TpCheckin;
import org.farm2.openplatform.dto.TpOrg;
import org.farm2.openplatform.dto.TpUser;
import org.farm2.openplatform.enums.TpSource;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 人事域的开放平台数据处理器
 * <p>
 * 落地三条线（均为"全量比对"语义，每次拉取都是真相，天然自愈）：
 * <ul>
 *     <li><b>机构</b> → {@code FARM2_LOCAL_ORG}：{@code CODE = "<渠道>_<第三方部门ID>"}，
 *         {@code SOURCE = 渠道}；父先于子插入，第二轮回写 {@code PARENTID} 并刷 {@code TREECODE}；
 *         远端已无 → 软删 {@code STATE='0'}；</li>
 *     <li><b>人员</b> → {@code FARM2_LOCAL_OUTER}：{@code SOURCE/EXUSERID/EXDEPTID/EXNAME/STATE}；
 *         <b>不自动建 LOCAL_USER</b>（登录名/初始密码/默认岗位/角色属独立产品决策）；
 *         离职或远端已无 → 软删 {@code STATE='0'}；</li>
 *     <li><b>考勤</b> → {@code hr_checkin_record}：打卡流水按 (人,日) 聚合为天级记录（一人一天一条），
 *         以 {@code (SOURCE, EXUSERID, WORKDATE)} 为幂等键 upsert；多班次只合并标注、不求和。</li>
 * </ul>
 *
 * @author farm2-hr
 */
@Component
@Slf4j
public class HrOpenApiDataHandle implements OpenApiDataHandle {

    /**
     * 未匹配到本地员工时的占位值（数据库规范：无关联填 'NONE'）
     */
    private static final String NONE = "NONE";

    /**
     * 软删状态（禁用）
     */
    private static final String STATE_DISABLED = "0";

    /**
     * 正常状态（开放）
     */
    private static final String STATE_OPEN = "1";

    /**
     * RAWDATA 单行最大字符数（TEXT 上限 65535 字节，utf8 下中文占 3 字节，留出余量）
     */
    private static final int RAWDATA_MAX_CHARS = 20000;

    @Autowired
    private LocalOrgServiceInter localOrgService;
    @Autowired
    private LocalOrgDao localOrgDao;
    @Autowired
    private LocalOuterDao localOuterDao;
    @Autowired
    private HrCheckinRecordDao hrCheckinRecordDao;
    @Autowired
    private AttendanceDayMerger attendanceDayMerger;

    @Override
    @Transactional
    public void onOrgs(TpSource src, List<TpOrg> orgs) {
        if (orgs == null || orgs.isEmpty()) {
            log.info("[人事接入] {} 机构全量为空，跳过本轮同步", src.name());
            return;
        }
        String source = src.name();
        FarmUserContext user = currentUser();

        // 1. 远端机构索引（第三方部门ID → 机构）
        Map<String, TpOrg> remote = new LinkedHashMap<>();
        for (TpOrg org : orgs) {
            if (org.getExId() != null && !org.getExId().isBlank()) {
                remote.put(org.getExId(), org);
            }
        }

        // 2. 本地同来源机构索引（CODE = "<渠道>_<第三方部门ID>"）
        Map<String, LocalOrg> local = new LinkedHashMap<>();
        for (LocalOrg org : localOrgDao.find(List.of(new DBRule("SOURCE", source, "=")))) {
            local.put(org.getCode(), org);
        }

        // 3. 拓扑排序（父先于子），保证插入顺序稳定
        List<TpOrg> sorted = sortByDepth(remote);

        // 4. 第一轮：新增 / 更新
        Map<String, String> exIdToLocalId = new HashMap<>(sorted.size() * 2);
        int inserted = 0;
        int updated = 0;
        for (TpOrg org : sorted) {
            String code = source + "_" + org.getExId();
            LocalOrg exist = local.get(code);
            LocalOrg target;
            if (exist == null) {
                target = new LocalOrg();
                target.setCode(code);
                target.setName(org.getName());
                target.setSource(source);
                target.setState(STATE_OPEN);
                target.setParentid(null);
                target.setSortcode(org.getOrderNum() > 0 ? org.getOrderNum() : null);
                FarmDbFields.initInsertBean(target, user);
                localOrgService.insertLocalOrgEntity(target);
                inserted++;
            } else {
                target = exist;
                boolean changed = false;
                if (!Objects.equals(exist.getName(), org.getName())) {
                    exist.setName(org.getName());
                    changed = true;
                }
                if (org.getOrderNum() > 0 && !Objects.equals(exist.getSortcode(), org.getOrderNum())) {
                    exist.setSortcode(org.getOrderNum());
                    changed = true;
                }
                //远端仍在 → 本地被软删的恢复开放
                if (!STATE_OPEN.equals(exist.getState())) {
                    exist.setState(STATE_OPEN);
                    changed = true;
                }
                if (changed) {
                    FarmDbFields.initUpdateBean(exist, user);
                    localOrgService.editLocalOrgEntity(exist);
                    updated++;
                }
            }
            exIdToLocalId.put(org.getExId(), target.getId());
        }

        // 5. 第二轮：回写父机构（父先于子已保证父在 Map 中），并刷 TREECODE
        int linked = 0;
        for (TpOrg org : sorted) {
            String parentExId = org.getExParentId();
            if (parentExId == null || parentExId.isBlank() || "0".equals(parentExId)) {
                continue;
            }
            String localId = exIdToLocalId.get(org.getExId());
            String parentLocalId = exIdToLocalId.get(parentExId);
            if (localId == null || parentLocalId == null) {
                continue;
            }
            LocalOrg save = localOrgService.getLocalOrgById(localId);
            if (save != null && !parentLocalId.equals(save.getParentid())) {
                save.setParentid(parentLocalId);
                FarmDbFields.initUpdateBean(save, user);
                localOrgService.editLocalOrgEntity(save);
                // editLocalOrgEntity 不会自动重算 treecode（项目既有约定），需显式刷
                localOrgService.rebuildTreeCode(localId);
                linked++;
            }
        }

        // 6. 软删：本地有、远端已无
        int disabled = 0;
        for (LocalOrg org : local.values()) {
            if (org.getId() == null || STATE_DISABLED.equals(org.getState())) {
                continue;
            }
            String exId = exIdOf(org.getCode(), source);
            if (exId != null && remote.containsKey(exId)) {
                continue;
            }
            org.setState(STATE_DISABLED);
            FarmDbFields.initUpdateBean(org, user);
            localOrgDao.update(org);
            disabled++;
        }
        log.info("[人事接入] {} 机构同步完成：新增 {}，更新 {}，挂接 {}，软删 {}", source, inserted, updated, linked, disabled);
    }

    @Override
    @Transactional
    public void onUsers(TpSource src, List<TpUser> users) {
        if (users == null || users.isEmpty()) {
            log.info("[人事接入] {} 人员全量为空，跳过本轮同步", src.name());
            return;
        }
        String source = src.name();
        FarmUserContext user = currentUser();

        Map<String, LocalOuter> local = new LinkedHashMap<>();
        for (LocalOuter outer : localOuterDao.findBySource(source)) {
            local.put(outer.getExuserid(), outer);
        }

        int inserted = 0;
        int updated = 0;
        int disabled = 0;
        Set<String> remoteIds = new HashSet<>();
        for (TpUser tp : users) {
            String exUserId = tp.getExId();
            if (exUserId == null || exUserId.isBlank()) {
                continue;
            }
            remoteIds.add(exUserId);
            LocalOuter exist = local.get(exUserId);
            //离职（远端状态非激活）→ 软删
            if (tp.isLeft()) {
                if (exist != null && !STATE_DISABLED.equals(exist.getState())) {
                    exist.setState(STATE_DISABLED);
                    FarmDbFields.initUpdateBean(exist, user);
                    localOuterDao.update(exist);
                    disabled++;
                }
                continue;
            }
            if (exist == null) {
                //不自动建 LOCAL_USER：LOGINNAME 留空，由管理员手动绑定
                LocalOuter outer = new LocalOuter();
                outer.setSource(source);
                outer.setExuserid(exUserId);
                outer.setExdeptid(tp.getExDeptId());
                outer.setExname(tp.getName());
                outer.setState(STATE_OPEN);
                FarmDbFields.initInsertBean(outer, user);
                localOuterDao.insert(outer);
                inserted++;
            } else {
                boolean changed = false;
                if (!Objects.equals(exist.getExdeptid(), tp.getExDeptId())) {
                    exist.setExdeptid(tp.getExDeptId());
                    changed = true;
                }
                if (!Objects.equals(exist.getExname(), tp.getName())) {
                    exist.setExname(tp.getName());
                    changed = true;
                }
                if (!STATE_OPEN.equals(exist.getState())) {
                    exist.setState(STATE_OPEN);
                    changed = true;
                }
                if (changed) {
                    FarmDbFields.initUpdateBean(exist, user);
                    localOuterDao.update(exist);
                    updated++;
                }
            }
        }

        // 远端已无（离职/删除）→ 软删
        List<String> toDisable = new ArrayList<>();
        for (LocalOuter outer : local.values()) {
            if (outer.getId() == null || STATE_DISABLED.equals(outer.getState())) {
                continue;
            }
            if (!remoteIds.contains(outer.getExuserid())) {
                toDisable.add(outer.getId());
            }
        }
        if (!toDisable.isEmpty()) {
            disabled += localOuterDao.disableByIds(toDisable, FarmTimeTool.getTimeDate14(),
                    user == null ? NONE : user.getLoginname());
        }
        log.info("[人事接入] {} 人员同步完成：新增 {}，更新 {}，软删 {}", source, inserted, updated, disabled);
    }

    @Override
    @Transactional
    public void onCheckins(TpSource src, List<TpCheckin> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        String source = src.name();
        FarmUserContext user = currentUser();
        String receiveTime = FarmTimeTool.getTimeDate14();

        //第三方用户ID → 本地登录名（通过 LOCAL_OUTER 的绑定关系反查；未绑定填 NONE）
        Map<String, String> userKeyMap = new HashMap<>();
        for (LocalOuter outer : localOuterDao.findBySource(source)) {
            if (outer.getExuserid() != null && outer.getLoginname() != null && !outer.getLoginname().isBlank()) {
                userKeyMap.put(outer.getExuserid(), outer.getLoginname());
            }
        }

        //打卡流水 → 天级（一人一天一条）：多班次合并到 PUNCHTIMES，状态合并到 DAYSTATUS
        List<HrCheckinRecord> days;
        try {
            days = attendanceDayMerger.merge(source, records, userKeyMap);
        } catch (RuntimeException e) {
            //阶段标记：区分「聚合失败」与「入库失败」，异常信息直接进同步摘要
            throw new IllegalStateException("打卡聚合失败（流水 " + records.size() + " 条）：" + e.getMessage(), e);
        }
        int inserted = 0;
        int updated = 0;
        for (int idx = 0; idx < days.size(); idx++) {
            HrCheckinRecord day = days.get(idx);
            try {
                clipToColumn(day);
                HrCheckinRecord record = hrCheckinRecordDao.findByDayKey(source, day.getExuserid(), day.getWorkdate());
                if (record == null) {
                    day.setReceivetime(receiveTime);
                    day.setState(STATE_OPEN);
                    FarmDbFields.initInsertBean(day, user);
                    hrCheckinRecordDao.insert(day);
                    inserted++;
                } else {
                    //天级覆盖式更新：状态/打卡串每轮全量重算（补卡、请假审批变化当轮即可反映）
                    record.setExrecordid(day.getExrecordid());
                    record.setUserkey(day.getUserkey());
                    record.setCheckintime(day.getCheckintime());
                    record.setCheckintype(day.getCheckintype());
                    record.setExceptiontype(day.getExceptiontype());
                    record.setDaystatus(day.getDaystatus());
                    record.setPunchtimes(day.getPunchtimes());
                    record.setPunchcount(day.getPunchcount());
                    record.setLocation(day.getLocation());
                    record.setDevicename(day.getDevicename());
                    record.setRawdata(day.getRawdata());
                    record.setReceivetime(receiveTime);
                    record.setState(STATE_OPEN);
                    FarmDbFields.initUpdateBean(record, user);
                    hrCheckinRecordDao.update(record);
                    updated++;
                }
            } catch (RuntimeException e) {
                //失败定位到具体人/日，避免整批回滚后无法定位是哪条数据写不进去
                throw new IllegalStateException("第 " + (idx + 1) + "/" + days.size() + " 条（"
                        + day.getExuserid() + "@" + day.getWorkdate() + "）天级入库失败：" + e.getMessage(), e);
            }
        }
        log.info("[人事接入] {} 考勤天级入库完成：流水 {} 条聚合为 {} 天，新增 {}，更新 {}",
                source, records.size(), days.size(), inserted, updated);
    }

    /**
     * 按列宽裁剪天级记录（入库前最后一道防线）
     * <p>
     * LOCATION/DEVICENAME/PUNCHTIMES 由当日多次打卡拼接，企业打卡点/设备名较多时会超出列宽；
     * 本方法又为整批事务，任一行超长会回滚全部天级数据。表为 utf8 三字节编码，
     * 四字节字符（emoji、部分生僻字）也会导致整批写入失败，故一并剔除。
     *
     * @param day 天级记录
     */
    private void clipToColumn(HrCheckinRecord day) {
        day.setExuserid(safeText(day.getExuserid(), 64));
        day.setExrecordid(safeText(day.getExrecordid(), 64));
        day.setUserkey(safeText(day.getUserkey(), 32));
        day.setDaystatus(safeText(day.getDaystatus(), 128));
        day.setPunchtimes(safeText(day.getPunchtimes(), 256));
        day.setLocation(safeText(day.getLocation(), 256));
        day.setDevicename(safeText(day.getDevicename(), 128));
        //RAWDATA 为 TEXT（65535 字节，utf8 下中文占 3 字节），按字符数保守限制
        day.setRawdata(safeText(day.getRawdata(), RAWDATA_MAX_CHARS));
    }

    /**
     * 剔除四字节字符并截断到指定长度
     *
     * @param text     原值
     * @param maxChars 最大字符数
     * @return 安全值
     */
    private String safeText(String text, int maxChars) {
        if (text == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder(Math.min(text.length(), maxChars));
        for (int i = 0; i < text.length() && sb.length() < maxChars; i++) {
            char ch = text.charAt(i);
            if (Character.isSurrogate(ch)) {
                //跳过代理对（非 BMP 字符）：utf8 列无法存储四字节字符
                continue;
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    /**
     * 拓扑排序：按深度升序（父先于子），同深度按第三方部门ID字典序，保证插入顺序稳定
     *
     * @param remote 远端机构索引
     * @return 排序后的机构列表
     */
    private List<TpOrg> sortByDepth(Map<String, TpOrg> remote) {
        Map<String, Integer> depthMap = new HashMap<>(remote.size() * 2);
        for (TpOrg org : remote.values()) {
            depthMap.put(org.getExId(), depthOf(org, remote, depthMap));
        }
        List<TpOrg> sorted = new ArrayList<>(remote.values());
        sorted.sort(Comparator.comparingInt((TpOrg o) -> depthMap.getOrDefault(o.getExId(), 0))
                .thenComparing(TpOrg::getExId));
        return sorted;
    }

    /**
     * 计算机构深度（根=0）；带防环上限，避免异常配置导致死循环
     *
     * @param org      当前机构
     * @param remote   远端机构索引
     * @param depthMap 深度缓存
     * @return 深度
     */
    private int depthOf(TpOrg org, Map<String, TpOrg> remote, Map<String, Integer> depthMap) {
        int depth = 0;
        String parent = org.getExParentId();
        int guard = 0;
        while (parent != null && !parent.isBlank() && !"0".equals(parent) && guard++ < 64) {
            if (depthMap.containsKey(parent)) {
                depth += depthMap.get(parent) + 1;
                break;
            }
            TpOrg parentOrg = remote.get(parent);
            if (parentOrg == null) {
                break;
            }
            depth++;
            parent = parentOrg.getExParentId();
        }
        return depth;
    }

    /**
     * 从本地机构编码中解析第三方部门ID
     *
     * @param code   本地编码（<渠道>_<第三方部门ID>）
     * @param source 渠道
     * @return 第三方部门ID，无法解析返回 null
     */
    private String exIdOf(String code, String source) {
        if (code == null) {
            return null;
        }
        String prefix = source + "_";
        return code.startsWith(prefix) ? code.substring(prefix.length()) : null;
    }

    /**
     * 取当前操作人（定时/手动拉取时为系统合成身份）
     *
     * @return 操作人
     */
    private FarmUserContext currentUser() {
        return FarmUserContextLoader.getCurrentUser();
    }
}