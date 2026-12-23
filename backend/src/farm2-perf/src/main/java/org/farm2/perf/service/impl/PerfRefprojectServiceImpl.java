package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfRefprojectSaveDto;
import org.farm2.perf.service.PerfProjectPubstateServiceInter;
import org.farm2.perf.service.PerfRefprojectServiceInter;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 引用组引用项目行维护（P2-F3.5 骨架）。
 * 规则：只引项目根组总分；不可引自己；防项目间循环引用；行位次作用域=GROUPID。
 *
 * @author farm2-perf
 */
@Service
public class PerfRefprojectServiceImpl implements PerfRefprojectServiceInter {

    @Autowired
    private PerfGroupRefprojectDao refDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfProjectPubstateServiceInter pubstateService;

    private static final Set<String> INST_AGGRS = Set.of("avg", "sum", "last", "max", "min");
    private static final Set<String> MISSING = Set.of("skip", "zero", "block");
    private static final int SCORE_SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Override
    public List<PerfGroupRefproject> listByGroup(String groupId) {
        return refDao.findByGroup(groupId);
    }

    @Override
    public List<PerfGroupRefproject> listByProject(String projectId) {
        return refDao.findAllByProject(projectId);
    }

    @Override
    @Transactional
    public PerfGroupRefproject addRow(PerfRefprojectSaveDto dto) {
        PerfGroup group = getRefGroup(dto.getGroupid());
        PerfProject refProject = getRefProject(dto.getRefprojectid());
        //PUB-4：新建引用只限已发布项目（存量引用不拆，编辑口锁定 refprojectid 不经过此校验）
        if (!"1".equals(refProject.getPubstate())) {
            throw new RuntimeException("被引用项目「" + refProject.getName() + "」尚未发布，不能引用；请先发布该项目");
        }
        if (refProject.getId().equals(group.getProjectid())) {
            throw new RuntimeException("不能引用当前项目自身");
        }
        if (refDao.countDuplicate(group.getId(), refProject.getId()) > 0) {
            throw new RuntimeException("该项目已在引用列表中");
        }
        //防环：从被引项目沿引用关系能否回到当前项目
        if (reaches(refProject.getId(), group.getProjectid(), new HashSet<>())) {
            throw new RuntimeException("引用将形成项目间循环（被引项目又引用了当前项目链）");
        }

        PerfGroupRefproject row = new PerfGroupRefproject();
        FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
        row.setState("1");
        row.setProjectid(group.getProjectid());
        row.setGroupid(group.getId());
        row.setRefprojectid(refProject.getId());
        row.setSortcode(nextSort(group.getId()));
        applyConfig(row, dto);
        refDao.insert(row);
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(group.getProjectid());
        return row;
    }

    @Override
    @Transactional
    public void editRow(String id, PerfRefprojectSaveDto dto) {
        PerfGroupRefproject exist = getExisting(id);
        BigDecimal weightBefore = exist.getWeight();
        //groupid/refprojectid 创建锁定
        applyConfig(exist, dto);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        refDao.update(exist);
        //通用 update 跳过 null 列：清空权重走专用 SET NULL
        if (weightBefore != null && exist.getWeight() == null) {
            refDao.clearWeight(id);
        }
        if (dto.getSortcode() != null) {
            List<PerfGroupRefproject> siblings = refDao.findByGroup(exist.getGroupid());
            FarmSortUtils.doSort(siblings, exist.getId(), dto.getSortcode(),
                    PerfGroupRefproject::getId, PerfGroupRefproject::getSortcode,
                    PerfGroupRefproject::setSortcode, refDao::update);
        }
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    @Override
    @Transactional
    public void deleteRow(String id) {
        PerfGroupRefproject exist = getExisting(id);
        //F5：被本组「引用汇总公式」拦截（坐标锚=被引项目 PROKEY，形态 {grp.<prokey>.）。
        //P4-F0：指标汇总公式已下沉单元且变量面不含组坐标，无需扫 FORMULAITEM。
        PerfGroup owner = perfGroupDao.findById(exist.getGroupid());
        if (owner != null && StringUtils.isNotBlank(owner.getFormula())) {
            PerfProject refProject = perfProjectDao.findById(exist.getRefprojectid());
            if (refProject != null) {
                String token = "{grp." + refProject.getProkey() + ".";
                if (owner.getFormula().contains(token)) {
                    throw new RuntimeException("引用项目「" + refProject.getName()
                            + "」被本组「引用汇总公式」引用，请先改公式再删除");
                }
            }
        }
        refDao.deleteById(id);
        FarmSortUtils.renumber(refDao.findByGroup(exist.getGroupid()),
                PerfGroupRefproject::getSortcode,
                PerfGroupRefproject::setSortcode,
                (t) -> refDao.update(t));
        //PUB-2：方案结构写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    private PerfGroup getRefGroup(String groupId) {
        PerfGroup g = perfGroupDao.findById(groupId);
        FarmExceptionUtils.throwNullEx(g, I18n.msg("分组不存在:?", groupId));
        if (!"3".equals(g.getGrouptype())) {
            throw new RuntimeException("只能在引用组中添加引用项目");
        }
        return g;
    }

    private PerfProject getRefProject(String projectId) {
        PerfProject p = perfProjectDao.findById(projectId);
        FarmExceptionUtils.throwNullEx(p, I18n.msg("考核项目不存在:?", projectId));
        if ("9".equals(p.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", projectId));
        }
        return p;
    }

    /** 沿"项目→它引用的项目"关系 BFS，检测能否到达目标（防环），访问集合防自环死循环 */
    private boolean reaches(String fromProjectId, String targetProjectId, Set<String> guard) {
        Deque<String> queue = new ArrayDeque<>();
        queue.add(fromProjectId);
        guard.add(fromProjectId);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur.equals(targetProjectId)) {
                return true;
            }
            List<String> targets = refDao.findRefTargets(cur);
            for (String t : targets) {
                if (guard.add(t)) {
                    queue.add(t);
                }
            }
        }
        return false;
    }

    private void applyConfig(PerfGroupRefproject row, PerfRefprojectSaveDto dto) {
        row.setInstaggr(checkEnum(dto.getInstaggr(), INST_AGGRS, "实例聚合方式"));
        row.setMissingpolicy(checkEnum(dto.getMissingpolicy(), MISSING, "实例缺失策略"));
        BigDecimal w = dto.getWeight();
        if (w != null) {
            if (w.stripTrailingZeros().scale() > SCORE_SCALE
                    || w.compareTo(BigDecimal.ZERO) < 0 || w.compareTo(HUNDRED) > 0) {
                throw new RuntimeException("权重须为 0~100 且不超过 " + SCORE_SCALE + " 位小数");
            }
        }
        row.setWeight(w);
    }

    private String checkEnum(String v, Set<String> allowed, String label) {
        String s = v == null ? "" : v.trim();
        if (!allowed.contains(s)) {
            throw new RuntimeException(label + "取值非法:" + v);
        }
        return s;
    }

    private PerfGroupRefproject getExisting(String id) {
        PerfGroupRefproject row = refDao.findById(id);
        FarmExceptionUtils.throwNullEx(row, I18n.msg("引用项目行不存在:?", id));
        if ("9".equals(row.getState())) {
            throw new RuntimeException(I18n.msg("引用项目行不存在:?", id));
        }
        return row;
    }

    private int nextSort(String groupId) {
        return refDao.findByGroup(groupId).stream()
                .map(PerfGroupRefproject::getSortcode).filter(java.util.Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }
}
