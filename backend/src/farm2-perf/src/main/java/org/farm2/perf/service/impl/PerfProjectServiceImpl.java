package org.farm2.perf.service.impl;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.dto.PerfProjectCopyDto;
import org.farm2.perf.dto.PerfProjectDto;
import org.farm2.perf.dto.PerfValidateReport;
import org.farm2.perf.service.PerfProjectServiceInter;
import org.farm2.perf.service.PerfProjectValidator;
import org.farm2.perf.utils.PerfGradeUtils;
import org.farm2.perf.utils.PerfKeyValidUtils;
import org.farm2.perf.utils.PerfRruleUtils;
import org.farm2.perf.utils.PerfScopeJsonUtils;
import org.farm2.perf.utils.PerfWarnJsonTool;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * 考核项目维护（P2-F1）。
 * <p>
 * 核心规则（P2-详设 §4.2/§8.1，拍板 P2-7/P2-9/P2-11）：
 * ①PROKEY 小写规则+保留词，全局唯一、创建锁定，复制重新生成（复制 F6）；
 * ②建项目同事务生成唯一根组"总分"（GRPKEY 固定 g001（R28），不可删/移/改型，WEIGHT 恒 NULL）；
 * ③NOGRADE=1 时 GRADEJSON 强制空信封；=0 时保存期执行 E8 子集（≥2 等级/key/连续排序/区间衔接）；
 * ④POSTSCOPE [{id,name}]，空=全员；岗位 id 批量反查 HR_POSITION 存在性；
 * ⑤删除为单事务物理级联（F1 只有 group→project，后续切片在前序补 rrule/gitem/eunit）。
 *
 * @author farm2-perf
 */
@Service
public class PerfProjectServiceImpl implements PerfProjectServiceInter {

    /** 根组默认名（可改名） */
    public static final String ROOT_GROUP_NAME = "总分";
    private static final Set<String> CYCLE_TYPES = Set.of("0", "1", "2", "3", "4", "5");
    /** 季/半年/年锚点格式（MM-dd，含闰日 02-29 合法） */
    private static final java.time.format.DateTimeFormatter ANCHOR_MD =
            java.time.format.DateTimeFormatter.ofPattern("MM-dd");
    /** 公示/申诉工作日上下限 */
    private static final int MIN_DAYS = 0;
    private static final int MAX_DAYS = 365;

    @Autowired
    private PerfProjectDao perfProjectDao;
    @Autowired
    private PerfPtypeDao perfPtypeDao;
    @Autowired
    private PerfGroupDao perfGroupDao;
    @Autowired
    private PerfEunitDao perfEunitDao;
    @Autowired
    private org.farm2.perf.dao.PerfGitemDao perfGitemDao;
    @Autowired
    private org.farm2.perf.dao.PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Autowired
    private org.farm2.perf.dao.PerfRruleDao perfRruleDao;
    @Autowired
    private org.farm2.perf.dao.PerfTdataDao perfTdataDao;
    @Autowired
    private org.farm2.perf.dao.PerfTdataGroupDao perfTdataGroupDao;
    @Autowired
    private PerfProjectValidator perfProjectValidator;
    @Autowired
    private org.farm2.perf.service.PerfProjectPubstateServiceInter pubstateService;
    @Autowired
    private PerfProjectCloneService perfProjectCloneService;

    @Override
    public DataResult searchProject(DataQuery query) {
        return perfProjectDao.queryData(query);
    }

    @Override
    public PerfProject getProjectById(String id) {
        PerfProject entity = perfProjectDao.findById(id);
        if (entity != null && "9".equals(entity.getState())) {
            return null;
        }
        return entity;
    }

    @Transactional
    @Override
    public PerfProject insertProject(PerfProjectDto dto) {
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("项目名称不能为空");
        }
        String prokey = StringUtils.trimToNull(dto.getProkey());
        PerfKeyValidUtils.validateFormulaKey(prokey, "项目key");
        if (perfProjectDao.findByProkey(prokey) != null) {
            throw new RuntimeException("项目key已存在:" + prokey);
        }
        String categoryid = resolveCategory(dto.getCategoryid());
        String cycletype = resolveCycle(dto.getCycletype());
        String cycleanchor = resolveAnchor(cycletype, dto.getCycleanchor());
        String nograde = resolveFlag(dto.getNograde(), "不定档");
        String needconfirm = resolveFlag(dto.getNeedconfirm(), "目标确认");
        String needmgrconfirm = resolveNeedMgrConfirm(dto.getNeedmgrconfirm(), needconfirm);
        Integer confirmdays = resolveConfirmDays(needconfirm, dto.getConfirmdays());
        String postscope = resolvePostscope(dto.getPostscope());
        String gradejson = PerfGradeUtils.normalize(StringUtils.trimToNull(dto.getGradejson()), nograde);
        int publishDays = resolveDays(dto.getPublishdays(), "公示天数");
        int appealDays = resolveDays(dto.getAppealdays(), "申诉天数");

