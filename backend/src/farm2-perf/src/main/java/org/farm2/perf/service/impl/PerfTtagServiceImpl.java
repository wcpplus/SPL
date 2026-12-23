package org.farm2.perf.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.service.PerfTtagServiceInter;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 目标标签
 *
 * @author farm2-perf
 */
@Service
@Slf4j
public class PerfTtagServiceImpl implements PerfTtagServiceInter {

    @Autowired
    private PerfTtagDao perfTtagDao;

    /** 标签色板（标识语义非警戒语义，红橙黄入板系用户拍板 2026-10-23）；空=默认色 */
    private static final Set<String> COLOR_PALETTE = Set.of(
            "BLUE", "GREEN", "PURPLE", "CYAN", "YELLOW", "ORANGE", "RED", "GRAY");

    @Transactional
    @Override
    public PerfTtag insertPerfTtagEntity(PerfTtag entity) {
        PerfKeyValidUtils.validateTagKey(entity.getTagkey());
        if (perfTtagDao.findByTagkey(entity.getTagkey()) != null) {
            throw new RuntimeException("标签key已被占用:" + entity.getTagkey());
        }
        entity.setColor(validateColor(entity.getColor()));
        entity.setState(validateState(entity.getState()));
        //位次制排序号：先记下用户指定位次（≥1 有效，initInsertBean 会把空 sortcode 兜底为 1，不提前记录就永远走"用户指定了 1"的分支）
        Integer userSortcode = entity.getSortcode() != null && entity.getSortcode() >= 1
                ? entity.getSortcode() : null;
        entity.setSortcode(0);
        // 审计字段自动填充，禁止手工赋值
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        perfTtagDao.insert(entity);
        List<PerfTtag> siblings = perfTtagDao.findAll();
        if (userSortcode != null) {
            FarmSortUtils.doSort(siblings, entity.getId(), userSortcode, PerfTtag::getId,
                    PerfTtag::getSortcode, PerfTtag::setSortcode, perfTtagDao::update);
        } else {
            FarmSortUtils.doSortToEnd(siblings, entity.getId(), PerfTtag::getId,
                    PerfTtag::getSortcode, PerfTtag::setSortcode, perfTtagDao::update);
        }
        return entity;
    }

    @Transactional
    @Override
    public PerfTtag editPerfTtagEntity(PerfTtag entity) {
        PerfTtag saveEntity = getPerfTtagById(entity.getId());
        FarmExceptionUtils.throwNullEx(saveEntity, I18n.msg("目标标签不存在:?", entity.getId()));
        if (!saveEntity.getTagkey().equals(entity.getTagkey())) {
            throw new RuntimeException("标签key不允许修改（目标按key打标，改动会导致存量标签失效）");
        }
        //位次制排序号：变化时由 doSort 重排全表（0/未传=不重排），不在白名单直改
        boolean sortChanged = entity.getSortcode() != null && !entity.getSortcode().equals(saveEntity.getSortcode());
        //只复制允许编辑的字段（白名单；TAGKEY 不在其列）
        saveEntity.setName(entity.getName());
        //通用 update 跳过 null 字段：颜色/备注从有值改为清除时，需专用语句置 NULL（flowBiztype clearIcon 先例）
        String normalizedColor = validateColor(entity.getColor());
        boolean needClearColor = normalizedColor == null && saveEntity.getColor() != null;
        boolean needClearNote = entity.getNote() == null && saveEntity.getNote() != null;
        saveEntity.setColor(normalizedColor);
        //state 不传（局部更新）时保留库值，防止静默启用禁用标签；仅 insert 缺省=启用
        if (entity.getState() != null && !entity.getState().isBlank()) {
            saveEntity.setState(validateState(entity.getState()));
        }
        saveEntity.setNote(entity.getNote());
        FarmDbFields.initUpdateBean(saveEntity, FarmUserContextLoader.getCurrentUser());
        perfTtagDao.update(saveEntity);
        if (needClearColor) {
            perfTtagDao.clearColor(entity.getId());
        }
        if (needClearNote) {
            perfTtagDao.clearNote(entity.getId());
        }
        if (sortChanged) {
            List<PerfTtag> siblings = perfTtagDao.findAll();
            Integer target = entity.getSortcode() >= 1 ? entity.getSortcode() : null;
            if (target != null) {
                FarmSortUtils.doSort(siblings, saveEntity.getId(), target, PerfTtag::getId,
                        PerfTtag::getSortcode, PerfTtag::setSortcode, perfTtagDao::update);
            } else {
                FarmSortUtils.doSortToEnd(siblings, saveEntity.getId(), PerfTtag::getId,
                        PerfTtag::getSortcode, PerfTtag::setSortcode, perfTtagDao::update);
            }
        }
        return saveEntity;
    }

