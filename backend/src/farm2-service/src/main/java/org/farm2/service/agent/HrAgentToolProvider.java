package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolProvider;
import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.hr.service.impl.HrEmpBirthdaySource;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * HR 域 Agent 工具提供方（farm2-service 注册，farm2-ai 经 SPI 跨模块收集）。
 *
 * <p>全量 14 个：公司级聚合类 6（visibleActionKey=PORTAL_HR）+
 * 视野过滤明细类 6（合同到期名单/个人合同/生日/花名册/档案详情/档案查询，公开但 execute 内三档视野过滤）+
 * 字段发现 1（模板元数据，公开）+ 身份锚点 1（当前用户信息，公开，第一人称问题接力起点）。
 */
@Component
public class HrAgentToolProvider implements AiAgentToolProvider {

    private final HrEmpStatusClassifier classifier;
    private final LocalUserServiceInter localUserService;
    private final LocalOrgServiceInter localOrgService;
    private final HrEmpLifecycleServiceInter lifecycleService;
    private final HrEmpPositionServiceInter empPositionService;
    private final HrEmpRosterServiceInter rosterService;
    private final HrEmpProfileServiceInter profileService;
    private final HrEmpPositionDao hrEmpPositionDao;
    private final HrEmpProfileValueDao profileValueDao;
    private final HrContractDao hrContractDao;
    private final HrEmpBirthdaySource birthdaySource;
    private final HrAgentPermissionService permissionService;
    private final HrEmpManagerServiceInter managerService;
    private final HrPositionDao hrPositionDao;

    public HrAgentToolProvider(HrEmpStatusClassifier classifier,
                               LocalUserServiceInter localUserService,
                               LocalOrgServiceInter localOrgService,
                               HrEmpLifecycleServiceInter lifecycleService,
                               HrEmpPositionServiceInter empPositionService,
                               HrEmpRosterServiceInter rosterService,
                               HrEmpProfileServiceInter profileService,
                               HrEmpPositionDao hrEmpPositionDao,
                               HrEmpProfileValueDao profileValueDao,
                               HrContractDao hrContractDao,
                               HrEmpBirthdaySource birthdaySource,
                               HrAgentPermissionService permissionService,
                               HrEmpManagerServiceInter managerService,
                               HrPositionDao hrPositionDao) {
        this.classifier = classifier;
        this.localUserService = localUserService;
        this.localOrgService = localOrgService;
        this.lifecycleService = lifecycleService;
        this.empPositionService = empPositionService;
        this.rosterService = rosterService;
        this.profileService = profileService;
        this.hrEmpPositionDao = hrEmpPositionDao;
        this.profileValueDao = profileValueDao;
        this.hrContractDao = hrContractDao;
        this.birthdaySource = birthdaySource;
        this.permissionService = permissionService;
        this.managerService = managerService;
        this.hrPositionDao = hrPositionDao;
    }

    @Override
    public List<AiAgentTool> tools() {
        return List.of(
                // 公司级聚合类（PORTAL_HR 门控）
                new HrActiveHeadcountTool(classifier),
                new HrLifecycleDistributionTool(classifier, lifecycleService),
                new HrMonthlyChangesTool(lifecycleService, empPositionService),
                new HrSeriesStructureTool(empPositionService),
                new HrProfileDistributionTool(classifier, rosterService),
                new OrgTreeQueryTool(localOrgService, hrEmpPositionDao),
                // 视野过滤明细类（公开，execute 内三档过滤）
                new HrContractExpiringTool(hrContractDao, classifier, permissionService),
                new HrContractQueryTool(hrContractDao, localUserService, permissionService),
                new HrBirthdayUpcomingTool(birthdaySource, profileValueDao, localUserService,
                        permissionService),
                new HrRosterQueryTool(rosterService, classifier, permissionService,
                        hrPositionDao, hrEmpPositionDao, localOrgService),
                new HrEmpProfileGetTool(profileService, rosterService, localUserService,
                        permissionService),
                new HrEmpProfileQueryTool(rosterService, profileValueDao, localUserService,
                        permissionService),
                // 字段发现（公开，模板元数据）
                new HrProfileFieldsListTool(rosterService),
                // 身份锚点（公开：第一人称问题先确定"我是谁"再接力其他工具）
                new CurrentUserInfoTool(rosterService, empPositionService, managerService));
    }
}
