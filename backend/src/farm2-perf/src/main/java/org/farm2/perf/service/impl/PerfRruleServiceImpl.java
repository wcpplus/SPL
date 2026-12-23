package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.EventDefinition;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.PerfRruleSaveDto;
import org.farm2.perf.service.PerfProjectPubstateServiceInter;
import org.farm2.perf.service.PerfRruleServiceInter;
import org.farm2.perf.utils.PerfRruleUtils;
import org.farm2.tools.db.FarmSortUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 结果运用规则维护（P2-F7）。
 * <ul>
 *   <li>仅项目级（P2-33 砍 ALL）；NOGRADE=1 不定档项目禁配；</li>
 *   <li>动作=系统事件身份串，参数按事件规格静态字面量校验（PerfRruleUtils）；</li>
 *   <li>位次作用域=PROJECTID，同键重复 type=1 靠 count 兜底（TRIGNUM NULL 不参与 uk）；</li>
 *   <li>P2 只配置，P5 命中才发事件。</li>
 * </ul>
 *
 * @author farm2-perf
 */
@Service
public class PerfRruleServiceImpl implements PerfRruleServiceInter {

    @Autowired
    private PerfRruleDao rruleDao;
    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfProjectPubstateServiceInter pubstateService;

    @Override
    public List<PerfRrule> listByProject(String projectId) {
        getProject(projectId);
        return rruleDao.findByProject(projectId);
    }

    @Override
    @Transactional
    public PerfRrule addRow(PerfRruleSaveDto dto) {
        PerfProject project = getProject(StringUtils.trimToNull(dto.getProjectid()));
        if ("1".equals(project.getNograde())) {
            throw new RuntimeException("不定档项目不触发等次结果规则，不能配置");
        }
        EventDefinition eventDef = PerfRruleUtils.requireEvent(dto.getActiontype());
        String grade = StringUtils.trimToEmpty(dto.getGrade());
        PerfRruleUtils.checkGrade(grade, PerfRruleUtils.gradeKeysOf(project.getGradejson()));
        Integer trigNum = PerfRruleUtils.normalizeTrigNum(dto.getTriggertype(), dto.getTrignum());
        String parasJson = PerfRruleUtils.normalizeParasJson(dto.getParasjson(), eventDef);
        String actionType = dto.getActiontype().trim();
        checkDuplicate(project.getId(), grade, dto.getTriggertype().trim(), trigNum, actionType, null);

        PerfRrule row = new PerfRrule();
        FarmDbFields.initInsertBean(row, FarmUserContextLoader.getCurrentUser());
        row.setState("1");
        row.setProjectid(project.getId());
        row.setGrade(grade);
        row.setTriggertype(dto.getTriggertype().trim());
        row.setTrignum(trigNum);
        row.setActiontype(actionType);
        row.setParasjson(parasJson);
        row.setSortcode(nextSort(project.getId()));
        rruleDao.insert(row);
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(project.getId());
        return row;
    }

    @Override
    @Transactional
    public void editRow(String id, PerfRruleSaveDto dto) {
        PerfRrule exist = getExisting(id);
        PerfProject project = getProject(exist.getProjectid());
        if ("1".equals(project.getNograde())) {
            throw new RuntimeException("不定档项目不触发等次结果规则，不能配置");
        }
        EventDefinition eventDef = PerfRruleUtils.requireEvent(dto.getActiontype());
        String grade = StringUtils.trimToEmpty(dto.getGrade());
        PerfRruleUtils.checkGrade(grade, PerfRruleUtils.gradeKeysOf(project.getGradejson()));
        Integer trigNum = PerfRruleUtils.normalizeTrigNum(dto.getTriggertype(), dto.getTrignum());
        String parasJson = PerfRruleUtils.normalizeParasJson(dto.getParasjson(), eventDef);
        String actionType = dto.getActiontype().trim();
        checkDuplicate(project.getId(), grade, dto.getTriggertype().trim(), trigNum, actionType, exist.getId());

        boolean needClearTrignum = exist.getTrignum() != null && trigNum == null;
        boolean needClearParas = exist.getParasjson() != null && parasJson == null;
        //projectid 创建锁定（dto.projectid 忽略）
        exist.setGrade(grade);
        exist.setTriggertype(dto.getTriggertype().trim());
        exist.setTrignum(trigNum);
        exist.setActiontype(actionType);
        exist.setParasjson(parasJson);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        rruleDao.update(exist);
        //通用 update 跳过 null 列：清空走专用 SET NULL（顺序在 update 之后）
        if (needClearTrignum) {
            rruleDao.clearTrignum(id);
        }
        if (needClearParas) {
            rruleDao.clearParasjson(id);
        }
        if (dto.getSortcode() != null) {
            List<PerfRrule> siblings = rruleDao.findByProject(exist.getProjectid());
            FarmSortUtils.doSort(siblings, exist.getId(), dto.getSortcode(),
                    PerfRrule::getId, PerfRrule::getSortcode,
                    PerfRrule::setSortcode, rruleDao::update);
        }
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    @Override
    @Transactional
    public void deleteRow(String id) {
        PerfRrule exist = getExisting(id);
        rruleDao.deleteById(id);
        FarmSortUtils.renumber(rruleDao.findByProject(exist.getProjectid()),
                PerfRrule::getSortcode, PerfRrule::setSortcode, rruleDao::update);
        //PUB-2：方案配置写口成功后项目自动回草稿
        pubstateService.touchToDraft(exist.getProjectid());
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    private PerfProject getProject(String projectId) {
        if (StringUtils.isBlank(projectId)) {
            throw new RuntimeException("所属项目不能为空");
        }
        PerfProject p = perfProjectDao.findById(projectId);
        FarmExceptionUtils.throwNullEx(p, I18n.msg("考核项目不存在:?", projectId));
        if ("9".equals(p.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", projectId));
        }
        return p;
    }

    private PerfRrule getExisting(String id) {
        PerfRrule row = rruleDao.findById(id);
        FarmExceptionUtils.throwNullEx(row, I18n.msg("结果规则不存在:?", id));
        if ("9".equals(row.getState())) {
            throw new RuntimeException(I18n.msg("结果规则不存在:?", id));
        }
        return row;
    }

    private void checkDuplicate(String projectId, String grade, String triggerType, Integer trigNum,
                                String actionType, String excludeId) {
        if (rruleDao.countDuplicate(projectId, grade, triggerType, trigNum, actionType, excludeId) > 0) {
            throw new RuntimeException("同一等次、同一触发条件下该动作规则已存在，请勿重复配置");
        }
    }

    private int nextSort(String projectId) {
        return rruleDao.findByProject(projectId).stream()
                .map(PerfRrule::getSortcode).filter(java.util.Objects::nonNull)
                .mapToInt(Integer::intValue).max().orElse(0) + 1;
    }
}
