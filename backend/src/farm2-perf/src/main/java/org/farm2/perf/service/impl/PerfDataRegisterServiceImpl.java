package org.farm2.perf.service.impl;

import com.alibaba.fastjson2.JSON;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.constant.PerfDataSubjectEnum;
import org.farm2.perf.dao.PerfDataBatchDao;
import org.farm2.perf.dao.PerfDataRegisterDao;
import org.farm2.perf.dao.PerfDataValueDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.domain.PerfDataRegister;
import org.farm2.perf.domain.PerfDataValue;
import org.farm2.perf.domain.PerfIndicator;
import org.farm2.perf.domain.PerfIvalue;
import org.farm2.perf.dto.data.PerfDataRegisterSaveDto;
import org.farm2.perf.service.PerfAuditServiceInter;
import org.farm2.perf.service.PerfDataRegisterServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据注册治理服务实现（F6-1，菜单 027）。
 *
 * <p>核心口径：
 * <ul>
 *   <li>坐标段（SUBJECTTYPE/INDID/VALUEKEY）新建后锁定，修改只动治理字段；快照四列保存时从指标值继承，
 *       指标值已删除的僵尸行保留旧快照、不阻断治理字段编辑；</li>
 *   <li>uk(SUBJECTTYPE,INDID,VALUEKEY) 冲突给中文友好报错；SORTCODE 全表作用域走 FarmSortUtils；</li>
 *   <li>短缓存四写路径（新建/修改/删除/停用）精准单撕：坐标 key + 事件 key，不用 clearCache 清全区；</li>
 *   <li>删除=STATE 9 软删+审计，其池行由 F6-5 保留期清理兼扫；池行作废=1→9 软删+逐条审计；</li>
 *   <li>F6-5 M2：池行作废/注册行停用/软删/物理删四个写路径，事务 afterCommit 按指标坐标主动派
 *       {@link PerfExtractionRefresher} 异步刷新（甲案拍板），未定格场次即时撤票重算、定格场次冻结守卫跳过。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfDataRegisterServiceImpl implements PerfDataRegisterServiceInter {

    private final PerfDataRegisterDao registerDao;
    private final PerfDataValueDao valueDao;
    private final PerfDataBatchDao batchDao;
    private final PerfIvalueDao ivalueDao;
    private final PerfIndicatorDao indicatorDao;
    private final PerfAuditServiceInter auditService;
    /**
     * F6-5 M2：池行作废/注册行停用删除后主动派异步刷新（甲案拍板）。
     * 刷新 bean 只依赖 Dao 不反向依赖本服务，无循环依赖；其有界队列/定格守卫/拒绝审计自收口。
     */
    private final PerfExtractionRefresher extractionRefresher;

    public PerfDataRegisterServiceImpl(PerfDataRegisterDao registerDao,
                                       PerfDataValueDao valueDao,
                                       PerfDataBatchDao batchDao,
                                       PerfIvalueDao ivalueDao,
                                       PerfIndicatorDao indicatorDao,
                                       PerfAuditServiceInter auditService,
                                       PerfExtractionRefresher extractionRefresher) {
        this.registerDao = registerDao;
        this.valueDao = valueDao;
        this.batchDao = batchDao;
        this.ivalueDao = ivalueDao;
        this.indicatorDao = indicatorDao;
        this.auditService = auditService;
        this.extractionRefresher = extractionRefresher;
    }

    /*--------------------------------- 读路径 ---------------------------------*/

    @Override
    public DataResult search(DataQuery query) {
        DataResult result = registerDao.queryData(query);
        Map<String, List<String>> zombieMap = loadZombieMap();
        //有效数据量批量统计（当前页一次 GROUP BY，无数据注册行按 0 兜底；只数 STATE=1）
        List<String> pageIds = result.getData().stream()
                .map(r -> r.get("ID"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .toList();
        Map<String, Long> countMap = new HashMap<>();
        if (!pageIds.isEmpty()) {
            for (Map<String, Object> stat : valueDao.countValidByRegisterIds(pageIds)) {
                Object regId = stat.get("REGISTERID");
                Object cnt = stat.get("CNT");
                if (regId != null && cnt instanceof Number num) {
                    countMap.put(regId.toString(), num.longValue());
                }
            }
        }
        for (Map<String, Object> row : result.getData()) {
            Object idObj = row.get("ID");
            String id = idObj == null ? null : idObj.toString();
            List<String> reasons = id == null ? List.of() : zombieMap.getOrDefault(id, List.of());
            row.put("ZOMBIE", reasons.isEmpty() ? "0" : "1");
            row.put("ZOMBIEFLAGS", String.join(",", reasons));
            row.put("DATACOUNT", id == null ? 0L : countMap.getOrDefault(id, 0L));
        }
        return result;
    }

    @Override
    public PerfDataRegister getById(String id) {
        return registerDao.findById(id);
    }

    @Override
    public List<String> zombieReasons(String registerId) {
        return loadZombieMap().getOrDefault(registerId, List.of());
    }

    @Override
    public DataResult searchValues(DataQuery query) {
        return valueDao.queryData(query);
    }

    @Override
    public DataResult searchBatchLog(DataQuery query) {
        return batchDao.queryData(query);
    }

    /*--------------------------------- 写路径：注册行 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String create(PerfDataRegisterSaveDto dto) {
        requireDto(dto);
        String subjectType = requireSubjectType(dto.getSubjecttype());
        String indid = requireText(dto.getIndid(), "指标 ID 不能为空");
        String valuekey = requireText(dto.getValuekey(), "指标值 key 不能为空");

        PerfIvalue ivalue = locateIvalue(indid, valuekey);
        PerfIndicator indicator = indicatorDao.findById(indid);
        if (indicator == null || !"1".equals(indicator.getState())) {
            throw new RuntimeException("指标不存在或已停用，无法注册");
        }
        if (!PerfDataConstants.REGISTERABLE_VALUE_TYPES.contains(ivalue.getValuetype())) {
            throw new RuntimeException("仅数字（3）/选项单选（11）型指标值允许注册，当前值类型：" + ivalue.getValuetype());
        }
        //uk 不含 STATE：活跃行与软删行都占物理唯一键，全状态预检才能把数据库异常转成中文指引
        List<PerfDataRegister> allAtCoordinate = registerDao.listByCoordinateAllStates(subjectType, indid, valuekey);
        for (PerfDataRegister occupier : allAtCoordinate) {
            if (PerfDataConstants.REG_STATE_DELETED.equals(occupier.getState())) {
                throw new RuntimeException("该主体类型下此指标值存在已删除的注册行（" + occupier.getRegname()
                        + "），请先在回收站物理删除后再新建");
            }
            throw new RuntimeException("该主体类型下此指标值已存在注册：" + occupier.getRegname());
        }

        PerfDataRegister entity = new PerfDataRegister();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setId(FarmUUID.getUUID32());
        entity.setRegname(requireText(dto.getRegname(), "注册名称不能为空"));
        entity.setIndid(indid);
        entity.setIndkey(indicator.getIndkey());
        entity.setValuekey(valuekey);
        entity.setValuetype(ivalue.getValuetype());
        entity.setSubjecttype(subjectType);
        //对外统一注册 key（坐标锁定不可变，regKey 随之稳定；唯一索引兜底）
        entity.setRegkey(org.farm2.perf.utils.PerfRegKeyUtils.build(
                subjectType, indicator.getIndkey(), valuekey));
        applySnapshot(entity, ivalue);
        applyGovernanceFields(entity, dto);
        //位次制：先占位 0，插入后由 FarmSortUtils 定最终位次
        entity.setSortcode(0);
        registerDao.insert(entity);

        Integer userSort = dto.getSortcode() != null && dto.getSortcode() >= 1 ? dto.getSortcode() : null;
        List<PerfDataRegister> siblings = registerDao.findAllActive();
        if (userSort != null) {
            FarmSortUtils.doSort(siblings, entity.getId(), userSort, PerfDataRegister::getId,
                    PerfDataRegister::getSortcode, PerfDataRegister::setSortcode, registerDao::update);
        } else {
            FarmSortUtils.doSortToEnd(siblings, entity.getId(), PerfDataRegister::getId,
                    PerfDataRegister::getSortcode, PerfDataRegister::setSortcode, registerDao::update);
        }

        auditService.append(PerfDataConstants.AUDIT_OBJTYPE, entity.getId(),
                PerfDataConstants.ACT_REG_CREATE, null, snapshot(entity), null);
        evictRegisterCache(entity);
        return entity.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(String id, PerfDataRegisterSaveDto dto) {
        requireDto(dto);
        PerfDataRegister existing = requireEditable(id);
        Map<String, Object> before = snapshot(existing);
        String oldEventKey = existing.getEventkey();
        //F6-5 M2：仅启用/停用状态翻转影响取数（停用后注册行从取数坐标消失），治理字段编辑不触发刷新
        String oldState = existing.getState();

        applyGovernanceFields(existing, dto);

        //快照刷新：指标值仍存在→继承最新定义；已删除（僵尸）→保留旧快照不阻断治理字段保存
        PerfIvalue ivalue = locateIvalueOrNull(existing.getIndid(), existing.getValuekey());
        if (ivalue != null) {
            PerfIndicator indicator = indicatorDao.findById(existing.getIndid());
            if (indicator != null && "1".equals(indicator.getState())) {
                existing.setIndkey(indicator.getIndkey());
                existing.setValuetype(ivalue.getValuetype());
                applySnapshot(existing, ivalue);
            }
        }

        Integer userSort = dto.getSortcode() != null && dto.getSortcode() >= 1 ? dto.getSortcode() : null;
        boolean sortChanged = userSort != null && !userSort.equals(existing.getSortcode());
        FarmDbFields.initUpdateBean(existing, FarmUserContextLoader.getCurrentUser());
        registerDao.updateEditable(existing);
        if (sortChanged) {
            List<PerfDataRegister> siblings = registerDao.findAllActive();
            FarmSortUtils.doSort(siblings, existing.getId(), userSort, PerfDataRegister::getId,
                    PerfDataRegister::getSortcode, PerfDataRegister::setSortcode, registerDao::update);
        }

        PerfDataRegister after = registerDao.findById(id);
        auditService.append(PerfDataConstants.AUDIT_OBJTYPE, id,
                PerfDataConstants.ACT_REG_EDIT, before, snapshot(after), null);
        evictRegisterCache(existing);
        //改绑事件身份时，旧事件 key 的穿透缓存也要撕（新 key 已在 evictRegisterCache 内撕）
        if (oldEventKey != null && !oldEventKey.isBlank() && !oldEventKey.equals(existing.getEventkey())) {
            FarmCaches.getInstance().removeCacheData(
                    PerfDataConstants.eventCacheKey(oldEventKey), FarmCacheKeys.PERF_DATA_REGISTER);
        }
        //F6-5 M2：启用↔停用翻转后主动刷新（停用致零行要撤票，重新启用要恢复票）
        if (oldState != null && !oldState.equals(existing.getState())) {
            submitCoordRefreshAfterCommit(Set.of(coordsOf(existing)), "register:" + existing.getId());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("待删除 ID 列表不能为空");
        }
        Set<PerfExtractionRefresher.Coord> refreshCoords = new LinkedHashSet<>();
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                throw new RuntimeException("注册行 ID 不能为空");
            }
            PerfDataRegister existing = registerDao.findById(id.trim());
            if (existing == null) {
                //物理不存在才报错；STATE=9 视为幂等成功直接跳过（防双击/批量重复 ID 整笔回滚）
                throw new RuntimeException("注册行不存在：" + id);
            }
            if (PerfDataConstants.REG_STATE_DELETED.equals(existing.getState())) {
                continue;
            }
            Map<String, Object> before = snapshot(existing);
            existing.setState(PerfDataConstants.REG_STATE_DELETED);
            FarmDbFields.initUpdateBean(existing, FarmUserContextLoader.getCurrentUser());
            registerDao.updateEditable(existing);
            auditService.append(PerfDataConstants.AUDIT_OBJTYPE, id,
                    PerfDataConstants.ACT_REG_DELETE, before, null, null);
            evictRegisterCache(existing);
            //F6-5 M2：软删后该坐标不再有启用注册行，在途场次须撤票/转缺采
            refreshCoords.add(coordsOf(existing));
        }
        //删除态不参与兄弟集，renumber 对剩余有效行收编断号
        FarmSortUtils.renumber(registerDao.findAllActive(),
                PerfDataRegister::getSortcode, PerfDataRegister::setSortcode, registerDao::update);
        submitCoordRefreshAfterCommit(refreshCoords, "register-delete");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void purge(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("待物理删除 ID 列表不能为空");
        }
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                throw new RuntimeException("注册行 ID 不能为空");
            }
            PerfDataRegister existing = registerDao.findById(id.trim());
            if (existing == null) {
                throw new RuntimeException("注册行不存在：" + id);
            }
            //物理删除门槛：必须先软删进回收站，活跃行拒绝（防绕过审计直接物理删）
            if (!PerfDataConstants.REG_STATE_DELETED.equals(existing.getState())) {
                throw new RuntimeException("仅回收站中的注册行可物理删除，请先删除：" + existing.getRegname());
            }
        }
        //级联物理删池行（含有效/作废全部行），再物理删注册行；审计日志只追加不清理
        valueDao.deleteByRegisterIds(ids);
        Set<PerfExtractionRefresher.Coord> refreshCoords = new LinkedHashSet<>();
        for (String id : ids) {
            PerfDataRegister existing = registerDao.findById(id);
            registerDao.deleteById(id);
            if (existing != null) {
                evictRegisterCache(existing);
                //F6-5 M2：池行已物理清空，同坐标在途场次的系统票须撤掉/转缺采（坐标匹配走快照，注册行删了也能定位）
                refreshCoords.add(coordsOf(existing));
            }
        }
        submitCoordRefreshAfterCommit(refreshCoords, "register-purge");
    }

    /*--------------------------------- 写路径：池行作废 ---------------------------------*/

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelValues(List<String> ids, String reason) {
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("待作废池行 ID 列表不能为空");
        }
        String normalizedReason = reason == null ? null : reason.trim();
        if (normalizedReason == null || normalizedReason.isBlank()) {
            throw new RuntimeException("作废原因不能为空");
        }
        //先逐条验活并留快照：任一无效整体拒绝（事务回滚，已验不半写）
        List<PerfDataValue> live = new ArrayList<>();
        for (String id : ids) {
            PerfDataValue row = valueDao.findById(id);
            if (row == null || !PerfDataConstants.POOL_STATE_ACTIVE.equals(row.getState())) {
                throw new RuntimeException("池行不存在或已作废：" + id);
            }
            live.add(row);
        }
        String loginname = FarmUserContextLoader.getCurrentUserKey();
        String now = FarmTimeTool.getTimeDate14();
        valueDao.cancelByIds(ids, now, loginname);
        for (PerfDataValue row : live) {
            auditService.append(PerfDataConstants.AUDIT_OBJTYPE, row.getId(),
                    PerfDataConstants.ACT_VALUE_CANCEL, snapshotValue(row), null, normalizedReason);
        }
        //F6-5 M2（甲案拍板）：作废事务提交后主动派异步刷新——未定格场次即时撤票/重算纠正，
        //已定格票由刷新 bean 的冻结守卫跳过、只留下轮看板"来源已作废"提示。
        //坐标按池行所属注册行反查（注册行可能已停用，findById 不限状态），去重后派单
        Set<PerfExtractionRefresher.Coord> refreshCoords = new LinkedHashSet<>();
        for (String registerId : live.stream().map(PerfDataValue::getRegisterid)
                .filter(java.util.Objects::nonNull).distinct().toList()) {
            PerfDataRegister reg = registerDao.findById(registerId);
            if (reg != null) {
                refreshCoords.add(coordsOf(reg));
            }
        }
        submitCoordRefreshAfterCommit(refreshCoords, "value-cancel:" + live.get(0).getId());
    }

    /*--------------------------------- 僵尸对账 ---------------------------------*/

    /** 聚合 Mapper 原始行为 注册行ID→原因列表（F6-1 仅 IVALUE_LOST 一因，F6-2 补事件身份维度） */
    private Map<String, List<String>> loadZombieMap() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (Map<String, Object> row : registerDao.findZombieFlags()) {
            Object idObj = row.get("REGISTERID");
            Object reasonObj = row.get("REASON");
            if (idObj == null || reasonObj == null) {
                continue;
            }
            map.computeIfAbsent(idObj.toString(), k -> new ArrayList<>()).add(reasonObj.toString());
        }
        return map;
    }

    /*--------------------------------- 私有装配/校验 ---------------------------------*/

    private void requireDto(PerfDataRegisterSaveDto dto) {
        if (dto == null) {
            throw new RuntimeException("请求体不能为空");
        }
    }

    private String requireSubjectType(String subjectType) {
        if (!PerfDataSubjectEnum.isValidCode(subjectType)) {
            throw new RuntimeException("主体类型非法（仅 1人/2机构/3公司）：" + subjectType);
        }
        return subjectType;
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new RuntimeException(message);
        }
        return value.trim();
    }

    /** 定位启用态指标值，找不到/停用直接拒（新建路径） */
    private PerfIvalue locateIvalue(String indid, String valuekey) {
        PerfIvalue ivalue = locateIvalueOrNull(indid, valuekey);
        if (ivalue == null) {
            throw new RuntimeException("指标值不存在或已停用，无法注册（指标 ID：" + indid + "，值 key：" + valuekey + "）");
        }
        return ivalue;
    }

    private PerfIvalue locateIvalueOrNull(String indid, String valuekey) {
        return ivalueDao.findByIndid(indid).stream()
                .filter(v -> valuekey.equals(v.getValuekey()) && "1".equals(v.getState()))
                .findFirst()
                .orElse(null);
    }

    /** 快照四列继承（与 perf_ivalue 同型；选项清单列名 OPTIONS→OPTIONSJSON） */
    private void applySnapshot(PerfDataRegister entity, PerfIvalue ivalue) {
        entity.setMinval(ivalue.getMinval());
        entity.setMaxval(ivalue.getMaxval());
        entity.setScale(ivalue.getScale());
        entity.setOptionsjson(ivalue.getOptions());
    }

    /** 治理字段白名单装配（坐标段/快照列不在此方法内） */
    private void applyGovernanceFields(PerfDataRegister entity, PerfDataRegisterSaveDto dto) {
        String regname = requireText(dto.getRegname(), "注册名称不能为空");
        if (regname.length() > PerfDataConstants.REGNAME_MAX_LEN) {
            throw new RuntimeException("注册名称不能超过 " + PerfDataConstants.REGNAME_MAX_LEN + " 字");
        }
        entity.setRegname(regname);

        if (dto.getNote() != null && dto.getNote().length() > PerfDataConstants.NOTE_MAX_LEN) {
            throw new RuntimeException("备注不能超过 " + PerfDataConstants.NOTE_MAX_LEN + " 字");
        }
        entity.setNote(blankToNull(dto.getNote()));

        int retaindays = dto.getRetaindays() == null
                ? PerfDataConstants.RETAIN_DAYS_DEFAULT : dto.getRetaindays();
        if (retaindays < 1) {
            throw new RuntimeException("保留天数须 ≥1");
        }
        entity.setRetaindays(retaindays);

        if (dto.getPushwindowdays() != null && dto.getPushwindowdays() < 1) {
            throw new RuntimeException("允许提前推送窗口天数须 ≥1（空=不限）");
        }
        entity.setPushwindowdays(dto.getPushwindowdays());

        if (dto.getAllowedusers() != null && dto.getAllowedusers().length() > PerfDataConstants.ALLOWEDUSERS_MAX_LEN) {
            throw new RuntimeException("允许账号清单不能超过 " + PerfDataConstants.ALLOWEDUSERS_MAX_LEN + " 字");
        }
        String allowedusers = blankToNull(dto.getAllowedusers());
        if (allowedusers != null) {
            try {
                JSON.parseArray(allowedusers);
            } catch (Exception e) {
                throw new RuntimeException("允许账号须为 loginname 的 JSON 数组，如 [\"zhangsan\",\"lisi\"]");
            }
        }
        entity.setAllowedusers(allowedusers);

        String eventkey = blankToNull(dto.getEventkey());
        if (eventkey != null && eventkey.length() > PerfDataConstants.EVENTKEY_MAX_LEN) {
            throw new RuntimeException("绑定事件身份不能超过 " + PerfDataConstants.EVENTKEY_MAX_LEN + " 字");
        }
        entity.setEventkey(eventkey);
        //无事件绑定时参数映射无意义，统一归一 null；有绑定时参数可选
        if (eventkey == null) {
            entity.setValueparam(null);
            entity.setSubjectparam(null);
            entity.setDateparam(null);
        } else {
            entity.setValueparam(normalizeParam(dto.getValueparam(), "值字段映射"));
            entity.setSubjectparam(normalizeParam(dto.getSubjectparam(), "主体字段映射"));
            entity.setDateparam(normalizeParam(dto.getDateparam(), "日期字段映射"));
        }

        String state = blankToNull(dto.getState());
        if (state == null) {
            state = PerfDataConstants.REG_STATE_ACTIVE;
        }
        if (!PerfDataConstants.REG_EDITABLE_STATES.contains(state)) {
            throw new RuntimeException("注册行状态非法（仅 1启用/0停用，删除请走删除端点）：" + state);
        }
        entity.setState(state);
    }

    private String normalizeParam(String param, String label) {
        String value = blankToNull(param);
        if (value != null && value.length() > PerfDataConstants.PARAM_MAX_LEN) {
            throw new RuntimeException(label + "不能超过 " + PerfDataConstants.PARAM_MAX_LEN + " 字");
        }
        return value;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private PerfDataRegister requireEditable(String id) {
        if (id == null || id.isBlank()) {
            throw new RuntimeException("注册行 ID 不能为空");
        }
        PerfDataRegister existing = registerDao.findById(id.trim());
        if (existing == null || PerfDataConstants.REG_STATE_DELETED.equals(existing.getState())) {
            throw new RuntimeException("注册行不存在或已删除：" + id);
        }
        return existing;
    }

    /** 注册行审计快照：全字段小驼峰 Map */
    private Map<String, Object> snapshot(PerfDataRegister e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", e.getId());
        map.put("regname", e.getRegname());
        map.put("indid", e.getIndid());
        map.put("indkey", e.getIndkey());
        map.put("valuekey", e.getValuekey());
        map.put("valuetype", e.getValuetype());
        map.put("subjecttype", e.getSubjecttype());
        map.put("minval", e.getMinval());
        map.put("maxval", e.getMaxval());
        map.put("scale", e.getScale());
        map.put("optionsjson", e.getOptionsjson());
        map.put("retaindays", e.getRetaindays());
        map.put("pushwindowdays", e.getPushwindowdays());
        map.put("allowedusers", e.getAllowedusers());
        map.put("eventkey", e.getEventkey());
        map.put("valueparam", e.getValueparam());
        map.put("subjectparam", e.getSubjectparam());
        map.put("dateparam", e.getDateparam());
        map.put("state", e.getState());
        map.put("note", e.getNote());
        map.put("sortcode", e.getSortcode());
        return map;
    }

    /** 池行审计快照 */
    private Map<String, Object> snapshotValue(PerfDataValue v) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", v.getId());
        map.put("registerid", v.getRegisterid());
        map.put("subjecttype", v.getSubjecttype());
        map.put("subjectkey", v.getSubjectkey());
        map.put("indkey", v.getIndkey());
        map.put("valuekey", v.getValuekey());
        map.put("occurdate", v.getOccurdate());
        map.put("receivetime", v.getReceivetime());
        map.put("numval", v.getNumval());
        map.put("optval", v.getOptval());
        map.put("source", v.getSource());
        map.put("batchid", v.getBatchid());
        map.put("lineno", v.getLineno());
        map.put("state", v.getState());
        return map;
    }

    /** 注册行→指标坐标（刷新 bean 只认 indid+valuekey，注册行停用/删除后坐标仍可定位引用单元） */
    private PerfExtractionRefresher.Coord coordsOf(PerfDataRegister row) {
        return new PerfExtractionRefresher.Coord(row.getIndid(), row.getValuekey());
    }

    /**
     * F6-5 M2：主事务提交后再派异步刷新（未提交的作废行不应被异步线程读到）；
     * 无事务上下文（单测/特殊直调）时直接派单兜底，同 PerfCycleServiceImpl 注册重算范式。
     */
    private void submitCoordRefreshAfterCommit(Set<PerfExtractionRefresher.Coord> coords, String triggerTag) {
        if (coords == null || coords.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    extractionRefresher.submitCoordRefresh(coords, triggerTag);
                }
            });
        } else {
            extractionRefresher.submitCoordRefresh(coords, triggerTag);
        }
    }

    /** 四写路径统一撕缓存：注册 key 缓存必撕（F6-2 接收读 REGKEY 版），事件 key 绑了才撕，禁止 clearCache 清全区 */
    private void evictRegisterCache(PerfDataRegister row) {
        FarmCaches caches = FarmCaches.getInstance();
        if (row.getRegkey() != null && !row.getRegkey().isBlank()) {
            caches.removeCacheData(
                    PerfDataConstants.regKeyCacheKey(row.getRegkey()),
                    FarmCacheKeys.PERF_DATA_REGISTER);
        }
        if (row.getEventkey() != null && !row.getEventkey().isBlank()) {
            caches.removeCacheData(
                    PerfDataConstants.eventCacheKey(row.getEventkey()),
                    FarmCacheKeys.PERF_DATA_REGISTER);
        }
    }
}
