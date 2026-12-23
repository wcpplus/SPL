package org.farm2.perf.service.impl;

import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.service.PerfProjectPubstateServiceInter;
import org.farm2.perf.service.PerfProjectValidator;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考核项目发布状态服务实现。
 * 口径见 docs/4-阶段档案/第二期_绩效/批次记录/考核项目发布状态施工方案.md（PUB-1~PUB-10）：
 * ①touchToDraft 条件谓词幂等，由六个定义类 service 的写口同事务调用；
 * ②publish 复用 {@link PerfProjectValidator}，与周期启动闸同源，不另造校验规则；
 * ③unpublish 不设硬条件，在跑周期吃 CONFJSON 冻结快照，撤回不影响。
 *
 * @author farm2-perf
 */
@Service
public class PerfProjectPubstateServiceImpl implements PerfProjectPubstateServiceInter {

    /** 草稿 */
    public static final String PUBSTATE_DRAFT = "0";
    /** 已发布 */
    public static final String PUBSTATE_PUBLISHED = "1";

    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfProjectValidator perfProjectValidator;

    @Override
    public void touchToDraft(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return;
        }
        perfProjectDao.touchDraft(projectId);
    }

    @Transactional
    @Override
    public void publish(String projectId) {
        PerfProject project = requireProject(projectId);
        //与周期启动同源校验：error>0 拒绝发布，前端 catch 后调 validate 开报告窗定位
        PerfValidateReport report = perfProjectValidator.validate(projectId);
        if (report.getErrorCount() > 0) {
            throw new RuntimeException("方案校验未通过（" + report.getErrorCount()
                    + " 个错误），请按校验报告修正后再发布");
        }
        //已发布幂等放行，不制造无意义写库
        if (!PUBSTATE_PUBLISHED.equals(project.getPubstate())) {
            perfProjectDao.updatePubstate(projectId, PUBSTATE_PUBLISHED);
        }
    }

    @Transactional
    @Override
    public void unpublish(String projectId) {
        requireProject(projectId);
        perfProjectDao.updatePubstate(projectId, PUBSTATE_DRAFT);
    }

    private PerfProject requireProject(String projectId) {
        PerfProject project = perfProjectDao.findById(projectId);
        FarmExceptionUtils.throwNullEx(project, I18n.msg("考核项目不存在:?", projectId));
        if ("9".equals(project.getState())) {
            throw new RuntimeException(I18n.msg("考核项目不存在:?", projectId));
        }
        return project;
    }
}