        PerfProject entity = new PerfProject();
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        entity.setState("1");
        //PUB-1：新建恒草稿，发布只走 /publish 端点（DB DEFAULT 兜底，显式置值防 insert 列清单差异）
        entity.setPubstate("0");
        entity.setProkey(prokey);
        entity.setName(name);
        entity.setCategoryid(categoryid);
        entity.setPostscope(postscope);
        entity.setCycletype(cycletype);
        entity.setCycleanchor(cycleanchor);
        entity.setNograde(nograde);
        entity.setNeedconfirm(needconfirm);
        entity.setNeedmgrconfirm(needmgrconfirm);
        entity.setConfirmdays(confirmdays);
        entity.setGradejson(gradejson);
        entity.setPublishdays(publishDays);
        entity.setAppealdays(appealDays);
        applyInterviewAssignRule(entity, dto.getInterviewmode(), dto.getInterviewkey());
        //F5：新建按入参装配催办配置（新建无现值，KEEP/CLEAR 均落 null，WRITE 落 JSON）
        entity.setWarnjson(
                PerfWarnJsonTool.decide(dto.getWindowRemindDays(), null).warnjson());
        entity.setNote(StringUtils.trimToNull(dto.getNote()));
        perfProjectDao.insert(entity);

        createRootGroup(entity.getId());
        return entity;
    }

    @Transactional
    @Override
    public void updateProject(PerfProjectDto dto) {
        PerfProject exist = getProjectById(dto.getId());
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("考核项目不存在:?", dto.getId()));
        String name = StringUtils.trimToEmpty(dto.getName());
        if (name.isEmpty()) {
            throw new RuntimeException("项目名称不能为空");
        }
        //PROKEY 创建锁定，dto.prokey 一律忽略（防前端绕改）
        String categoryid = resolveCategory(dto.getCategoryid());
        String cycletype = resolveCycle(dto.getCycletype());
        String cycleanchor = resolveAnchor(cycletype, dto.getCycleanchor());
        String nograde = resolveFlag(dto.getNograde(), "不定档");
        String needconfirm = resolveFlag(dto.getNeedconfirm(), "目标确认");
        String needmgrconfirm = resolveNeedMgrConfirm(dto.getNeedmgrconfirm(), needconfirm);
        Integer confirmdays = resolveConfirmDays(needconfirm, dto.getConfirmdays());
        String postscope = resolvePostscope(dto.getPostscope());
        String gradejson = PerfGradeUtils.normalize(StringUtils.trimToNull(dto.getGradejson()), nograde);
        //rrule 保存期引用拦截（F7，详设§七"引用拦截不等到发布"；UI 禁用不挡直调 API）：
        //①定档翻转为不定档时存在规则即拒；②等级 key 删除/改名被规则引用即拒（EXEMPT 固定值除外）
        List<org.farm2.perf.domain.PerfRrule> rules = perfRruleDao.findByProject(exist.getId());
        if (!rules.isEmpty()) {
            if ("1".equals(nograde)) {
                throw new RuntimeException("项目已配置 " + rules.size()
                        + " 条结果运用规则，不能转为不定档项目；请先在设计页「结果规则」窗口删除规则");
            }
            java.util.Set<String> newKeys = PerfRruleUtils.gradeKeysOf(gradejson);
            List<String> missing = rules.stream().map(org.farm2.perf.domain.PerfRrule::getGrade)
                    .filter(g -> !PerfRruleUtils.EXEMPT.equals(g) && !newKeys.contains(g))
                    .distinct().sorted().toList();
            if (!missing.isEmpty()) {
                throw new RuntimeException("等次 " + String.join("、", missing)
                        + " 正被结果运用规则引用，不能删除或改名；请先在设计页「结果规则」窗口调整规则");
            }
        }
        int publishDays = resolveDays(dto.getPublishdays(), "公示天数");
        int appealDays = resolveDays(dto.getAppealdays(), "申诉天数");

        String newNote = StringUtils.trimToNull(dto.getNote());
        boolean needClearNote = newNote == null && exist.getNote() != null;
        boolean needClearAnchor = cycleanchor == null && exist.getCycleanchor() != null;
        boolean needClearPostscope = postscope == null && exist.getPostscope() != null;
        boolean needClearConfirmDays = confirmdays == null && exist.getConfirmdays() != null;
        //F5 催办配置三态决策：KEEP=保留现值不动；CLEAR=置 null 后专用 SET NULL；WRITE=装配新 JSON
        PerfWarnJsonTool.WarnjsonDecision remindDecision =
                PerfWarnJsonTool.decide(dto.getWindowRemindDays(), exist.getWarnjson());
        boolean needClearWarnjson = remindDecision.isClear() && exist.getWarnjson() != null;
        exist.setName(name);
        exist.setCategoryid(categoryid);
        exist.setCycletype(cycletype);
        exist.setCycleanchor(cycleanchor);
        exist.setNograde(nograde);
        exist.setNeedconfirm(needconfirm);
        exist.setNeedmgrconfirm(needmgrconfirm);
        exist.setConfirmdays(confirmdays);
        exist.setGradejson(gradejson);
        exist.setPublishdays(publishDays);
        exist.setAppealdays(appealDays);
        boolean clearInterviewAssignee = applyInterviewAssignRule(exist, dto.getInterviewmode(), dto.getInterviewkey());
        exist.setNote(newNote);
        if (remindDecision.kind() != PerfWarnJsonTool.DecisionKind.KEEP) {
            exist.setWarnjson(remindDecision.warnjson());
        }
        //通用 update 跳过 null：清空类字段一律"实体先置 null→update→专用 SET NULL"（顺序颠倒会被 update 回写旧值）
        exist.setPostscope(postscope);
        FarmDbFields.initUpdateBean(exist, FarmUserContextLoader.getCurrentUser());
        perfProjectDao.update(exist);
        if (needClearPostscope) {
            perfProjectDao.clearPostscope(exist.getId());
        }
        if (needClearNote) {
            perfProjectDao.clearNote(exist.getId());
        }
        if (needClearAnchor) {
            perfProjectDao.clearCycleanchor(exist.getId());
        }
        if (needClearConfirmDays) {
            perfProjectDao.clearConfirmdays(exist.getId());
        }
        if (needClearWarnjson) {
            perfProjectDao.clearWarnjson(exist.getId());
        }
        if (clearInterviewAssignee) {
            perfProjectDao.clearInterviewAssignee(exist.getId());
        }
        //PUB-2：项目主表编辑（含周期定义窗/等次规则窗两个保存口）成功后自动回草稿
        pubstateService.touchToDraft(exist.getId());
    }

    @Transactional
    @Override
    public void deleteProject(String id) {
        PerfProject exist = getProjectById(id);
        FarmExceptionUtils.throwNullEx(exist, I18n.msg("考核项目不存在:?", id));
        //删除拦截：他项目引用组引用了本项目（防悬空 REFPROJECTID，否则 P4 求值缺分且无告警）
        List<String> referencers = perfGroupRefprojectDao.findReferencingProjectNames(id);
        if (!referencers.isEmpty()) {
            throw new RuntimeException("本项目正被以下项目的引用组引用："
                    + String.join("、", referencers) + "；请先在对方项目中删除对应引用再删除本项目");
        }
        //级联顺序（P2 详设 §七）：rrule → gitem → eunit → refproject → group（含根组）→ project。
        perfRruleDao.deleteByProjectId(id);
        perfGitemDao.deleteByProjectId(id);
        perfEunitDao.deleteByProjectId(id);
        //引用组的引用项目行先于组删除（F3.5）
        perfGroupRefprojectDao.deleteByProjectId(id);
        perfGroupDao.deleteByProjectId(id);
        //测试数据两表级联（P3-F6a，详设 §2.3：先组级行后套）
        perfTdataGroupDao.deleteByProjectId(id);
        perfTdataDao.deleteByProjectId(id);
        perfProjectDao.deleteById(id);
    }

    @Override
    public PerfValidateReport validateProject(String id) {
        return perfProjectValidator.validate(id);
    }

    @Override
    public PerfProject copyProject(String sourceId, PerfProjectCopyDto dto) {
        //事务边界在 CloneService（跨 bean 调用，代理生效）；本类只做委托
        return perfProjectCloneService.clone(sourceId, dto);
    }

    /*--------------------------------- 内部规则 ---------------------------------*/

    /**
     * R4F：三态自动安排。空值按不自动安排；统一指定时必须实时反查启用真人账号。
     * 返回是否需要专用SQL清空旧指定人（通用update跳过null）。
     */
    private boolean applyInterviewAssignRule(PerfProject project, String rawMode, String rawKey) {
        String mode = StringUtils.isBlank(rawMode) ? "0" : rawMode.trim();
        if (!List.of("0", "1", "2").contains(mode)) {
            throw new RuntimeException("自动安排点评人仅支持：不自动安排、按直接上级、统一指定人员");
        }
        project.setInterviewmode(mode);
        if (!"2".equals(mode)) {
            boolean clear = project.getInterviewkey() != null || project.getInterviewname() != null;
            project.setInterviewkey(null);
            project.setInterviewname(null);
            return clear;
        }
        String key = StringUtils.trimToNull(rawKey);
        if (key == null) {
            throw new RuntimeException("统一指定人员时必须选择点评人");
        }
        org.farm2.perf.domain.NameRow user = perfProjectDao.findEnabledUser(key);
        if (user == null || StringUtils.isBlank(user.getUserkey())) {
            throw new RuntimeException("指定点评人不存在、已停用或不是真人账号");
        }
        project.setInterviewkey(user.getUserkey());
        project.setInterviewname(user.getName());
        return false;
    }


    /** 建项目同事务生成唯一根组（P2-7）：PARENTID=NONE、TREECODE=自身ID、GROUPTYPE=1、WEIGHT 恒 NULL。
     *  GRPKEY 固定 g001（R28）；同事务新项目不可能撞 uk，撞码即真异常直接上抛，不重试 */
    private void createRootGroup(String projectId) {
        PerfGroup root = new PerfGroup();
        FarmDbFields.initInsertBean(root, FarmUserContextLoader.getCurrentUser());
        root.setState("1");
        root.setProjectid(projectId);
        root.setParentid("NONE");
        root.setTreecode("");//先占位，插入后回填自身 ID
        root.setSortcode(1);
        root.setGrpkey("g001");//根组固定短码（R28：类型字母+3 位顺序号）
        root.setName(ROOT_GROUP_NAME);
        root.setGrouptype("1");
        root.setWeight(null);
        root.setMaxscore(null);
        root.setMinscore(BigDecimal.ZERO);//R43 下限默认 0（不倒扣）
        root.setInitscore(BigDecimal.ZERO);
        root.setChildaggr("weighted_sum");
        //票内汇总 ITEMAGG/FORMULAITEM 自 P4-F0 起在评分单元上（DB 默认 weighted_sum）
        perfGroupDao.insert(root);
        root.setTreecode(root.getId());
        perfGroupDao.update(root);
    }

    private String resolveCategory(String categoryid) {
        String id = StringUtils.trimToNull(categoryid);
        if (id == null || "NONE".equals(id)) {
            return "NONE";
        }
        PerfPtype category = perfPtypeDao.findById(id);
        if (category == null || "9".equals(category.getState())) {
            throw new RuntimeException("项目分类不存在:" + id);
        }
        return id;
    }

    private String resolveCycle(String cycletype) {
        String value = StringUtils.trimToNull(cycletype);
        if (value == null) {
            return "2";//DB 默认季；前端下拉必选，空仅 API 直调兜底
        }
        if (!CYCLE_TYPES.contains(value)) {
            throw new RuntimeException("周期节奏非法（0周/1月/2季/3半年/4年/5不定期）:" + value);
        }
        return value;
    }

    /**
     * 周期锚点（P2-19）：0周=1~7（周一~周日）；1月=1~31（每月几日，短月取月末）；
     * 2季/3半年/4年=MM-dd（几月几日）；5不定期恒 NULL；空=默认锚（周一/1日/1月1日）。
     */
    private String resolveAnchor(String cycletype, String anchor) {
        if ("5".equals(cycletype)) {
            return null;
        }
        String v = StringUtils.trimToNull(anchor);
        if (v == null) {
            return null;
        }
        switch (cycletype) {
            case "0":
                if (v.matches("^[1-7]$")) {
                    return v;
                }
                throw new RuntimeException("周度锚点须为 1~7（周一~周日）:" + v);
            case "1":
                if (v.matches("^([1-9]|[12][0-9]|3[01])$")) {
                    return v;
                }
                throw new RuntimeException("月度锚点须为 1~31（每月几日起算）:" + v);
            default:
                try {
                    java.time.MonthDay.parse(v, ANCHOR_MD);
                    return v;
                } catch (java.time.format.DateTimeParseException e) {
                    throw new RuntimeException("周期锚点须为 MM-dd（几月几日起算，如 07-01）:" + v);
                }
        }
    }

    /** 开关位归一：空=0，只许 0/1 */
    private String resolveFlag(String value, String label) {
        if (StringUtils.isBlank(value)) {
            return "0";
        }
        if (!"0".equals(value) && !"1".equals(value)) {
            throw new RuntimeException(label + "取值只能为 0 或 1:" + value);
        }
        return value;
    }

    /**
     * 需要上级复核归一（F1b 二级开关，D-70）。刻意不沿用 {@link #resolveFlag}：
     * 那个方法空白一律返 "0"，若复用，任何漏带该字段的保存请求都会把老项目静默翻成仅本人模式。
     * 本方法口径：免确认（NEEDCONFIRM≠1）时该开关无意义，强制 "1" 占位；
     * 开启确认且入参空白→"1"（默认双签，保老语义）；显式传值只许 0/1。
     */
    private String resolveNeedMgrConfirm(String raw, String needconfirm) {
        if (!"1".equals(needconfirm)) {
            return "1";
        }
        if (StringUtils.isBlank(raw)) {
            return "1";
        }
        if (!"0".equals(raw) && !"1".equals(raw)) {
            throw new RuntimeException("需要上级复核取值只能为 0 或 1:" + raw);
        }
        return raw;
    }

    private int resolveDays(Integer days, String label) {
        if (days == null) {
            return 5;
        }
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw new RuntimeException(label + "须在 " + MIN_DAYS + "~" + MAX_DAYS + " 之间:" + days);
        }
        return days;
    }

    /**
     * 目标确认期限归一（R40：配置随周期定义窗）：NEEDCONFIRM=0 恒 NULL（免确认无期限）；
     * 开启时空=不限期（NULL）；配了须 -365~365 整工作日（负=周期开始前完成确认，0=起始日当天截止；
     * 起算=周期起始日，不定期=实例起始日/建档日；运行期 P4 消费）。
     */
    private Integer resolveConfirmDays(String needconfirm, Integer days) {
        if (!"1".equals(needconfirm)) {
            return null;
        }
        if (days == null) {
            return null;
        }
        if (days < -MAX_DAYS || days > MAX_DAYS) {
            throw new RuntimeException("目标确认期限须在 -" + MAX_DAYS + "~" + MAX_DAYS + " 个工作日之间:" + days);
        }
        return days;
    }


    /**
     * 考核范围三维归一+存在性反查（P4-F1：岗位/机构/角色并集；旧裸数组兼容归入岗位）；空=全员 null。
     * 范围解析（主兼岗/机构子树/角色成员并集→与在任主岗交集）在周期启动时执行。
     */
    private String resolvePostscope(String raw) {
        String normalized = PerfScopeJsonUtils.normalizeScope(raw, "考核范围", false);
        if (normalized == null) {
            return null;
        }
        PerfScopeJsonUtils.ScopeParts parts = PerfScopeJsonUtils.extract(normalized);
        if (perfProjectDao.countEnabledPositions(parts.posts()) != parts.posts().size()) {
            throw new RuntimeException("考核范围中存在已停用或不存在的岗位，请重新选择");
        }
        if (perfProjectDao.countEnabledOrgs(parts.orgs()) != parts.orgs().size()) {
            throw new RuntimeException("考核范围中存在已停用或不存在的机构，请重新选择");
        }
        if (perfProjectDao.countEnabledRoles(parts.roles()) != parts.roles().size()) {
            throw new RuntimeException("考核范围中存在已停用或不存在的角色，请重新选择");
        }
        return normalized;
    }
}