    @Transactional
    @Override
    public void delPerfTtag(String id) {
        PerfTtag row = getPerfTtagById(id);
        FarmExceptionUtils.throwNullEx(row, I18n.msg("目标标签不存在:?", id));
        //删除保护：被目标引用（FIND_IN_SET 命中，已排除已删除目标）时拒绝
        int refs = perfTtagDao.countTargetRefs(row.getTagkey());
        if (refs > 0) {
            throw new RuntimeException("标签已被 " + refs + " 个目标引用，请先解除引用后再删除:" + row.getName());
        }
        perfTtagDao.deleteById(id);
        //调出记录后收编断号
        FarmSortUtils.renumber(perfTtagDao.findAll(),
                PerfTtag::getSortcode, PerfTtag::setSortcode, perfTtagDao::update);
    }

    @Override
    public PerfTtag getPerfTtagById(String id) {
        return perfTtagDao.findById(id);
    }

    @Override
    public List<PerfTtag> getPerfTtags(DataQuery query) {
        return perfTtagDao.queryData(query.setCount(false)).getData(PerfTtag.class);
    }

    @Override
    public DataResult searchPerfTtag(DataQuery query) {
        return perfTtagDao.queryData(query);
    }

    @Override
    public int getPerfTtagNum(DataQuery query) {
        return perfTtagDao.countData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return perfTtagDao.countData(query);
    }

    @Transactional
    @Override
    public void sortPerfTtags(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<PerfTtag> all = perfTtagDao.findAll();
        List<PerfTtag> ordered = new ArrayList<>();
        //先按传入 ids 顺序排（去重防同一对象入队两次产生位次空号），未传入的行保持相对顺序排在其后
        for (String id : ids.stream().distinct().toList()) {
            all.stream().filter(t -> t.getId().equals(id)).findFirst().ifPresent(ordered::add);
        }
        for (PerfTtag t : all) {
            if (ordered.stream().noneMatch(o -> o.getId().equals(t.getId()))) {
                ordered.add(t);
            }
        }
        //按顺序依次 +1 重编号（值未变的行跳过写库；autosort 语义同 demo 先例，renumber 会按旧值重排不适用自定义顺序）
        int sort = 1;
        for (PerfTtag t : ordered) {
            if (!java.util.Objects.equals(t.getSortcode(), sort)) {
                t.setSortcode(sort);
                perfTtagDao.update(t);
            }
            sort++;
        }
    }

    /** 色板校验：空=默认色（置 null）；非色板值拒绝 */
    private String validateColor(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        String upper = color.trim().toUpperCase();
        if (!COLOR_PALETTE.contains(upper)) {
            throw new RuntimeException("标签颜色须为色板值(BLUE/GREEN/PURPLE/CYAN/YELLOW/ORANGE/RED/GRAY):" + color);
        }
        return upper;
    }

    /** 状态归一：缺省=启用 */
    private String validateState(String state) {
        if (state == null || state.isBlank()) {
            return "1";
        }
        if (!"0".equals(state) && !"1".equals(state)) {
            throw new RuntimeException("非法的状态值:" + state);
        }
        return state;
    }
}
