package org.farm2.service.portal.service.impl;

import org.farm2.flow.domain.FlowBiztype;
import org.farm2.flow.dto.PortalFlowPageQuery;
import org.farm2.flow.enums.FlowBiztypeSeedEnum;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.farm2.flow.service.FlowTaskServiceInter;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.dto.HrContractExpire30dDto;
import org.farm2.hr.dto.HrProfileDistItemDto;
import org.farm2.hr.dto.HrLifeEventMonthCountDto;
import org.farm2.hr.dto.HrLifeTrendPointDto;
import org.farm2.hr.dto.HrSeriesStructureItemDto;
import org.farm2.hr.service.HrContractServiceInter;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.perf.dto.cycle.ActiveCyclePageView;
import org.farm2.perf.dto.cycle.ActiveCycleQuery;
import org.farm2.perf.dto.cycle.ActiveCycleRowView;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.interview.InterviewPendingCycleCount;
import org.farm2.perf.service.PerfCycleServiceInter;
import org.farm2.perf.service.PerfInterviewServiceInter;
import org.farm2.perf.service.PerfTargetServiceInter;
import org.farm2.service.portal.dto.PageResultDto;
import org.farm2.service.portal.dto.PortalDistItemDto;
import org.farm2.service.portal.dto.PortalContractFileDto;
import org.farm2.service.portal.dto.PortalContractQueryDto;
import org.farm2.service.portal.dto.PortalContractRemindDto;
import org.farm2.service.portal.dto.PortalContractRowDto;
import org.farm2.service.portal.dto.PortalInstanceRowDto;
import org.farm2.service.portal.dto.PortalKpiDto;
import org.farm2.service.portal.dto.PortalLifecycleStageDto;
import org.farm2.service.portal.dto.PortalMonthlyChangesDto;
import org.farm2.service.portal.dto.PortalMonthlyTrendDto;
import org.farm2.service.portal.dto.PortalHrSummaryDto;
import org.farm2.service.portal.dto.PortalInitChecklistDto;
import org.farm2.service.portal.dto.PortalPerfCycleQueryDto;
import org.farm2.service.portal.dto.PortalPerfCycleRowDto;
import org.farm2.service.portal.dto.PortalPerfStageDto;
import org.farm2.service.portal.dto.PortalRosterQueryDto;
import org.farm2.service.portal.dto.PortalRosterRowDto;
import org.farm2.service.portal.dto.PortalSeriesStructureDto;
import org.farm2.service.portal.dto.PortalTargetTreeDto;
import org.farm2.service.portal.dto.PortalTodoGroupDto;
import org.farm2.service.portal.dto.PortalTodoRowDto;
import org.farm2.service.portal.service.PortalHrService;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HR 驾驶舱聚合装配。口径权威：F2 实施方案 §三/§4.6；
 * 状态计数共源 {@link HrEmpStatusClassifier}（请求内只 load 一次）。
 *
 * @author SPL
 */
