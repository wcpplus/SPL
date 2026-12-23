package org.farm2.service.portal.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.flow.service.FlowInstanceServiceInter;
import org.farm2.hr.domain.HrContract;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;
import org.farm2.hr.service.HrContractServiceInter;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.perf.constant.PerfProcessConstants;
import org.farm2.perf.dto.confirm.MyPendingConfirmView;
import org.farm2.perf.dto.etask.MyPendingEtaskView;
import org.farm2.perf.dto.interview.InterviewParticipantBrief;
import org.farm2.perf.dto.interview.InterviewTodoItemView;
import org.farm2.perf.service.PerfConfirmServiceInter;
import org.farm2.perf.service.PerfEtaskServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfPublicServiceInter;
import org.farm2.service.portal.dto.PortalCurrentContractDto;
import org.farm2.service.portal.dto.PortalMeCountsDto;
import org.farm2.service.portal.dto.PortalMeProfileDto;
import org.farm2.service.portal.dto.PortalMeSummaryDto;
import org.farm2.service.portal.dto.PortalMyPerfCycleDto;
import org.farm2.service.portal.dto.PortalPerfConfirmItemDto;
import org.farm2.service.portal.dto.PortalPerfEtaskItemDto;
import org.farm2.service.portal.dto.PortalPerfInterviewItemDto;
import org.farm2.service.portal.dto.PortalPerfTodoDto;
import org.farm2.service.portal.service.PortalMeService;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 员工自助头卡装配。开头即以当前登录人收口，后续全用该 loginname，杜绝入参污染。
 *
 * @author SPL
 */
@Service
public class PortalMeServiceImpl implements PortalMeService {

    /** 无值占位（库内以 NONE 表示无上级/无固定期限等；头卡输出统一归一为 null） */
    private static final String NONE = "NONE";

    @Autowired
    private LocalUserServiceInter localUserService;
    @Autowired
    private LocalOrgServiceInter localOrgService;
    @Autowired
    private HrEmpStatusClassifier classifier;
    @Autowired
    private HrEmpPositionServiceInter empPositionService;
    @Autowired
    private HrEmpLifecycleServiceInter lifecycleService;
    @Autowired
    private HrEmpManagerServiceInter managerService;
    @Autowired
    private FlowInstanceServiceInter flowInstanceService;
    @Autowired
    private HrEmpProfileServiceInter profileService;
    @Autowired
    private HrContractServiceInter contractService;
    @Autowired
    private DicEntityServiceInter dicEntityService;
    @Autowired
    private DicTypeServiceInter dicTypeService;
    /* P6-4 门户绩效化（第一刀·员工视图）：统计逻辑全部下沉 farm2-perf，本层只装配/门控/包 DTO */
    @Autowired
    private PerfConfirmServiceInter perfConfirmService;
    @Autowired
    private PerfEtaskServiceInter perfEtaskService;
    @Autowired
    private PerfInterviewServiceInter perfInterviewService;
    @Autowired
    private PerfPublicServiceInter perfPublicService;
    @Autowired
    private ActionPermissionFace actionPermission;

    /** 入口显隐点码（与 095 我的绩效页 hasPerm 同 key，后端二次硬校由各业务端点自负） */
    private static final String PERM_RESULT_MINE = "perfResult.mine";
    private static final String PERM_APPEAL_MINE = "perfAppeal.mine";
    private static final String PERM_PUBLIC_VIEW = "perfPublic.view";
    private static final String PERM_INTERVIEW_MINE = "perfInterview.mine";
    private static final String PERM_INTERVIEW_MANAGE = "perfInterview.manage";

