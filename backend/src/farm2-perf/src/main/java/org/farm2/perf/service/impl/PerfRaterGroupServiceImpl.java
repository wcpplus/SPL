package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.PerfRaterGroupSaveDto;
import org.farm2.perf.service.PerfProjectPubstateServiceInter;
import org.farm2.perf.service.PerfRaterGroupServiceInter;
import org.farm2.perf.utils.PerfEvalRefUtils;
import org.farm2.perf.utils.PerfScopeJsonUtils;
import org.farm2.tools.db.FarmSortUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 360 评价人组维护（P4-F1）。
 * <p>
 * 规则：①项目内 NAME 唯一；②SCOPEJSON 四维（岗位/机构/角色/指定人）并集，至少一维非空，
 * 四类 id/login 保存期批量反查存在性；③人数上下限与随机抽签勾稽走
 * {@link PerfEvalRefUtils#checkGroupRaters}（下限闸在引擎侧的唯一通道=Loader 按引用回填）；
 * ④删除被 6 型单元 EVALREF 引用时拦截（已启动周期的快照不受影响，但定义期不允许留悬空引用）。
 *
 * @author farm2-perf
 */
@Service
public class PerfRaterGroupServiceImpl implements PerfRaterGroupServiceInter {

    @Autowired
    private PerfRaterGroupDao perfRaterGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private PerfProjectPubstateServiceInter pubstateService;

    @Override
    public List<PerfRaterGroup> listByProject(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("项目 id 不能为空");
        }
        return perfRaterGroupDao.findByProject(projectId);
    }

    @Transactional
    @Override
    public PerfRaterGroup addGroup(PerfRaterGroupSaveDto dto) {
        String projectId = StringUtils.trimToEmpty(dto.getProjectid());
        if (projectId.isEmpty()) {
            throw new RuntimeException("所属项目不能为空");
        }
        PerfProject project = perfProjectDao.findById(projectId);
        if (project == null || !"1".equals(project.getState())) {
            throw new RuntimeException("所属考核项目不存在或已停用");
        }
        PerfRaterGroup entity = new PerfRaterGroup();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        entity.setProjectid(projectId);
        entity.setSortcode(nextSort(projectId));
        applyConfig(entity, dto);
        perfRaterGroupDao.insert(entity);
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(projectId);
        return entity;
    }

    @Transactional
    @Override
    public void editGroup(String id, PerfRaterGroupSaveDto dto) {
        PerfRaterGroup exist = getExisting(id);
        Integer minBefore = exist.getMinrater();
        Integer countBefore = exist.getRatercount();
        applyConfig(exist, dto);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfRaterGroupDao.update(exist);
        //通用 update 跳过 null 列：人数清空走专用 SET NULL
        perfRaterGroupDao.clearRaters(id, minBefore != null && exist.getMinrater() == null,
                countBefore != null && exist.getRatercount() == null);
        if (dto.getSortcode() != null) {
            List<PerfRaterGroup> siblings =
                    new ArrayList<>(perfRaterGroupDao.findByProject(exist.getProjectid()));
            FarmSortUtils.doSort(siblings, id, dto.getSortcode(),
                    PerfRaterGroup::getId, PerfRaterGroup::getSortcode,
                    PerfRaterGroup::setSortcode, perfRaterGroupDao::update);
        }
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    @Transactional
    @Override
    public void deleteGroup(String id) {
        PerfRaterGroup exist = getExisting(id);
        List<String> refs = new ArrayList<>();
        for (PerfEunit u : perfEunitDao.findAllByProject(exist.getProjectid())) {
            if ("6".equals(u.getEvaltype())
                    && id.equals(PerfEvalRefUtils.raterGroupIdOf(u.getEvalref()))) {
                refs.add(u.getName());
            }
        }
        if (!refs.isEmpty()) {
            throw new RuntimeException("评价人组「" + exist.getName() + "」被以下评分单元引用，请先改引用再删除:"
                    + String.join("、", refs));
        }
        perfRaterGroupDao.deleteById(id);
        List<PerfRaterGroup> siblings =
                new ArrayList<>(perfRaterGroupDao.findByProject(exist.getProjectid()));
        FarmSortUtils.renumber(siblings, PerfRaterGroup::getSortcode,
                PerfRaterGroup::setSortcode, perfRaterGroupDao::update);
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    private PerfRaterGroup getExisting(String id) {
        PerfRaterGroup exist = perfRaterGroupDao.findById(id);
        if (exist == null || !"1".equals(exist.getState())) {
            throw new RuntimeException("360评价人组不存在或已删除");
        }
        return exist;
    }

    /** add/edit 共用：名称/范围/圈人/人数 校验归一并落值 */
    private void applyConfig(PerfRaterGroup entity, PerfRaterGroupSaveDto dto) {
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("组名不能为空");
        }
        if (name.length() > 128) {
            throw new RuntimeException("组名不能超过 128 字");
        }
        PerfRaterGroup sameName = perfRaterGroupDao.findByProjectAndName(entity.getProjectid(), name);
        if (sameName != null && !sameName.getId().equals(entity.getId())) {
            throw new RuntimeException("同项目下已存在同名评价人组:" + name);
        }

        String scopejson = PerfScopeJsonUtils.normalizeScope(dto.getScopejson(), "候选范围", true);
        if (scopejson == null) {
            throw new RuntimeException("候选范围不能为空（岗位/机构/角色/指定人至少选择一项）");
        }
        checkScopeExists(scopejson);

        String pickmode = "2".equals(StringUtils.trimToNull(dto.getPickmode())) ? "2" : "1";
        //评价人数 N：空=全员；直接发卷候选>N 随机取 N，HR圈定为建议人数；最少有效票≤N
        Integer raterCount = dto.getRatercount() != null && dto.getRatercount() >= 1 ? dto.getRatercount() : null;
        PerfEvalRefUtils.checkGroupRaters(dto.getMinrater(), raterCount);

        entity.setName(name);
        entity.setScopejson(scopejson);
        entity.setPickmode(pickmode);
        entity.setRatercount(raterCount);
        entity.setMinrater(dto.getMinrater());
        if (StringUtils.isBlank(dto.getNote())) {
            entity.setNote(null);
        } else {
            entity.setNote(StringUtils.trim(dto.getNote()));
        }
    }

    /** 四维 id/login 启用态存在性批量反查（跨模块只读直查，口径同 POSTSCOPE 岗位反查） */
    private void checkScopeExists(String scopejson) {
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(scopejson);
        if (perfProjectDao.countEnabledPositions(parts.posts()) != parts.posts().size()) {
            throw new RuntimeException("候选范围中存在已停用或不存在的岗位，请重新选择");
        }
        if (perfProjectDao.countEnabledOrgs(parts.orgs()) != parts.orgs().size()) {
            throw new RuntimeException("候选范围中存在已停用或不存在的机构，请重新选择");
        }
        if (perfProjectDao.countEnabledRoles(parts.roles()) != parts.roles().size()) {
            throw new RuntimeException("候选范围中存在已停用或不存在的角色，请重新选择");
        }
        if (perfProjectDao.countEnabledUsers(parts.users()) != parts.users().size()) {
            throw new RuntimeException("候选范围中存在已停用、删除或接口类账号，请重新选择");
        }
    }

    private int nextSort(String projectId) {
        return perfRaterGroupDao.findByProject(projectId).stream()
                .map(PerfRaterGroup::getSortcode).filter(java.util.Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }
}