@Service
public class PortalHrServiceImpl implements PortalHrService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    @Autowired
    private HrEmpStatusClassifier classifier;
    @Autowired
    private HrEmpLifecycleServiceInter lifecycleService;
    @Autowired
    private HrEmpPositionServiceInter empPositionService;
    @Autowired
    private HrContractServiceInter contractService;
    @Autowired
    private FlowTaskServiceInter flowTaskService;
    @Autowired
    private FlowBiztypeServiceInter flowBiztypeService;
    @Autowired
    private HrEmpRosterServiceInter rosterService;
    @Autowired
    private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    @Autowired
    private org.farm2.luser.dao.LocalUserDao localUserDao;
    @Autowired
    private org.farm2.hr.dao.HrEmpManagerDao hrEmpManagerDao;
    @Autowired
    private org.farm2.flow.dao.FlowDefineDao flowDefineDao;
    @Autowired
    private org.farm2.social.dao.EmsgEventDao emsgEventDao;
    @Autowired
    private PerfCycleServiceInter perfCycleService;
    @Autowired
    private PerfTargetServiceInter perfTargetService;
    @Autowired
    private PerfInterviewServiceInter perfInterviewService;

    /** P6-4 绩效阶段六档固定序（与 farm2-perf 门户活动周期谓词同序：确认中→已发布） */
    private static final List<String> PERF_STAGES = List.of("2", "3", "4", "5", "6", "7");
    /** 六档中文名单点维护，环图图例与待办组同源（前端另按 stage 码映射颜色） */
    private static final Map<String, String> PERF_STAGE_NAMES = Map.of(
            "2", "确认中", "3", "执行中", "4", "评价中",
            "5", "校准中", "6", "公示中", "7", "已发布");

    /**
     * 模板包流程检测口径：按流程"业务类型"（PORTALTYPES）匹配——
     * 入职/转正/离职三类系统保留分组（FlowBiztypeSeedEnum，种子 key 恒定、禁删），
     * 均有启用中定义视为已装。不按固定 FLOWKEY 名单（设计器自动生成的 KEY 是常态，
     * 固定名单不适合当检测契约）。调岗/退休/合同续签无业务类型，属补充模板不进本检测。
     */
    private static final List<String> TEMPLATE_PORTAL_TYPES = java.util.Arrays
            .stream(FlowBiztypeSeedEnum.values()).map(FlowBiztypeSeedEnum::getKey).toList();

    @Override
    public PortalInitChecklistDto buildInitChecklist() {
        PortalInitChecklistDto dto = new PortalInitChecklistDto();
        dto.setOrgReady(localOrgDao.countData(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "9", "!="))) >= 2);
        dto.setPositionReady(empPositionService.getNum(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "="))) >= 1);
        dto.setEmpReady(localUserDao.countData(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "="))) >= 2);
        dto.setManagerReady(hrEmpManagerDao.countData(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "="))
                .addRule(new DBRule("ENDDATE", "NONE", "="))) >= 1);
        int installed = 0;
        for (String portalType : TEMPLATE_PORTAL_TYPES) {
            //FIND_IN_SET 精确匹配：LIKE 子串在自定义分组 key 下会误配（onboard vs onboard2）
            if (flowDefineDao.countByPortaltypeKeyAndState(portalType, "1") > 0) {
                installed++;
            }
        }
        dto.setFlowsInstalled(installed);
        dto.setFlowsTotal(TEMPLATE_PORTAL_TYPES.size());
        dto.setMsgRules(emsgEventDao.countData(DataQuery.getInstance()
                .addRule(new DBRule("STATE", "1", "="))));
        return dto;
    }

    @Override
    public PortalHrSummaryDto buildSummary() {
        LocalDate now = LocalDate.now();
        String today = now.format(DATE_FMT);
        String monthStart = YearMonth.from(now).atDay(1).format(DATE_FMT);
        String trendFrom = YearMonth.from(now).minusMonths(5).atDay(1).format(DATE_FMT);

        //1. 状态快照（一次 load，各 KPI 复用集合，不做 5 倍全表 fan-out）
        HrEmpStatusClassifier.Snapshot snap = classifier.load();
        Map<String, String> codes = snap.statusCodes();
        Set<String> s1 = keysByCode(codes, "1");
        Set<String> s2 = keysByCode(codes, "2");
        Set<String> s34 = keysByCode(codes, "3", "4");
        //未入职差集（含管理员排除）由分类器单点收口，本处不再自行查管理员集合二次排除
        int notOnboard = snap.userkeysByStatuses(Set.of(HrEmpStatusClassifier.STATUS_NOT_ONBOARD)).size();
        //离职/退休当月 = 快照 3/4 ∩ 本月离职(含退休)事件人
        Set<String> leaveMonthKeys =
                lifecycleService.findActiveUserKeysByEventRange(monthStart, today, List.of("3", "4"));
        leaveMonthKeys.retainAll(s34);

        //2. 本月事件 / 调岗 / 近 6 月趋势（各自 SQL 聚合）
        HrLifeEventMonthCountDto monthEvents = lifecycleService.countLifeEventsByRange(monthStart, today);
        int transfer = empPositionService.countTransferUsers(monthStart, today);
        List<HrLifeTrendPointDto> trendPoints =
                lifecycleService.listMonthlyEntryLeaveTrend(trendFrom, today);

        //3. 序列环图
        List<HrSeriesStructureItemDto> seriesItems = empPositionService.listSeriesStructure();
        int seriesTotal = 0;
        for (HrSeriesStructureItemDto item : seriesItems) {
            seriesTotal += item.getCount();
        }

        //4. 流程在途申请单：KPI 只需"转正待处理"数（禁用种子分组时服务层归 0，卡片保留显示）；
        //各启用分组的组计数在 buildTodoGroups 内逐组取（与组渲染同循环，免二次遍历）
        int regularPending = flowTaskService.countActiveInstancesByPortalType(FlowBiztypeSeedEnum.REGULAR.getKey());
        //兜底组：未打启用标签的其他在途流程（PORTALTYPES 为空/NULL、只打禁用标签同样计入）
        int otherPending = flowTaskService.countActiveInstancesOther();

        //5. 在职集合=状态{1,2}试用+正式（含无事件有主岗的正式推定）；KPI"在职员工总数"与合同口径共用此集合
        Set<String> activeSet = new HashSet<>(s1);
        activeSet.addAll(s2);
        HrContractExpire30dDto expire30 = contractService.countExpiringUsers30d(activeSet);
        int expire60Contracts = contractService.countExpiringContracts60d(activeSet);

        //P6-4 绩效阶段计数：一次 SQL 六档聚合，环图（E3）与"绩效考核"待办组（总数=六档求和）同源
        Map<String, Integer> perfStageCounts = perfCycleService.countActiveGroupByCstate();
        int activePerfCycleCount = perfStageCounts.values().stream().mapToInt(Integer::intValue).sum();
        //P6-9 点评面谈全局待办（含点评人空缺缺口）：一次 GROUP BY，供待办组副标题报数
        int pendingInterviewCount = perfInterviewService.pendingCountByCycle().stream()
                .mapToInt(InterviewPendingCycleCount::getCount).sum();

        PortalHrSummaryDto dto = new PortalHrSummaryDto();
        dto.setKpi(buildKpi(activeSet.size(), monthEvents, regularPending, expire30.getUserCount()));
        dto.setMonthlyTrend(buildTrend(trendPoints));
        dto.setLifecycle(buildLifecycle(notOnboard, s1.size(), s2.size(), leaveMonthKeys.size(), s34.size()));
        PortalSeriesStructureDto structure = new PortalSeriesStructureDto();
        structure.setTotal(seriesTotal);
        structure.setItems(seriesItems);
        dto.setSeriesStructure(structure);
        dto.setTodoGroups(buildTodoGroups(otherPending, expire60Contracts,
                activePerfCycleCount, pendingInterviewCount));
        PortalMonthlyChangesDto changes = new PortalMonthlyChangesDto();
        changes.setEntry(monthEvents.getEntry());
        changes.setRegular(monthEvents.getRegular());
        changes.setTransfer(transfer);
        changes.setLeave(monthEvents.getLeave());
        dto.setMonthlyChanges(changes);
        dto.setContractRemind(new PortalContractRemindDto(expire30.getNearestEnd()));
        //6. 档案维度分布（性别/学历，在职集合；模板未配字段时为 null 前端隐藏）
        dto.setGenderDist(buildDist(FormFieldType.GENDER, activeSet));
        dto.setEducationDist(buildDist(FormFieldType.EDUCATION, activeSet));
        return dto;
    }

    /** 档案内禀选项维度分布：hr 侧按模板字段聚合，null=模板未配置该类型字段 */
    private List<PortalDistItemDto> buildDist(String fieldtype, Set<String> activeSet) {
        List<HrProfileDistItemDto> items = rosterService.distByBuiltinField(fieldtype, activeSet);
        if (items == null) {
            return null;
        }
        List<PortalDistItemDto> out = new ArrayList<>();
        for (HrProfileDistItemDto item : items) {
            out.add(new PortalDistItemDto(item.getCode(), item.getLabel(), item.getCount()));
        }
        return out;
    }

    private Set<String> keysByCode(Map<String, String> codes, String... wanted) {
        Set<String> wantedSet = Set.of(wanted);
        Set<String> result = new HashSet<>();
        codes.forEach((k, v) -> {
            if (wantedSet.contains(v)) {
                result.add(k);
            }
        });
        return result;
    }

    private PortalKpiDto buildKpi(int activeTotal, HrLifeEventMonthCountDto month,
                                  int regularPending, int contractExpire30d) {
        PortalKpiDto kpi = new PortalKpiDto();
        kpi.setActiveTotal(activeTotal);
        kpi.setEntryThisMonth(month.getEntry());
        kpi.setLeaveThisMonth(month.getLeave());
        kpi.setRegularPending(regularPending);
        kpi.setContractExpire30d(contractExpire30d);
        return kpi;
    }

    private PortalMonthlyTrendDto buildTrend(List<HrLifeTrendPointDto> points) {
        PortalMonthlyTrendDto trend = new PortalMonthlyTrendDto();
        List<String> months = new ArrayList<>();
        List<Integer> entry = new ArrayList<>();
        List<Integer> leave = new ArrayList<>();
        for (HrLifeTrendPointDto p : points) {
            months.add(p.getMonth());
            entry.add(p.getEntry());
            leave.add(p.getLeave());
        }
        trend.setMonths(months);
        trend.setEntry(entry);
        trend.setLeave(leave);
        return trend;
    }

    private List<PortalLifecycleStageDto> buildLifecycle(int notOnboard, int probation, int regular,
                                                         int leaveThisMonth, int archived) {
        List<PortalLifecycleStageDto> list = new ArrayList<>();
        list.add(stage("NOT_ONBOARD", "未入职", notOnboard, List.of("0"), null));
        list.add(stage("PROBATION", "试用", probation, List.of("1"), null));
        list.add(stage("REGULAR", "正式", regular, List.of("2"), null));
        list.add(stage("LEAVE_THIS_MONTH", "离职/退休", leaveThisMonth, List.of("3", "4"), true));
        list.add(stage("ARCHIVED", "离职员工库", archived, List.of("3", "4"), null));
        return list;
    }

    private PortalLifecycleStageDto stage(String stage, String name, int count,
                                          List<String> statusCodes, Boolean monthOnly) {
        PortalLifecycleStageDto s = new PortalLifecycleStageDto();
        s.setStage(stage);
        s.setStageName(name);
        s.setCount(count);
        s.setStatusCodes(statusCodes);
        s.setMonthOnly(monthOnly);
        return s;
    }

    /**
     * 今日待办分组：flow_biztype 启用行按排序号全动态渲染（0 件也显示，与历史口径一致；
     * 名称/级别/图标/副标题/深链均取分组表，管理员改配置即改即生效）+"其他流程"兜底+合同到期组
     * +P6-4 绩效考核组。
     */
    private List<PortalTodoGroupDto> buildTodoGroups(int other, int contract, int perfCycle,
                                                     int pendingInterview) {
        List<PortalTodoGroupDto> groups = new ArrayList<>();
        for (FlowBiztype t : flowBiztypeService.findAllCached()) {
            if (!"1".equals(t.getState())) {
                //只渲染启用组：只打禁用标签的在途单由 OTHER 兜底组计入（件数守恒）
                continue;
            }
            groups.add(todoGroup(t.getTypekey().toUpperCase(), t.getName(), "FLOW",
                    flowTaskService.countActiveInstancesByPortalType(t.getTypekey()),
                    t.getPlevel(), "/system/flowcenter/flowinstance?portalType=" + t.getTypekey(),
                    t.getTypekey(), t.getIcon(), t.getNote()));
        }
        //兜底流程组：一切未打启用标签的在途审批（深链无 portalType 可预选，落到实例中心全量列表）
        groups.add(todoGroup("OTHER", "其他流程", "FLOW", other,
                "NORMAL", "/system/flowcenter/flowinstance", null, null, null));
        groups.add(todoGroup("CONTRACT_EXPIRE", "合同到期提醒", "CONTRACT", contract,
                "IMPORTANT", "/system/hrcontract?EXPIRE_STATUS=2,3&HR_STATUS=1,2", null, null, null));
        //P6-4 绩效组：绩效任务不写 FLOW_TASK（B5 已与工作流解耦），往 FLOW_BIZTYPE 插数据无效，
        //照合同组先例硬编码；count=进行中周期数（E3 六档求和，与 E4 列表 total 同口径），单位"个"。
        //P6-9：有点评面谈待办时副标题动态报数（含点评人空缺缺口）；为 0 时 note 留空走前端兜底文案。
        String perfNote = pendingInterview > 0
                ? "进行中" + perfCycle + "个周期 · 点评面谈待办 " + pendingInterview + " 条" : null;
        groups.add(todoGroup("PERF", "绩效考核", "PERF", perfCycle,
                "NORMAL", "/system/perfcycle", null, null, perfNote));
        return groups;
    }

    private PortalTodoGroupDto todoGroup(String group, String title, String kind, int count,
                                         String priority, String deepLink,
                                         String portalType, String icon, String note) {
        PortalTodoGroupDto g = new PortalTodoGroupDto();
        g.setGroup(group);
        g.setTitle(title);
        g.setKind(kind);
        g.setCount(count);
        g.setPriority(priority);
        g.setDeepLink(deepLink);
        g.setPortalType(portalType);
        g.setIcon(icon);
        g.setNote(note);
        return g;
    }

    //================ ④b 三个列表弹窗 =================

    @Override
    public PageResultDto<PortalRosterRowDto> pageRoster(PortalRosterQueryDto q) {
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int size = clampSize(q.getPageSize());
        DataQuery query = new DataQuery().setPage(page).setPageSize(size);

        boolean entryMonth = "entryMonth".equals(q.getPreset());
        boolean leaveMonth = "leaveMonth".equals(q.getPreset());
        String statusCsv = joinStatus(q.getHrStatus());
        LocalDate now = LocalDate.now();
        String today = now.format(DATE_FMT);
        String monthStart = YearMonth.from(now).atDay(1).format(DATE_FMT);
        //本月预置事件人集合（entryMonth=EVENT1 入职人，leaveMonth=EVENT3/4 离职人）
        Collection<String> presetKeys = null;
        if (leaveMonth) {
            //本月离职：强制 3,4 状态 + 事件人收敛（roster 无离职日维度）
            query.addRule(new DBRule("HR_STATUS", "3,4", "="));
            presetKeys = lifecycleService.findActiveUserKeysByEventRange(
                    monthStart, today, List.of("3", "4"));
            //预置列表按账号创建时间倒序（批量导入同秒建档时以登录名倒序兜底，保证翻页稳定）
            applyPresetSort(query);
        } else if (entryMonth) {
            //本月入职：事件人集合收敛（含当月又离职者，HR_STATUS 放全状态），保证徽章事件数=弹窗人数
            query.addRule(new DBRule("HR_STATUS", "0,1,2,3,4", "="));
            query.addRule(new DBRule("ENTRYDATE_FROM", monthStart, "="));
            query.addRule(new DBRule("ENTRYDATE_TO", today, "="));
            presetKeys = lifecycleService.findActiveUserKeysByEventRange(
                    monthStart, today, List.of("1"));
            //预置列表按账号创建时间倒序（批量导入同秒建档时以登录名倒序兜底，保证翻页稳定）
            applyPresetSort(query);
        } else if (statusCsv != null) {
            query.addRule(new DBRule("HR_STATUS", statusCsv, "="));
        }
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            //default 规则由 roster 共享装配器统一转 NAME/LOGINNAME like，这里只放值
            query.addRule(new DBRule("default", q.getKeyword().trim(), "="));
        }
        DataResult result = rosterService.searchRoster(query, null, presetKeys);
        List<PortalRosterRowDto> rows = new ArrayList<>();
        for (Map<String, Object> r : result.getData()) {
            PortalRosterRowDto row = new PortalRosterRowDto();
            row.setLoginname(str(r.get("LOGINNAME")));
            row.setName(str(r.get("NAME")));
            row.setOrgName(str(r.get("ORGNAME")));
            String position = str(r.get("POSITIONNAME"));
            row.setPositionName("—".equals(position) ? null : position);
            row.setSeriesName(blankNull(str(r.get("SERIESNAME"))));
            //roster 富化对未入职放 null 码，门户行归一为 "0"（前端按 0 染灰，非空 string 契约）
            String code = str(r.get("STATUSCODE"));
            if (code == null) {
                code = "0";
            }
            row.setStatusCode(code);
            row.setStatusName(statusName(code));
            row.setEntryDate(str(r.get("ENTRYDATE")));
            rows.add(row);
        }
        return new PageResultDto<>(rows, result.getTotalSize(), result.getPage(), result.getPageSize());
    }

    /**
     * 本月入/离职预置列表默认排序：账号创建时间倒序，登录名倒序兜底（批量导入同秒建档时翻页稳定）。
     * 字段须带主表别名 A.——用户查询带机构表 join，B 表也有 CTIME 等同名列；白名单见 HrEmpRosterServiceImpl。
     * 显式排序存在后，共享装配器的默认排序 LOGINNAME DESC 不再追加。
     */
    private static void applyPresetSort(DataQuery query) {
        query.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        query.addSort(new DBSort("A.LOGINNAME", DBSort.SORT_TYPE.DESC));
    }

    @Override
    public PageResultDto<PortalTodoRowDto> pageTodos(PortalFlowPageQuery q) {
        DataResult result = flowTaskService.pagePortalTodos(q);
        boolean otherOnly = Boolean.TRUE.equals(q.getOtherOnly());
        boolean singleType = !otherOnly && q.getPortalType() != null && !q.getPortalType().isBlank();
        //单类型：flow 层已校验启用，直接按 key 取分组（组名/级别与驾驶舱同源）
        FlowBiztype meta = singleType ? enabledByKey().get(q.getPortalType()) : null;
        List<PortalTodoRowDto> rows = new ArrayList<>();
        for (Map<String, Object> r : result.getData()) {
            PortalTodoRowDto row = new PortalTodoRowDto();
            //实例聚合行：MY_TASK_ID=当前登录人在该实例的可办任务（无则 null），CANHANDLE=实例级办理权
            row.setMyTaskId(str(r.get("MY_TASK_ID")));
            row.setInstanceId(str(r.get("INSTANCEID")));
            row.setTitle(str(r.get("TITLE")));
            row.setFlowName(str(r.get("FLOWNAME")));
            //单类型用查询类型；其他模式/真全量按行 PORTALTYPES 归组，无启用标签行归"其他流程"
            FlowBiztype rowType = meta != null ? meta : firstMatch(str(r.get("PORTALTYPES")));
            row.setGroupName(rowType != null ? rowType.getName() : "其他流程");
            row.setStarterName(str(r.get("STARTERNAME")));
            row.setArriveTime(str(r.get("ARRIVETIME")));
            //办理人聚合串（SQL GROUP_CONCAT，逗号分隔；空串/缺失回落空表）
            String names = str(r.get("ASSIGNEE_NAMES"));
            row.setAssigneeNames(names == null || names.isBlank()
                    ? List.of() : List.of(names.split(",")));
            row.setPriority(rowType != null ? rowType.getPlevel() : "NORMAL");
            //实例级办理权：当前登录人是该实例任一待办办理人即显"办理"（flow 层 MAX(CASE) 出 1/0）
            row.setCanHandle("1".equals(str(r.get("CANHANDLE"))));
            rows.add(row);
        }
        return new PageResultDto<>(rows, result.getTotalSize(), result.getPage(), result.getPageSize());
    }

    /** 启用分组按 key 索引（pageTodos 行归组用；整表缓存，零额外查询） */
    private Map<String, FlowBiztype> enabledByKey() {
        Map<String, FlowBiztype> map = new java.util.HashMap<>();
        for (FlowBiztype t : flowBiztypeService.findAllCached()) {
            if ("1".equals(t.getState())) {
                map.put(t.getTypekey(), t);
            }
        }
        return map;
    }

    /**
     * 按行 PORTALTYPES 逗号串命中的首个启用分组。归组次序=级别档序（紧急→重要→普通）→
     * 同档按排序号递补（拍板口径：管理员调展示顺序不改变行归组优先级）。
     * 只打禁用标签/未打标行返回 null，由调用方归"其他流程"。
     */
    private FlowBiztype firstMatch(String portalTypes) {
        if (portalTypes == null || portalTypes.isBlank()) {
            return null;
        }
        Set<String> tags = new HashSet<>();
        for (String k : portalTypes.split(",")) {
            if (!k.trim().isEmpty()) {
                tags.add(k.trim());
            }
        }
        FlowBiztype best = null;
        //findAllCached 已按排序号升序：同级别档先命中者位次靠前，故只在更优档时替换
        for (FlowBiztype t : flowBiztypeService.findAllCached()) {
            if (!"1".equals(t.getState()) || !tags.contains(t.getTypekey())) {
                continue;
            }
            if (best == null || plevelRank(t.getPlevel()) < plevelRank(best.getPlevel())) {
                best = t;
            }
        }
        return best;
    }

    /** 级别档序：URGENT紧急=0 → IMPORTANT重要=1 → NORMAL普通=2（未知档沉底） */
    private static int plevelRank(String plevel) {
        if ("URGENT".equals(plevel)) {
            return 0;
        }
        if ("IMPORTANT".equals(plevel)) {
            return 1;
        }
        if ("NORMAL".equals(plevel)) {
            return 2;
        }
        return 3;
    }

    @Override
    public PageResultDto<PortalInstanceRowDto> pageInstances(PortalFlowPageQuery q) {
        DataResult result = flowTaskService.pagePortalInstances(q);
        List<PortalInstanceRowDto> rows = new ArrayList<>();
        for (Map<String, Object> r : result.getData()) {
            PortalInstanceRowDto row = new PortalInstanceRowDto();
            row.setInstanceId(str(r.get("INSTANCEID")));
            row.setTitle(str(r.get("TITLE")));
            row.setFlowName(str(r.get("FLOWNAME")));
            row.setStarterName(str(r.get("STARTERNAME")));
            row.setStateName("运行中");
            row.setCurrentNode(str(r.get("NODENAME")));
            row.setStartTime(str(r.get("STARTTIME")));
            row.setCurrentTaskId(str(r.get("CURRENTTASKID")));
            //全景实例列表按人判定办理能力：他人实例只给详情，不再把他人任务 id 交给办理窗
            row.setCanHandle("1".equals(str(r.get("CANHANDLE"))));
            row.setMyTaskId(str(r.get("MY_TASK_ID")));
            rows.add(row);
        }
        return new PageResultDto<>(rows, result.getTotalSize(), result.getPage(), result.getPageSize());
    }

    @Override
    public PageResultDto<PortalContractRowDto> pageContracts(PortalContractQueryDto q) {
        int page = q.getPage() == null || q.getPage() < 1 ? 1 : q.getPage();
        int size = clampSize(q.getPageSize());
        DataQuery query = new DataQuery().setPage(page).setPageSize(size);

        //到期档：门户只放开 2=30 天内 / 3=60 天内（searchContract 另有白名单兜底）；空或非法兜底 [2,3]
        List<String> expire = new ArrayList<>();
        if (q.getExpireStatuses() != null) {
            for (String s : q.getExpireStatuses()) {
                if (("2".equals(s) || "3".equals(s)) && !expire.contains(s)) {
                    expire.add(s);
                }
            }
        }
        if (expire.isEmpty()) {
            expire = List.of("2", "3");
        }
        query.addRule(new DBRule("EXPIRE_STATUS", String.join(",", expire), "="));
        //在职口径与徽章 activeSet 同源：固定 1,2（searchContract 缺省 0,1,2 会混入未入职）
        String hrCsv = joinStatus(q.getHrStatus());
        query.addRule(new DBRule("HR_STATUS", hrCsv == null ? "1,2" : hrCsv, "="));
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            query.addRule(new DBRule("default", q.getKeyword().trim(), "="));
        }
        //default 关键字 DBRule → 台账同款关键字 SqlRule（转换后白名单内只剩 EXPIRE_STATUS/HR_STATUS 两个 DBRule）
        query.setRuleAsSql("default", HrContractServiceInter.KEYWORD_FILTER_SQL, FarmDbLikeModel.ALL);

        DataResult result = contractService.searchContract(query);
        List<PortalContractRowDto> rows = new ArrayList<>();
        for (Map<String, Object> r : result.getData()) {
            PortalContractRowDto row = new PortalContractRowDto();
            row.setUserkey(str(r.get("USERKEY")));
            row.setEmpName(str(r.get("EMPNAME")));
            row.setOrgName(str(r.get("ORGNAME")));
            String position = str(r.get("POSITIONNAME"));
            row.setPositionName("—".equals(position) ? null : position);
            row.setCtTypeName(str(r.get("CTTYPENAME")));
            row.setCtNo(str(r.get("CTNO")));
            row.setCtStart(str(r.get("CTSTART")));
            String ctEnd = str(r.get("CTEND"));
            row.setCtEnd("NONE".equals(ctEnd) ? null : ctEnd);
            Object daysLeft = r.get("DAYSLEFT");
            row.setDaysLeft(daysLeft == null ? null : ((Number) daysLeft).intValue());
            row.setExpireStatus(str(r.get("EXPIRESTATUS")));
            //合同附件（台账富化 FILES，键小写 id/title/filename/exname）；无附件为空列表
            List<PortalContractFileDto> files = new ArrayList<>();
            if (r.get("FILES") instanceof List<?> rawFiles) {
                for (Object f : rawFiles) {
                    if (f instanceof Map<?, ?> m) {
                        PortalContractFileDto file = new PortalContractFileDto();
                        file.setId(str(m.get("id")));
                        file.setTitle(str(m.get("title")));
                        file.setFilename(str(m.get("filename")));
                        file.setExname(str(m.get("exname")));
                        files.add(file);
                    }
                }
            }
            row.setFiles(files);
            rows.add(row);
        }
        return new PageResultDto<>(rows, result.getTotalSize(), result.getPage(), result.getPageSize());
    }

    //================ P6-4 绩效阶段分布（E3）与进行中周期分页（E4） ================

    @Override
    public List<PortalPerfStageDto> buildPerfStage() {
        Map<String, Integer> counts = perfCycleService.countActiveGroupByCstate();
        List<PortalPerfStageDto> list = new ArrayList<>();
        for (String stage : PERF_STAGES) {
            list.add(new PortalPerfStageDto(stage, PERF_STAGE_NAMES.get(stage),
                    counts.getOrDefault(stage, 0)));
        }
        return list;
    }

    @Override
    public PageResultDto<PortalPerfCycleRowDto> pagePerfCycles(PortalPerfCycleQueryDto q) {
        ActiveCycleQuery inner = new ActiveCycleQuery();
        if (q != null) {
            //只透传可变条件；六档/非归档等固定谓词在 farm2-perf SQL 内写死，门户层无法放宽
            inner.setCstate(q.getCstate());
            inner.setKeyword(q.getKeyword());
            inner.setPage(q.getPage());
            inner.setPageSize(q.getPageSize());
        }
        ActiveCyclePageView view = perfCycleService.pageActivePortalCycles(inner);
        //P6-9：一次 GROUP BY 取全局未完成点评面谈数，按当前页周期 ID 补列；无记录的周期缺省 0
        Map<String, Integer> pendingInterview = new HashMap<>();
        for (InterviewPendingCycleCount c : perfInterviewService.pendingCountByCycle()) {
            pendingInterview.put(c.getCycleId(), c.getCount());
        }
        List<PortalPerfCycleRowDto> rows = new ArrayList<>();
        for (ActiveCycleRowView r : view.getData()) {
            PortalPerfCycleRowDto row = new PortalPerfCycleRowDto();
            row.setCycleId(r.getId());
            row.setCycleName(r.getName());
            row.setProjectName(blankNull(r.getProjectname()));
            row.setCstate(r.getCstate());
            row.setBeginDate(r.getBegindate());
            row.setEndDate(r.getEnddate());
            row.setMemberCount(r.getMembercount());
            row.setPendingInterviewCount(pendingInterview.getOrDefault(r.getId(), 0));
            rows.add(row);
        }
        return new PageResultDto<>(rows, view.getTotalSize(), view.getPage(), view.getPageSize());
    }

    //================ 组织目标分解嵌套树（矩形树图/旭日图通用） ================

    @Override
    public List<PortalTargetTreeDto> buildTargetTree() {
        List<PerfTarget> all = perfTargetService.getMapTargets();
        if (all.isEmpty()) {
            return new ArrayList<>();
        }
        // 按 PARENTID 分桶（all 已 SORTCODE 升序，LinkedHashMap 保序）；空父位归一 NONE 根桶
        Map<String, List<PerfTarget>> byParent = new LinkedHashMap<>();
        Map<String, PerfTarget> byId = new HashMap<>();
        for (PerfTarget t : all) {
            byId.putIfAbsent(t.getId(), t);
            String pid = t.getParentid();
            if (pid == null || pid.isBlank()) {
                pid = "NONE";
            }
            byParent.computeIfAbsent(pid, k -> new ArrayList<>()).add(t);
        }
        List<PortalTargetTreeDto> roots = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        for (PerfTarget root : byParent.getOrDefault("NONE", List.of())) {
            roots.add(buildTreeNode(root, byParent, visited));
        }
        // 孤儿兜底：父既非 NONE 又不在全量集合中的目标，作为根下发，防异常数据丢节点
        for (PerfTarget t : all) {
            String pid = t.getParentid();
            if (pid != null && !pid.isBlank() && !"NONE".equals(pid)
                    && !byId.containsKey(pid) && !visited.contains(t.getId())) {
                roots.add(buildTreeNode(t, byParent, visited));
            }
        }
        return roots;
    }

    /**
     * 递归组树节点：叶子 value=1/totalCount=1；父 value=叶子后代累计（喂图表块面积），
     * totalCount=子树全部节点数（含自身，供提示语）。visited 防异常成环死循环，撞环按叶子收口。
     */
    private PortalTargetTreeDto buildTreeNode(PerfTarget target,
            Map<String, List<PerfTarget>> byParent, Set<String> visited) {
        PortalTargetTreeDto node = new PortalTargetTreeDto(
                target.getId(), target.getName(), target.getTgtlevel(), target.getState());
        if (!visited.add(target.getId())) {
            node.setValue(1);
            node.setTotalCount(1);
            return node;
        }
        List<PerfTarget> kids = byParent.getOrDefault(target.getId(), List.of());
        if (kids.isEmpty()) {
            node.setValue(1);
            node.setTotalCount(1);
            return node;
        }
        int leafSum = 0;
        int totalSum = 1;
        List<PortalTargetTreeDto> childDtos = new ArrayList<>();
        for (PerfTarget kid : kids) {
            PortalTargetTreeDto child = buildTreeNode(kid, byParent, visited);
            childDtos.add(child);
            leafSum += child.getValue();
            totalSum += child.getTotalCount();
        }
        node.setChildren(childDtos);
        node.setValue(leafSum);
        node.setTotalCount(totalSum);
        return node;
    }

    private int clampSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            return 20;
        }
        return Math.min(pageSize, 100);
    }

    private String joinStatus(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return null;
        }
        List<String> valid = codes.stream()
                .filter(c -> c != null && Set.of("0", "1", "2", "3", "4").contains(c.trim()))
                .map(String::trim).distinct().toList();
        return valid.isEmpty() ? null : String.join(",", valid);
    }

    private String blankNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private String statusName(String code) {
        if (code == null) {
            return null;
        }
        return switch (code) {
            case "0" -> "未入职";
            case "1" -> "试用";
            case "2" -> "正式";
            case "3" -> "离职";
            case "4" -> "退休";
            default -> null;
        };
    }

}