    @Override
    public PortalMeSummaryDto buildSummary() {
        //开头收口：只认登录上下文，零入参
        FarmUserContext context = FarmUserContextLoader.getCurrentUser();
        String loginname = context.getLoginname();
        LocalUser user = localUserService.getLocalUserByLoginName(loginname);

        PortalMeSummaryDto dto = new PortalMeSummaryDto();
        dto.setProfile(buildProfile(loginname, user));
        dto.setCounts(buildCounts());
        dto.setProfileCompletion(buildCompletion(loginname));
        dto.setCurrentContract(buildCurrentContract(loginname));
        return dto;
    }

    private PortalMeProfileDto buildProfile(String loginname, LocalUser user) {
        PortalMeProfileDto p = new PortalMeProfileDto();
        p.setLoginname(loginname);
        if (user != null) {
            p.setName(user.getName());
            p.setPhotoid(nullIfBlankOrNone(user.getPhotoid()));
            p.setOrgId(nullIfBlankOrNone(user.getOrgid()));
            LocalOrg org = StringUtils.isBlank(user.getOrgid()) || NONE.equals(user.getOrgid())
                    ? null : localOrgService.getLocalOrgById(user.getOrgid());
            p.setOrgName(org == null ? null : org.getName());
        } else {
            p.setName(FarmUserContextLoader.getCurrentUser().getName());
        }

        //状态码与推定标记共源分类器
        HrEmpStatusClassifier.Snapshot snap = classifier.load();
        String statusCode = snap.statusCodes().get(loginname);
        p.setStatusCode(statusCode);
        p.setStatusName(statusName(statusCode));
        p.setStatusInferred(snap.inferredKeys().contains(loginname));

        //主岗维度（无主岗整行不出现，各维度保持 null）
        List<Map<String, Object>> mains =
                empPositionService.getCurrentMainsInfo(List.of(loginname));
        if (mains != null && !mains.isEmpty()) {
            Map<String, Object> row = mains.get(0);
            p.setPositionName(blankAsNull(row.get("POSITIONNAME")));
            p.setSeriesName(blankAsNull(row.get("SERIESNAME")));
            p.setLevelName(blankAsNull(row.get("LEVELNAME")));
            p.setDutyName(blankAsNull(row.get("DUTYNAME")));
        }

        //入职事件/司龄：无 lifecycle 入职事件一律 null，不回退主岗起始日
        HrEmpLifecycle onboard = lifecycleService.findActiveEvent(loginname, "1");
        p.setEntryDate(onboard == null ? null : onboard.getEventdate());
        p.setTenureText(onboard == null ? null : lifecycleService.getTenureText(loginname));

        //直接上级（NONE=推导落空无上级）
        HrEmpManager manager = managerService.getCurrentManager(loginname);
        String managerKey = manager == null ? null : nullIfBlankOrNone(manager.getManagerkey());
        p.setManagerKey(managerKey);
        if (managerKey != null) {
            LocalUser managerUser = localUserService.getLocalUserByLoginName(managerKey);
            p.setManagerName(managerUser == null ? managerKey : managerUser.getName());
        }
        return p;
    }

