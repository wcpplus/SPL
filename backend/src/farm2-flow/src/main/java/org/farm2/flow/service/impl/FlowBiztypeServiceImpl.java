package org.farm2.flow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.flow.dao.FlowBiztypeDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.domain.FlowBiztype;
import org.farm2.flow.enums.FlowBiztypeSeedEnum;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 流程业务分组
 *
 * @author SPL
 */
@Service
@Slf4j
public class FlowBiztypeServiceImpl implements FlowBiztypeServiceInter {

    @Autowired
    private FlowBiztypeDao flowBiztypeDao;
    @Autowired
    private FlowDefineDao flowDefineDao;

    /** 整表缓存 key（小表高频读：门户渲染/保存校验/直启校验；CRUD 与补种后主动失效） */
    private static final String CACHE_KEY = FarmCaches.getKey("FLOW_BIZTYPE", "ALL");

    @Transactional
    @Override
    public FlowBiztype insert(FlowBiztype entity) {
        validateTypekey(entity.getTypekey());
        if (flowBiztypeDao.findByTypekey(entity.getTypekey()) != null) {
            throw new RuntimeException("分组标识已被占用:" + entity.getTypekey());
        }
        entity.setPlevel(validatePlevel(entity.getPlevel()));
        entity.setIcon(normalizeIcon(entity.getIcon()));
        //自建行恒 0：ISSYS=1 仅启动自愈/增量 SQL 种子可建（禁删保护的对象仅限种子）
        entity.setIssys("0");
        entity.setState(validateState(entity.getState()));
        //位次制排序号：先记下用户指定位次（≥1 有效），落库占位 0，插入后统一由 doSort 定最终位次
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        entity.setSortcode(0);
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        flowBiztypeDao.insert(entity);
        List<FlowBiztype> siblings = flowBiztypeDao.findAll();
        if (userSortcode != null) {
            FarmSortUtils.doSort(siblings, entity.getId(), userSortcode, FlowBiztype::getId,
                    FlowBiztype::getSortcode, FlowBiztype::setSortcode, flowBiztypeDao::update);
        } else {
            FarmSortUtils.doSortToEnd(siblings, entity.getId(), FlowBiztype::getId,
                    FlowBiztype::getSortcode, FlowBiztype::setSortcode, flowBiztypeDao::update);
        }
        clearCache();
        return entity;
    }

    @Transactional
    @Override
    public FlowBiztype update(FlowBiztype entity) {
        FlowBiztype saveEntity = getById(entity.getId());
        FarmExceptionUtils.throwNullEx(saveEntity, I18n.msg("业务分组不存在:?", entity.getId()));
        if (!saveEntity.getTypekey().equals(entity.getTypekey())) {
            throw new RuntimeException("分组标识不允许修改（流程定义按标识打标，改动会导致存量标签失效）");
        }
        //位次制排序号：变化时由 doSort 重排全表（0/未传=不重排），不在白名单直改
        boolean sortChanged = entity.getSortcode() != null && !entity.getSortcode().equals(saveEntity.getSortcode());
        //只复制允许编辑的字段（白名单；ISSYS/TYPEKEY 不在其列——系统保留行同样可改名/改样式/禁用）
        saveEntity.setName(entity.getName());
        saveEntity.setPlevel(validatePlevel(entity.getPlevel()));
        saveEntity.setNote(entity.getNote());
        saveEntity.setState(validateState(entity.getState()));
        String normalizedIcon = normalizeIcon(entity.getIcon());
        //通用 update 跳过 null 字段：从有图标改为清除时，需专用语句置 NULL
        boolean needClearIcon = normalizedIcon == null && saveEntity.getIcon() != null;
        saveEntity.setIcon(normalizedIcon);
        FarmDbFields.initUpdateBean(saveEntity, FarmUserContextLoader.getCurrentUser());
        flowBiztypeDao.update(saveEntity);
        if (needClearIcon) {
            flowBiztypeDao.clearIcon(entity.getId());
        }
        if (sortChanged) {
            List<FlowBiztype> siblings = flowBiztypeDao.findAll();
            Integer target = entity.getSortcode() >= 1 ? entity.getSortcode() : null;
            if (target != null) {
                FarmSortUtils.doSort(siblings, saveEntity.getId(), target, FlowBiztype::getId,
                        FlowBiztype::getSortcode, FlowBiztype::setSortcode, flowBiztypeDao::update);
            } else {
                FarmSortUtils.doSortToEnd(siblings, saveEntity.getId(), FlowBiztype::getId,
                        FlowBiztype::getSortcode, FlowBiztype::setSortcode, flowBiztypeDao::update);
            }
        }
        clearCache();
        return saveEntity;
    }

    @Transactional
    @Override
    public void delete(String id) {
        FlowBiztype row = getById(id);
        FarmExceptionUtils.throwNullEx(row, I18n.msg("业务分组不存在:?", id));
        if ("1".equals(row.getIssys())) {
            throw new RuntimeException("系统保留分组不允许删除（可禁用）:" + row.getName());
        }
        //引用检查必须 FIND_IN_SET（PORTALTYPES 逗号串）：LIKE 子串会误配（onboard vs onboard2）
        int refs = flowDefineDao.countByPortaltypeKey(row.getTypekey());
        if (refs > 0) {
            throw new RuntimeException("分组已被 " + refs + " 个流程引用，请先解除引用后再删除:" + row.getName());
        }
        flowBiztypeDao.deleteById(id);
        //调出记录后收编断号
        FarmSortUtils.renumber(flowBiztypeDao.findAll(),
                FlowBiztype::getSortcode, FlowBiztype::setSortcode, flowBiztypeDao::update);
        clearCache();
    }