    private PortalMeCountsDto buildCounts() {
        PortalMeCountsDto c = new PortalMeCountsDto();
        c.setMyApply(totalSize(flowInstanceService.getMine(DataQuery.getInstance().setPageSize(1))));
        c.setMyApplying(totalSize(flowInstanceService.getMine(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "=")).setPageSize(1))));
        return c;
    }

    private int totalSize(DataResult result) {
        return result == null ? 0 : (int) result.getTotalSize();
    }

    private ProfileMergeResultDto buildCompletion(String loginname) {
        //无发布模板时服务返回 null，整个 profileCompletion 不输出
        return profileService.getCompletion(loginname);
    }

    private PortalCurrentContractDto buildCurrentContract(String loginname) {
        //员工全部 STATE=1 合同（解除只置 CTTERMINATE，行仍有效），按起始/创建升序定位序与"当前份"
        //多键排序必须用 addSort：addDefaultSort 是覆盖式赋值（defaultSort 单字段），连调只剩最后一键
        DataQuery contractQuery = DataQuery.getInstance()
                .addRule(new DBRule("A.USERKEY", loginname, "="))
                .addRule(new DBRule("A.STATE", "1", "="))
                .addSort(new DBSort("A.CTSTART", DBSort.SORT_TYPE.ASC))
                .addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.ASC))
                .setPageSizeAll();
        List<HrContract> all = contractService.getContracts(contractQuery);
        if (all.isEmpty()) {
            return null;
        }
        HrContract current = null;
        int times = 0;
        for (int i = 0; i < all.size(); i++) {
            HrContract c = all.get(i);
            if (NONE.equals(c.getCtterminate())) {
                //升序列表最后一份未解除合同=当前有效合同（无固定期限 CTEND=NONE 同样计入）
                current = c;
                times = i + 1;
            }
        }
        if (current == null) {
            return null;
        }
        PortalCurrentContractDto dto = new PortalCurrentContractDto();
        dto.setCtno(current.getCtno());
        dto.setCtstart(current.getCtstart());
        dto.setCtend(current.getCtend());
        dto.setCtterminate(current.getCtterminate());
        dto.setTimes(times);
        dto.setCttypeName(loadContractTypeNames().get(current.getCttype()));
        return dto;
    }

    /**
     * 合同类型字典 keyid→名称（每请求查一次）。无字典配置返回空表（cttypeName=null）；
     * 字典查询异常只降级不炸整卡（对齐 HrContractServiceImpl.loadContractTypeNames 容错口径）。
     */
    private Map<String, String> loadContractTypeNames() {
        Map<String, String> names = new HashMap<>();
        try {
            DicEntity entity = dicEntityService.getDicEntityByKeyId("HR_CONTRACT_TYPE");
            if (entity == null) {
                return names;
            }
            for (DicType item : dicTypeService.getDicTypes(DataQuery.getInstance()
                    .addRule(new DBRule("ENTITYID", entity.getId(), "="))
                    .setCount(false).setPageSizeAll())) {
                names.put(item.getKeyid(), item.getName());
            }
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(PortalMeServiceImpl.class)
                    .warn("门户头卡加载合同类型字典失败，cttypeName 降级为 null", e);
        }
        return names;
    }

    private String statusName(String code) {
        if (code == null) {
            return null;
        }
        return switch (code) {
            case "1" -> "试用";
            case "2" -> "正式";
            case "3" -> "离职";
            case "4" -> "退休";
            default -> null;
        };
    }

    private String nullIfBlankOrNone(String v) {
        return StringUtils.isBlank(v) || NONE.equals(v) ? null : v;
    }

    private String blankAsNull(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v);
        return StringUtils.isBlank(s) || NONE.equals(s) ? null : s;
    }

    /*================================= P6-4 门户绩效化（E1/E2） =================================*/

    @Override
    public PortalPerfTodoDto buildPerfTodos() {
        //开头收口：只认登录上下文，零入参
        String loginname = FarmUserContextLoader.getCurrentUser().getLoginname();
        PortalPerfTodoDto dto = new PortalPerfTodoDto();

        MyPendingConfirmView confirmView = perfConfirmService.myPendingConfirm(loginname);
        dto.setSelfConfirmCount(confirmView.getSelfPending());
        dto.setMgrConfirmCount(confirmView.getMgrPending());
        List<PortalPerfConfirmItemDto> confirmItems = new ArrayList<>();
        for (Map<String, Object> row : confirmView.getRows()) {
            //同表双身份（自管特例）拆成两条待办，条数与两态计数严格对账
            if (intVal(row.get("SELFFLAG")) == 1) {
                confirmItems.add(toConfirmItem(row, "self"));
            }
            if (intVal(row.get("MGRFLAG")) == 1) {
                confirmItems.add(toConfirmItem(row, "mgr"));
            }
        }
        dto.setConfirmItems(confirmItems);

        MyPendingEtaskView etaskView = perfEtaskService.myPendingTasks(loginname);
        dto.setEtaskCount(etaskView.getPendingCount());
        List<PortalPerfEtaskItemDto> etaskItems = new ArrayList<>();
        for (Map<String, Object> row : etaskView.getRows()) {
            PortalPerfEtaskItemDto item = new PortalPerfEtaskItemDto();
            item.setEtaskId(str(row.get("ETASKID")));
            item.setCycleId(str(row.get("CYCLEID")));
            item.setSheetId(str(row.get("SHEETID")));
            item.setGroupId(str(row.get("GROUPID")));
            item.setUnitId(str(row.get("UNITID")));
            item.setRaterKey(str(row.get("RATERKEY")));
            item.setTstate(str(row.get("TSTATE")));
            item.setCycleName(str(row.get("CYCLENAME")));
            item.setProjectName(str(row.get("PROJECTNAME")));
            item.setObjName(str(row.get("OBJNAME")));
            item.setGroupName(str(row.get("GROUPNAME")));
            item.setUnitName(str(row.get("UNITNAME")));
            item.setGroupType(str(row.get("GROUPTYPE")));
            item.setFillMode(str(row.get("FILLMODE")));
            etaskItems.add(item);
        }
        dto.setEtaskItems(etaskItems);

        //P6-9 第四类待办：我作为点评人未提交完成的点评面谈（口径与点评面谈菜单同源，SQL 内已收口）
        List<InterviewTodoItemView> pendingInterviews = perfInterviewService.myPendingInterviews(loginname);
        dto.setInterviewCount(pendingInterviews.size());
        List<PortalPerfInterviewItemDto> interviewItems = new ArrayList<>();
        for (InterviewTodoItemView src : pendingInterviews) {
            PortalPerfInterviewItemDto item = new PortalPerfInterviewItemDto();
            item.setInterviewId(src.getInterviewId());
            item.setCycleId(src.getCycleId());
            item.setSheetId(src.getSheetId());
            item.setCycleName(src.getCycleName());
            item.setProjectName(src.getProjectName());
            item.setObjKey(src.getObjKey());
            item.setObjName(src.getObjName());
            interviewItems.add(item);
        }
        dto.setInterviewItems(interviewItems);
        return dto;
    }

    @Override
    public List<PortalMyPerfCycleDto> buildMyPerfCycles() {
        String loginname = FarmUserContextLoader.getCurrentUser().getLoginname();
        //复用 095 同源谓词与富化（身份/归档/周期态白名单/未办结申诉数），不重写 SQL
        List<Map<String, Object>> rows = perfConfirmService.listMineActiveRows(loginname);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> cycleIds = rows.stream()
                .map(r -> str(r.get("CYCLEID"))).filter(StringUtils::isNotBlank).distinct().toList();

        //点码快照每请求只判一次；无对应点码时跳过整批查询省库
        boolean canResult = actionPermission.has(PERM_RESULT_MINE);
        boolean canAppeal = actionPermission.has(PERM_APPEAL_MINE);
        boolean canInterview = actionPermission.has(PERM_INTERVIEW_MINE, PERM_INTERVIEW_MANAGE);
        boolean canPublic = actionPermission.has(PERM_PUBLIC_VIEW);

        Map<String, InterviewParticipantBrief> interviewBySheet = new HashMap<>();
        if (canInterview) {
            for (InterviewParticipantBrief brief : perfInterviewService.myParticipation(loginname, cycleIds)) {
                //一张考核表至多一条点评面谈；按我的考核表 ID 锚定，避免管理者同周期多条的歧义。
                //P6-8 收口：只返回我作为点评人的办理记录，被点评人不再有门户入口。
                interviewBySheet.put(brief.getSheetId(), brief);
            }
        }
        //各周期公示名单人数（仅公示中 6 态周期有行），一次批量查供行内"公示（N）"按钮使用
        Map<String, Integer> publicCounts = canPublic
                ? perfPublicService.publicCountsByCycles(cycleIds) : Map.of();

        List<PortalMyPerfCycleDto> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            PortalMyPerfCycleDto dto = new PortalMyPerfCycleDto();
            String sheetId = str(row.get("ID"));
            String cstate = str(row.get("CSTATE"));
            dto.setSheetId(sheetId);
            dto.setCycleId(str(row.get("CYCLEID")));
            dto.setCycleName(str(row.get("CYCLENAME")));
            dto.setProjectName(str(row.get("PROJECTNAME")));
            dto.setCstate(cstate);
            dto.setSstate(str(row.get("SSTATE")));
            dto.setSelfConfirm(str(row.get("SELFCONFIRM")));
            dto.setMgrConfirm(str(row.get("MGRCONFIRM")));
            dto.setObjKey(str(row.get("OBJKEY")));
            dto.setObjName(str(row.get("OBJNAME")));
            dto.setMgrKey(str(row.get("MGRKEY")));
            dto.setConfirmDeadline(str(row.get("CONFIRMDEADLINE")));
            dto.setBeginDate(str(row.get("BEGINDATE")));
            dto.setEndDate(str(row.get("ENDDATE")));
            dto.setOpenAppealCount(intVal(row.get("OPENAPPEALCOUNT")));

            //入口规则与 perfconfirm_page.vue 的 canViewResult/canAppeal 完全同口径，
            //常量取自 PerfProcessConstants 单一事实源，不硬编码魔法值。
            //listMineActiveRows 已保证仅本人考核表（OBJKEY=登录人），无需再判身份
            dto.setSchemeEntry(true);
            dto.setResultEntry(canResult
                    && PerfProcessConstants.SCORE_VISIBLE_CSTATES.contains(cstate));
            dto.setAppealEntry(canAppeal && "6".equals(cstate));
            dto.setCheckinEntry(true);
            InterviewParticipantBrief interview = interviewBySheet.get(sheetId);
            dto.setInterviewEntry(interview != null);
            if (interview != null) {
                dto.setInterviewId(interview.getInterviewId());
            }
            //行内公示按钮：持点码且周期处于公示中（6）；人数无名单行时为 0
            int publicCount = publicCounts.getOrDefault(str(row.get("CYCLEID")), 0);
            dto.setPublicityCount(publicCount);
            dto.setPublicityVisible(canPublic && "6".equals(cstate));
            list.add(dto);
        }
        return list;
    }

    private PortalPerfConfirmItemDto toConfirmItem(Map<String, Object> row, String todoType) {
        PortalPerfConfirmItemDto item = new PortalPerfConfirmItemDto();
        item.setSheetId(str(row.get("SHEETID")));
        item.setCycleId(str(row.get("CYCLEID")));
        item.setCycleName(str(row.get("CYCLENAME")));
        item.setProjectName(str(row.get("PROJECTNAME")));
        item.setObjKey(str(row.get("OBJKEY")));
        item.setObjName(str(row.get("OBJNAME")));
        item.setMgrKey(str(row.get("MGRKEY")));
        item.setSstate(str(row.get("SSTATE")));
        item.setSelfConfirm(str(row.get("SELFCONFIRM")));
        item.setMgrConfirm(str(row.get("MGRCONFIRM")));
        item.setCstate(str(row.get("CSTATE")));
        item.setBeginDate(str(row.get("BEGINDATE")));
        item.setEndDate(str(row.get("ENDDATE")));
        item.setConfirmDeadline(str(row.get("CONFIRMDEADLINE")));
        item.setTodoType(todoType);
        return item;
    }

    /** MyBatis Map 数值可能为 Long/BigDecimal，统一归 int，null=0 */
    private int intVal(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }

    /** MyBatis Map 字符串归一，null/空白/NONE 统一输出 null（DTO 小驼峰契约） */
    private String str(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v);
        return StringUtils.isBlank(s) || NONE.equals(s) ? null : s;
    }
}