    @Override
    public FlowBiztype getById(String id) {
        return flowBiztypeDao.findById(id);
    }

    @Override
    public DataResult search(DataQuery query) {
        return flowBiztypeDao.queryData(query);
    }

    @Override
    public int count(DataQuery query) {
        return flowBiztypeDao.countData(query);
    }

    @Override
    public List<FlowBiztype> findAllCached() {
        List<FlowBiztype> cached = FarmCaches.getInstance().getCacheData(CACHE_KEY, FarmCacheKeys.FLOW_BIZTYPE);
        if (cached != null) {
            return cached;
        }
        List<FlowBiztype> all = flowBiztypeDao.findAll();
        FarmCaches.getInstance().putCacheData(CACHE_KEY, all, FarmCacheKeys.FLOW_BIZTYPE);
        return all;
    }

    @Override
    public Set<String> allKeys() {
        return findAllCached().stream().map(FlowBiztype::getTypekey).collect(Collectors.toSet());
    }

    @Override
    public Set<String> enabledKeys() {
        return findAllCached().stream()
                .filter(t -> "1".equals(t.getState()))
                .map(FlowBiztype::getTypekey)
                .collect(Collectors.toSet());
    }

    @Override
    public String normalizePortalTypes(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Set<String> given = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String key = part.trim();
            if (!key.isEmpty()) {
                given.add(key);
            }
        }
        if (given.isEmpty()) {
            return null;
        }
        //按表排序号排列（缓存行已按 SORTCODE 升序）；key 校验含禁用——存量标签不因禁用报错
        List<String> ordered = new ArrayList<>();
        for (FlowBiztype t : findAllCached()) {
            if (given.remove(t.getTypekey())) {
                ordered.add(t.getTypekey());
            }
        }
        if (!given.isEmpty()) {
            throw new RuntimeException("非法的流程业务分组:" + String.join(",", given));
        }
        return String.join(",", ordered);
    }

    @Transactional
    @Override
    public void seedIfEmpty() {
        if (flowBiztypeDao.countAll() > 0) {
            return;
        }
        String now = FarmTimeTool.getTimeDate14();
        for (FlowBiztypeSeedEnum seed : FlowBiztypeSeedEnum.values()) {
            FlowBiztype row = new FlowBiztype();
            row.setTypekey(seed.getKey());
            row.setName(seed.getName());
            row.setPlevel(seed.getPlevel());
            row.setNote(seed.getNote());
            row.setIssys("1");
            row.setState("1");
            row.setSortcode(seed.getSortcode());
            //启动期无登录用户：审计字段手工置 SYS（列 NOT NULL）
            row.setCtime(now);
            row.setEtime(now);
            row.setCuserkey("SYS");
            row.setEuserkey("SYS");
            flowBiztypeDao.insert(row);
        }
        clearCache();
        log.info("[流程业务分组] 检测到分组表为空，已自动补种系统保留分组（入职审批/转正审批/离职办理）");
    }

    private void clearCache() {
        FarmCaches.getInstance().removeCacheData(CACHE_KEY, FarmCacheKeys.FLOW_BIZTYPE);
    }

    /** TYPEKEY 格式：小写字母开头的字母/数字/下划线 2~32 位（禁大写/空白/逗号——逗号串+FIND_IN_SET 存储前提） */
    private void validateTypekey(String typekey) {
        if (typekey == null || !typekey.matches("^[a-z][a-z0-9_]{1,31}$")) {
            throw new RuntimeException("分组标识须为小写字母开头的字母/数字/下划线(2~32位):" + typekey);
        }
    }

    /** 级别白名单：URGENT紧急/IMPORTANT重要/NORMAL普通（门户徽标三档，固定不可扩展） */
    private String validatePlevel(String plevel) {
        if (plevel == null || plevel.isBlank()) {
            return "NORMAL";
        }
        String value = plevel.trim();
        if (!value.equals("URGENT") && !value.equals("IMPORTANT") && !value.equals("NORMAL")) {
            throw new RuntimeException("分组级别非法（仅允许 URGENT紧急/IMPORTANT重要/NORMAL普通）:" + value);
        }
        return value;
    }

    /** 状态白名单：1启用/0禁用（本表无删除态，删除即物理删） */
    private String validateState(String state) {
        if (state == null || state.isBlank()) {
            return "1";
        }
        if (!state.equals("1") && !state.equals("0")) {
            throw new RuntimeException("分组状态非法（仅允许 1启用/0禁用）:" + state);
        }
        return state;
    }

    /** 图标名规范化：空白→null（门户用兜底图标）；仅允许字母开头的字母/数字组件名（≤64，PascalCase），非法抛错 */
    private String normalizeIcon(String icon) {
        if (icon == null || icon.isBlank()) {
            return null;
        }
        String value = icon.trim();
        if (!value.matches("^[A-Za-z][A-Za-z0-9]{0,63}$")) {
            throw new RuntimeException("分组图标名称非法（仅允许字母开头的字母/数字组合，最长64）:" + value);
        }
        return value;
    }
}
