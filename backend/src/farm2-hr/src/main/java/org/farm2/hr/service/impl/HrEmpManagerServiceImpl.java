package org.farm2.hr.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpManagerDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.hr.domain.HrPosition;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.hr.dto.ManagerChangeDto;
import org.farm2.hr.dto.ManagerCorrectDto;
import org.farm2.hr.dto.UpChainView;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 员工汇报关系
 *
 * @author farm2-hr
 */
@Service
@Slf4j
public class HrEmpManagerServiceImpl implements HrEmpManagerServiceInter {

    /** 关系类型：自动推导（定岗/调岗时系统创建，跟随岗位级联调整） */
    private static final String RELTYPE_AUTO = "1";
    /** 关系类型：手工指定（换上级/纠错创建，级联不触碰） */
    private static final String RELTYPE_MANUAL = "2";
    /** 走查深度上限：真实组织层级远低于此，纯脏数据保护（环由 seen 先行拦截，此为双保险） */
    private static final int MAX_CHAIN_DEPTH = 50;
    /**
     * 无职务者的管理级别：管理链最底层，任何挂职务者都严格高于他。
     * 刻意用负数：hr_job_grade.LEVELNUM 是管理员可录入的正整数（种子从 1 起），
     * 哨兵取负数与业务取值域物理隔离，杜绝"真实职等=1 撞上哨兵"的静默错指。
     */
    private static final int DUTY_LEVEL_NONE = -2;
    /**
     * 职务存在但未配置职等（含职务行被删）的保守级别：能管无职务员工（-1 > -2），
     * 不与任何真实职务（LEVELNUM≥1）争高低。同为负数哨兵，不占业务取值域。
     */
    private static final int DUTY_LEVEL_UNCONFIGURED = -1;

    @Autowired
    private HrEmpManagerDao hrEmpManagerDao;
    @Autowired
    private HrEmpPositionDao hrEmpPositionDao;
    @Autowired
    private HrPositionDao hrPositionDao;
    @Autowired
    private HrJobGradeDao hrJobGradeDao;
    @Autowired
    private HrDutyDao hrDutyDao;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;

    @Transactional
    @Override
    public HrEmpManager changeManager(ManagerChangeDto dto) {
        String managerkey = StringUtils.isBlank(dto.getManagerkey()) ? "NONE" : dto.getManagerkey();
        if (managerkey.equals(dto.getUserkey())) {
            throw new RuntimeException(I18n.msg("直属上级不能是员工本人:?", dto.getUserkey()));
        }
        //上级账号必须存在（且未删除），防止汇报线指向拼写错误的登录名
        assertManagerValid(managerkey);
        //环检测：沿上级链走不到本人
        assertNoCycle(dto.getUserkey(), managerkey);
        HrEmpManager current = getCurrentManager(dto.getUserkey());
        if (current != null) {
            // 规则 4：新生效日必须晚于旧记录生效日
            if (dto.getStartdate().compareTo(current.getStartdate()) <= 0) {
                throw new RuntimeException(I18n.msg("新生效日必须晚于原汇报关系生效日:?", current.getStartdate()));
            }
            // 规则 3：旧记录只填 ENDDATE（生效日前一天），不改业务字段
            current.setEnddate(HrDates.dayBefore(dto.getStartdate()));
            current.setNote(appendNote(current.getNote(), dto.getNote()));
            FarmDbFields.initUpdateBean(current, FarmUserContextLoader.getCurrentUser());
            hrEmpManagerDao.update(current);
        }
        return insertManager(dto.getUserkey(), managerkey, dto.getStartdate(), "NONE", RELTYPE_MANUAL, dto.getNote());
    }

    @Transactional
    @Override
    public HrEmpManager correct(ManagerCorrectDto dto) {
        HrEmpManager old = getEmpManagerById(dto.getId());
        FarmExceptionUtils.throwNullEx(old, I18n.msg("汇报关系记录不存在:?", dto.getId()));
        // 仅有效记录可纠错（作废/已删记录拒绝，防止借纠错复活）
        if (!"1".equals(old.getState())) {
            throw new RuntimeException(I18n.msg("仅有效记录可以纠错，该记录状态为?，请重新查询:?", old.getState(), dto.getId()));
        }
        String managerkey = StringUtils.isBlank(dto.getManagerkey()) ? "NONE" : dto.getManagerkey();
        if (managerkey.equals(old.getUserkey())) {
            throw new RuntimeException(I18n.msg("直属上级不能是员工本人:?", old.getUserkey()));
        }
        assertManagerValid(managerkey);
        //重开的若是当前有效线，做环检测
        if (HrDates.isNone(dto.getEnddate())) {
            assertNoCycle(old.getUserkey(), managerkey);
        }
        if (!HrDates.isNone(dto.getEnddate()) && dto.getEnddate().compareTo(dto.getStartdate()) < 0) {
            throw new RuntimeException(I18n.msg("结束日不能早于生效日:?", dto.getStartdate()));
        }
        // 规则 2：重开记录若在任（ENDDATE='NONE'），不能有其他有效汇报关系
        if (HrDates.isNone(dto.getEnddate())) {
            HrEmpManager current = getCurrentManager(old.getUserkey());
            if (current != null && !current.getId().equals(old.getId())) {
                throw new RuntimeException(I18n.msg("员工已存在其他有效汇报关系:?", old.getUserkey()));
            }
        }
        // 规则 5：作废旧记录 + 重开正确记录（关系类型沿用原记录）
        old.setState("0");
        old.setNote(appendNote(old.getNote(), "作废：" + StringUtils.defaultString(dto.getNote())));
        FarmDbFields.initUpdateBean(old, FarmUserContextLoader.getCurrentUser());
        hrEmpManagerDao.update(old);
        return insertManager(old.getUserkey(), managerkey, dto.getStartdate(), dto.getEnddate(), old.getReltype(),
                "纠错自 " + old.getId() + (StringUtils.isNotBlank(dto.getNote()) ? "：" + dto.getNote() : ""));
    }

    @Override
    public HrEmpManager getCurrentManager(String userkey) {
        List<HrEmpManager> list = hrEmpManagerDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false))
                .getData(HrEmpManager.class);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 汇报链走查：本人先入 seen（回到本人即自环），逐跳取有效汇报线——
     * 无有效线：链空=无直属上级，链非空=中游断裂；上级 NONE：链空=无上级，链非空=正常到顶。
     */
    @Override
    public UpChainView findFirstUpChain(String userkey) {
        UpChainView view = new UpChainView();
        if (StringUtils.isBlank(userkey)) {
            view.setReason(UpChainView.REASON_NO_MANAGER);
            return view;
        }
        Set<String> seen = new HashSet<>();
        seen.add(userkey);
        String cursor = userkey;
        while (true) {
            HrEmpManager line = getCurrentManager(cursor);
            if (line == null) {
                view.setReason(view.getChain().isEmpty()
                        ? UpChainView.REASON_NO_MANAGER : UpChainView.REASON_BROKEN);
                return view;
            }
            String manager = line.getManagerkey();
            if (StringUtils.isBlank(manager) || "NONE".equals(manager)) {
                view.setReason(view.getChain().isEmpty()
                        ? UpChainView.REASON_NO_MANAGER : UpChainView.REASON_TOP);
                return view;
            }
            if (!seen.add(manager)) {
                view.setReason(UpChainView.REASON_RING);
                return view;
            }
            view.getChain().add(manager);
            if (view.getChain().size() >= MAX_CHAIN_DEPTH) {
                view.setReason(UpChainView.REASON_MAX_DEPTH);
                return view;
            }
            cursor = manager;
        }
    }

    /**
     * 下链 BFS（P6-1 TR-35）：主管本人先入 seen 防自环，逐层取现行直接下属；
     * directOnly 第一层后即停，全层级沿 frontier 向下展开至无新人或深度兜底。
     */
    @Override
    public java.util.Set<String> findSubChain(String managerKey, boolean directOnly) {
        java.util.Set<String> result = new java.util.LinkedHashSet<>();
        if (StringUtils.isBlank(managerKey) || "NONE".equals(managerKey.trim())) {
            return result;
        }
        java.util.Set<String> seen = new HashSet<>();
        seen.add(managerKey.trim());
        List<String> frontier = List.of(managerKey.trim());
        int depth = 0;
        while (!frontier.isEmpty()) {
            List<String> next = new java.util.ArrayList<>();
            for (String mgr : frontier) {
                for (String sub : hrEmpManagerDao.findDirectSubordinateKeys(mgr)) {
                    if (sub != null && seen.add(sub)) {
                        result.add(sub);
                        next.add(sub);
                    }
                }
            }
            depth++;
            if (directOnly || depth >= MAX_CHAIN_DEPTH) {
                break;
            }
            frontier = next;
        }
        return result;
    }

    @Transactional
    @Override
    public void endCurrentManager(String userkey, String enddate, String note) {
        HrEmpManager current = getCurrentManager(userkey);
        if (current == null) {
            return;
        }
        if (enddate.compareTo(current.getStartdate()) < 0) {
            enddate = current.getStartdate();
        }
        current.setEnddate(enddate);
        current.setNote(appendNote(current.getNote(), note));
        FarmDbFields.initUpdateBean(current, FarmUserContextLoader.getCurrentUser());
        hrEmpManagerDao.update(current);
    }

    @Transactional
    @Override
    public HrEmpManager ensureDefaultManager(String userkey, String orgid, String startdate, String managerkey) {
        // 规则 8：已有有效汇报记录则不触碰
        if (getCurrentManager(userkey) != null) {
            return null;
        }
        if (StringUtils.isBlank(managerkey)) {
            // 无显式指定：按职务级别沿机构树推导，写入前结构性防环断言
            Map<String, Integer> levelCache = new HashMap<>();//单次定岗运行内缓存，方法结束即弃
            DerivedCharge derived = deriveOrgCharge(orgid, userkey, currentUserDutyLevel(userkey, levelCache), levelCache);
            if (!"NONE".equals(derived.managerkey)) {
                assertHierarchyValid(userkey, derived);
            }
            return insertManager(userkey, derived.managerkey, startdate, "NONE", RELTYPE_AUTO, "定岗自动创建");
        }
        // 显式指定（定岗表单/流程传入）：沿用人工指定语义，不做职务级别断言；本人兜底归一为 NONE
        String key = managerkey.equals(userkey) ? "NONE" : managerkey;
        return insertManager(userkey, key, startdate, "NONE", RELTYPE_AUTO, "定岗自动创建");
    }

    @Transactional
    @Override
    public void rederiveAutoLines(String orgid, String effectDate) {
        //本机构【含子孙】当前在任主岗员工逐一重推导（只动"自动推导"的汇报关系，手工指定的不触碰）。
        //范围必须含子孙：推导沿机构树向上找负责人，父机构候选变化（新负责人到任/离开）会改变
        //子机构落空线与既有线的推导结果，任职变动须向下级联通知（圈定口径同 rederiveScope）
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("ISMAIN", "1", "="))
                .addRule(new DBRule("STATE", "1", "="))
                .addRule(new DBRule("ENDDATE", "NONE", "="))
                .setCount(false).setPageSizeAll();
        LocalOrg org = localOrgServiceImpl.getLocalOrgById(orgid);
        if (org != null && StringUtils.isNotBlank(org.getTreecode())) {
            //机构含子孙（TREECODE 前缀，参数化防注入）
            query.addRule(new org.farm2.tools.db.commons.SqlRule(
                    " and (ORGID in (SELECT ID FROM FARM2_LOCAL_ORG WHERE TREECODE like ?))",
                    org.getTreecode() + "%"));
        } else {
            query.addRule(new DBRule("ORGID", orgid, "="));
        }
        List<HrEmpPosition> currents = hrEmpPositionDao.queryData(query).getData(HrEmpPosition.class);
        Set<String> seen = new HashSet<>();//主岗唯一，防御重复行
        Map<String, Integer> levelCache = new HashMap<>();//整轮级联共享职务级别缓存，避免同职务反复查库
        for (HrEmpPosition ep : currents) {
            if (!seen.add(ep.getUserkey())) {
                continue;
            }
            HrEmpManager current = getCurrentManager(ep.getUserkey());
            if (current != null && RELTYPE_MANUAL.equals(current.getReltype())) {
                continue;//手工线不触碰
            }
            //各行以自己任职机构为推导起点（子树内机构各异，不能统一用入参 orgid）
            replaceAutoLine(current, ep.getUserkey(), ep.getOrgid(), effectDate, levelCache);
        }
    }

    @Transactional
    @Override
    public void rederiveLinesPointingTo(String managerkey, String effectDate) {
        if (managerkey == null || "NONE".equals(managerkey)) {
            return;
        }
        // 跨机构查全部当前自动线（下级机构经父级推导来的线也在其中）
        List<HrEmpManager> lines = hrEmpManagerDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("MANAGERKEY", managerkey, "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .addRule(new DBRule("RELTYPE", RELTYPE_AUTO, "="))
                        .setCount(false).setPageSizeAll())
                .getData(HrEmpManager.class);
        Map<String, Integer> levelCache = new HashMap<>();//整轮重推导共享职务级别缓存
        for (HrEmpManager line : lines) {
            // 以员工当前在任主岗机构为推导起点；无主岗的保留原线，等其机构下次变动处理
            List<HrEmpPosition> mains = hrEmpPositionDao.queryData(DataQuery.getInstance()
                            .addRule(new DBRule("USERKEY", line.getUserkey(), "="))
                            .addRule(new DBRule("ISMAIN", "1", "="))
                            .addRule(new DBRule("STATE", "1", "="))
                            .addRule(new DBRule("ENDDATE", "NONE", "="))
                            .setCount(false))
                    .getData(HrEmpPosition.class);
            if (!mains.isEmpty()) {
                replaceAutoLine(line, line.getUserkey(), mains.get(0).getOrgid(), effectDate, levelCache);
            }
        }
    }

    /**
     * 按机构重新推导一条自动线并在变化时替换（无当前线时能推导则补建）。
     *
     * @return 0=无变化 / 1=调整（结束旧线开新线或作废重开）/ 2=补建（原落空现在能推出）
     */
    private int replaceAutoLine(HrEmpManager current, String userkey, String orgid, String effectDate,
                                Map<String, Integer> levelCache) {
        DerivedCharge derived = deriveOrgCharge(orgid, userkey, currentUserDutyLevel(userkey, levelCache), levelCache);
        if (current == null) {
            //原本无汇报关系（推导曾落空），现在能推导出负责人则补建
            if (!"NONE".equals(derived.managerkey)) {
                assertHierarchyValid(userkey, derived);
                insertManager(userkey, derived.managerkey, effectDate, "NONE", RELTYPE_AUTO, "负责人到任自动补建");
                return 2;
            }
            return 0;
        }
        if (derived.managerkey.equals(current.getManagerkey())) {
            return 0;
        }
        if (!"NONE".equals(derived.managerkey)) {
            assertHierarchyValid(userkey, derived);
        }
        if (HrDates.dayBefore(effectDate).compareTo(current.getStartdate()) < 0) {
            //新线生效日不晚于旧线生效日（同日多次变动/补录历史）：旧线作废而非填 ENDDATE，
            //避免与新线时段重叠（违反单一有效汇报关系）
            current.setState("0");
            current.setNote(appendNote(current.getNote(), "作废：负责人变动自动调整"));
        } else {
            //推导结果变化：结束旧线（生效日前一天）
            current.setEnddate(HrDates.dayBefore(effectDate));
            current.setNote(appendNote(current.getNote(), "负责人变动自动调整"));
        }
        FarmDbFields.initUpdateBean(current, FarmUserContextLoader.getCurrentUser());
        hrEmpManagerDao.update(current);
        insertManager(userkey, derived.managerkey, effectDate, "NONE", RELTYPE_AUTO, "负责人变动自动调整");
        return 1;
    }

    @Transactional
    @Override
    public java.util.Map<String, Integer> rederiveScope(String orgid) {
        //圈定范围：orgid 有效=该机构含子孙（TREECODE 前缀），否则全量不过滤
        DataQuery query = DataQuery.getInstance()
                .addRule(new DBRule("ISMAIN", "1", "="))
                .addRule(new DBRule("STATE", "1", "="))
                .addRule(new DBRule("ENDDATE", "NONE", "="))
                .setCount(false).setPageSizeAll();
        if (StringUtils.isNotBlank(orgid) && !"NONE".equals(orgid)) {
            LocalOrg org = localOrgServiceImpl.getLocalOrgById(orgid);
            if (org != null && StringUtils.isNotBlank(org.getTreecode())) {
                //机构含子孙（TREECODE 前缀，参数化防注入）
                query.addRule(new org.farm2.tools.db.commons.SqlRule(
                        " and (ORGID in (SELECT ID FROM FARM2_LOCAL_ORG WHERE TREECODE like ?))",
                        org.getTreecode() + "%"));
            } else {
                query.addRule(new DBRule("ORGID", orgid, "="));
            }
        }
        List<HrEmpPosition> mains = hrEmpPositionDao.queryData(query).getData(HrEmpPosition.class);
        String today = org.farm2.tools.time.FarmTimeTool.getTimeDate14().substring(0, 8);
        int adjusted = 0, created = 0, unchanged = 0, skippedManual = 0, total = 0;
        Set<String> seen = new HashSet<>();//主岗唯一，防御重复行
        Map<String, Integer> levelCache = new HashMap<>();//全量刷新整轮共享，同职务只解析一次
        for (HrEmpPosition main : mains) {
            if (!seen.add(main.getUserkey())) {
                continue;
            }
            total++;
            HrEmpManager current = getCurrentManager(main.getUserkey());
            if (current != null && RELTYPE_MANUAL.equals(current.getReltype())) {
                skippedManual++;//手工线是人工例外，刷新不触碰
                continue;
            }
            switch (replaceAutoLine(current, main.getUserkey(), main.getOrgid(), today, levelCache)) {
                case 1 -> adjusted++;
                case 2 -> created++;
                default -> unchanged++;
            }
        }
        // 刷新后体检：全员汇报链环扫描。结构性防环保证自动线无环，检出的环只可能来自手工线/历史脏数据
        int rings = countRings(seen);
        if (rings > 0) {
            log.warn("汇报关系重推导后仍检出 {} 处汇报环，请核查手工线或历史脏数据（范围机构={}）", rings, orgid);
        }
        java.util.Map<String, Integer> stats = new java.util.LinkedHashMap<>();
        stats.put("total", total);
        stats.put("adjusted", adjusted);
        stats.put("created", created);
        stats.put("unchanged", unchanged);
        stats.put("skippedManual", skippedManual);
        stats.put("rings", rings);
        return stats;
    }

    /** 上级账号校验：必须存在且未删除（停用账号放行，手工虚线属人工例外，前端会警示） */
    private void assertManagerValid(String managerkey) {
        if ("NONE".equals(managerkey)) {
            return;
        }
        LocalUser manager = localUserServiceImpl.getLocalUserByLoginName(managerkey);
        FarmExceptionUtils.throwNullEx(manager, I18n.msg("直属上级账号不存在:?", managerkey));
        if ("9".equals(manager.getState())) {
            throw new RuntimeException(I18n.msg("直属上级账号已删除:?", managerkey));
        }
    }

    /** 环检测：从候选上级沿当前汇报链上行，走回员工本人即拒绝 */
    private void assertNoCycle(String userkey, String managerkey) {
        if ("NONE".equals(managerkey)) {
            return;
        }
        Set<String> seen = new HashSet<>();
        String cursor = managerkey;
        while (!"NONE".equals(cursor)) {
            if (cursor.equals(userkey)) {
                throw new RuntimeException(I18n.msg("不能形成汇报环（沿上级链回到了本人）:?", userkey));
            }
            if (!seen.add(cursor)) {
                return;//上游本身已有环，不继续扩散
            }
            HrEmpManager upLine = getCurrentManager(cursor);
            cursor = upLine == null ? "NONE" : upLine.getManagerkey();
        }
    }

    /** 职等未知时的哨兵值（比任何真实 LEVELNUM 都大，排序时自然靠后） */
    private static final int GRADE_NUM_UNKNOWN = Integer.MAX_VALUE - 1;

    /**
     * 机构负责人推导（职务级别版，无"本人"语义场景，如空挂岗位基准求汇报人）：
     * 锚点为岗位职务——沿机构树逐圈找"职务级别严格高于锚点职务"的在任管理者
     * （机构就近优先：祖先本体→同层子机构→更高祖先）；同职务级别互不指认。
     */
    @Override
    public String deriveChargeOfOrg(String orgid, String anchorDutyid) {
        //无锚点职务（null/NONE）=最低哨兵，任何挂真实职务者都合格
        Map<String, Integer> levelCache = new HashMap<>();//单次公共推导的运行内缓存
        int anchorLevel = dutyLevelOfDuty(anchorDutyid, levelCache);
        return deriveOrgCharge(orgid, null, anchorLevel, levelCache).managerkey;
    }

    /**
     * 员工基准推导：以员工当前主岗的职务级别为锚点、排除员工本人，
     * 沿"任职机构→父机构"逐圈子树搜索职务级别严格更高的在任管理者；全链落空返回 NONE。
     */
    private DerivedCharge deriveOrgCharge(String orgid, String excludeUserkey, int userDutyLevel,
                                          Map<String, Integer> levelCache) {
        Set<String> visitedOrgs = new HashSet<>();
        String cursor = orgid;
        while (cursor != null && !"NONE".equals(cursor) && visitedOrgs.add(cursor)) {
            LocalOrg ancestor = localOrgServiceImpl.getLocalOrgById(cursor);
            if (ancestor == null) {
                break;
            }
            Candidate found = findChargeUnderAncestor(ancestor, excludeUserkey, userDutyLevel, visitedOrgs, levelCache);
            if (found != null) {
                return new DerivedCharge(found.userkey, userDutyLevel, found.level);
            }
            cursor = ancestor.getParentid();
        }
        return DerivedCharge.none(userDutyLevel);
    }

    /**
     * 在某祖先机构的整棵子树内找合格上级：
     * 机构按 TREECODE 长度（=深度）分层、由近及远逐层搜索（祖先本体天然是第一层），
     * 层内取职务级别严格高于锚点的最低者，同级别并列取建档最早；
     * 本层无合格者才走向更远层（机构就近优先），整棵子树无合格者返回 null。
     * 途经机构全部加入 visitedOrgs，供上溯到更高祖先时去重，避免重复扫描。
     */
    private Candidate findChargeUnderAncestor(LocalOrg ancestor, String excludeUserkey,
                                              int userDutyLevel, Set<String> visitedOrgs,
                                              Map<String, Integer> levelCache) {
        if (StringUtils.isBlank(ancestor.getTreecode())) {
            return null;
        }
        //32 位定长拼接是全框架 TREECODE invariant（LocalOrgServiceImpl 父treecode+本ID 无分隔符）；
        //万一被手工 SQL/导入破坏，分层会静默失序，这里留 warn 痕迹便于排查
        if (ancestor.getTreecode().length() % 32 != 0) {
            log.warn("机构 TREECODE 长度非 32 整数倍，机构就近分层可能失序：orgid={}, treecode={}",
                    ancestor.getId(), ancestor.getTreecode());
        }
        String treePrefix = ancestor.getTreecode() + "%";
        //子树机构一次取回，按深度（TREECODE 为定长 ID 拼接，长度相等=同深度）分层
        List<LocalOrg> orgs = localOrgServiceImpl.getLocalOrgs(DataQuery.getInstance()
                .addRule(new org.farm2.tools.db.commons.SqlRule(" and TREECODE like ?", treePrefix))
                .setCount(false).setPageSizeAll());
        TreeMap<Integer, List<String>> layers = new TreeMap<>();
        for (LocalOrg o : orgs) {
            //祖先本体在推导入口已入 visited 防环，但本体是本圈第一层，必须纳入；其余机构 visited 去重
            boolean isAncestorBody = o.getId().equals(ancestor.getId());
            if (!isAncestorBody && visitedOrgs.contains(o.getId())) {
                continue;//更低祖先层级已扫
            }
            layers.computeIfAbsent(o.getTreecode().length(), k -> new ArrayList<>()).add(o.getId());
        }
        if (layers.isEmpty()) {
            return null;
        }
        //子树全部在任主岗一次取回（CTIME 升序支撑"并列取建档最早"），内存按机构分组分层筛选
        DataQuery postQuery = DataQuery.getInstance()
                .addRule(new DBRule("ISMAIN", "1", "="))
                .addRule(new DBRule("STATE", "1", "="))
                .addRule(new DBRule("ENDDATE", "NONE", "="))
                .addRule(new org.farm2.tools.db.commons.SqlRule(
                        " and (ORGID in (SELECT ID FROM FARM2_LOCAL_ORG WHERE TREECODE like ?))",
                        treePrefix))
                .setCount(false).setPageSizeAll();
        postQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.ASC));
        List<HrEmpPosition> posts = hrEmpPositionDao.queryData(postQuery).getData(HrEmpPosition.class);
        Map<String, List<HrEmpPosition>> postsByOrg = new HashMap<>();
        for (HrEmpPosition post : posts) {
            postsByOrg.computeIfAbsent(post.getOrgid(), k -> new ArrayList<>()).add(post);
        }
        for (List<String> layerOrgIds : layers.values()) {
            List<HrEmpPosition> layerPosts = new ArrayList<>();
            for (String oid : layerOrgIds) {
                layerPosts.addAll(postsByOrg.getOrDefault(oid, List.of()));
            }
            //跨机构合并后显式按建档时间排序，保证"同级别并列取最早"是全层口径而非单机构口径
            layerPosts.sort(Comparator.comparing(HrEmpPosition::getCtime));
            Candidate best = null;
            for (HrEmpPosition ep : layerPosts) {
                if (ep.getUserkey().equals(excludeUserkey)) {
                    continue;
                }
                HrPosition position = hrPositionDao.findById(ep.getPositionid());
                if (position == null) {
                    continue;
                }
                int level = dutyLevelOf(position, levelCache);
                if (level <= userDutyLevel) {
                    continue;//职务级别严格更高：同级（新老经理交接互指）与低级一律排除
                }
                if (best == null || level < best.level) {
                    best = new Candidate(ep.getUserkey(), level);
                }
            }
            if (best != null) {
                return best;//本层命中即返回，不走向更远机构（机构就近优先）
            }
        }
        //整棵子树无合格者：本圈机构全部标记，上溯到更高祖先时不再重复评估
        for (List<String> layerOrgIds : layers.values()) {
            visitedOrgs.addAll(layerOrgIds);
        }
        return null;
    }

    /**
     * 员工当前主岗的职务级别（汇报推导锚点）：无主岗/无职务=哨兵 DUTY_LEVEL_NONE。
     * 与 resolveEffectiveGradeNum 是有意区分的两套语义：本方法只服务行政管理链推导。
     */
    private int currentUserDutyLevel(String userkey, Map<String, Integer> levelCache) {
        HrPosition position = findCurrentMainPosition(userkey);
        return position == null ? DUTY_LEVEL_NONE : dutyLevelOf(position, levelCache);
    }

    /** 岗位的职务级别：无职务=DUTY_LEVEL_NONE；职务未配职等/职务行缺失=DUTY_LEVEL_UNCONFIGURED；配了职等=职等 LEVELNUM */
    private int dutyLevelOf(HrPosition position, Map<String, Integer> levelCache) {
        return dutyLevelOfDuty(position == null ? null : position.getDutyid(), levelCache);
    }

    /**
     * 按职务 ID 解析职务级别（锚点职务可能没有在任者，故独立于岗位提供）。
     * levelCache 为单次业务运行内缓存（调用方持有局部 Map）：同一 dutyid 只打一次 DAO，
     * 全量刷新 N 人时把职务解析从 N×深度 降到职务种数；缓存不进单例字段，跨请求零污染。
     */
    private int dutyLevelOfDuty(String dutyid, Map<String, Integer> levelCache) {
        if (dutyid == null || "NONE".equals(dutyid)) {
            return DUTY_LEVEL_NONE;
        }
        Integer cached = levelCache.get(dutyid);
        if (cached != null) {
            return cached;
        }
        int level;
        HrDuty duty = hrDutyDao.findById(dutyid);
        if (duty == null) {
            level = DUTY_LEVEL_UNCONFIGURED;
        } else {
            String gradeid = duty.getGradeid();
            if (gradeid == null || "NONE".equals(gradeid)) {
                level = DUTY_LEVEL_UNCONFIGURED;
            } else {
                HrJobGrade grade = hrJobGradeDao.findById(gradeid);
                level = (grade == null || grade.getLevelnum() == null)
                        ? DUTY_LEVEL_UNCONFIGURED : grade.getLevelnum();
            }
        }
        levelCache.put(dutyid, level);
        return level;
    }

    /**
     * 结构性防环（回归护栏）：自动推导线只允许指向职务级别严格更高者。
     * 级别沿链严格递增则数学上不可能回到本人，批量重推导遇存量环也不会被旧线阻塞。
     * 正常推导路径的过滤条件（level > userDutyLevel）已保证断言不可达，本方法防的是以后有人
     * 改坏过滤逻辑/DerivedCharge 取值，让同级或低级候选人漏到写入侧——fail-fast 回滚而非落脏数据。
     */
    private void assertHierarchyValid(String userkey, DerivedCharge derived) {
        if (derived.managerLevel <= derived.userLevel) {
            throw new RuntimeException(I18n.msg(
                    "自动汇报线要求上级职务级别严格高于员工，推导结果异常:?→?", userkey, derived.managerkey));
        }
    }

    /** 环体检：对给定员工逐一走上链，返回检出汇报环的人数（环上每人各计一次） */
    int countRings(Collection<String> userkeys) {
        int rings = 0;
        for (String userkey : userkeys) {
            if (UpChainView.REASON_RING.equals(findFirstUpChain(userkey).getReason())) {
                rings++;
            }
        }
        return rings;
    }

    /** 推导结果：上级登录名（NONE=全链落空）+ 双方职务级别（级别随推导带出，防环断言零额外查库） */
    private static class DerivedCharge {
        private final String managerkey;
        private final int userLevel;
        private final int managerLevel;

        DerivedCharge(String managerkey, int userLevel, int managerLevel) {
            this.managerkey = managerkey;
            this.userLevel = userLevel;
            this.managerLevel = managerLevel;
        }

        static DerivedCharge none(int userLevel) {
            return new DerivedCharge("NONE", userLevel, DUTY_LEVEL_NONE);
        }
    }

    /** 候选人：登录名 + 职务级别 */
    private static class Candidate {
        private final String userkey;
        private final int level;

        Candidate(String userkey, int level) {
            this.userkey = userkey;
            this.level = level;
        }
    }

    @Override
    public int resolveEffectiveGradeNum(String userkey) {
        HrPosition position = findCurrentMainPosition(userkey);
        if (position == null) {
            return GRADE_NUM_UNKNOWN;
        }
        //有效职等=职务管理职等优先、岗位专业职等兜底（与候选人推导同口径），未维护落哨兵
        return candidateGradeNum(position);
    }

    /** 员工当前在任主岗的岗位（ISMAIN=1 + STATE=1 + ENDDATE=NONE）；无主岗或岗位行缺失返回 null */
    private HrPosition findCurrentMainPosition(String userkey) {
        List<HrEmpPosition> mains = hrEmpPositionDao.queryData(DataQuery.getInstance()
                        .addRule(new DBRule("USERKEY", userkey, "="))
                        .addRule(new DBRule("ISMAIN", "1", "="))
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("ENDDATE", "NONE", "="))
                        .setCount(false))
                .getData(HrEmpPosition.class);
        if (mains.isEmpty()) {
            return null;
        }
        return hrPositionDao.findById(mains.get(0).getPositionid());
    }

    /**
     * 候选人有效职等（用于汇报对象推导）：
     * 岗位所挂职务若配了管理职等，优先取该职等；否则回退岗位由职级推导出的专业职等。
     */
    private int candidateGradeNum(HrPosition position) {
        String dutyid = position.getDutyid();
        if (dutyid != null && !"NONE".equals(dutyid)) {
            HrDuty duty = hrDutyDao.findById(dutyid);
            if (duty != null && StringUtils.isNotBlank(duty.getGradeid())
                    && !"NONE".equals(duty.getGradeid())) {
                return gradeNum(duty.getGradeid());
            }
        }
        return gradeNum(position.getGradeid());
    }

    /**
     * 职等数值解析（GRADEID 为 NONE 或职等不存在时返回哨兵值）
     */
    private int gradeNum(String gradeid) {
        if (gradeid == null || "NONE".equals(gradeid)) {
            return GRADE_NUM_UNKNOWN;
        }
        HrJobGrade grade = hrJobGradeDao.findById(gradeid);
        return grade == null || grade.getLevelnum() == null ? GRADE_NUM_UNKNOWN : grade.getLevelnum();
    }

    private HrEmpManager insertManager(String userkey, String managerkey, String startdate, String enddate, String reltype, String note) {
        HrEmpManager entity = new HrEmpManager();
        entity.setUserkey(userkey);
        entity.setManagerkey(managerkey);
        entity.setReltype(reltype);
        entity.setStartdate(startdate);
        entity.setEnddate(HrDates.isNone(enddate) ? "NONE" : enddate);
        entity.setNote(note);
        entity.setState("1");
        FarmDbFields.initInsertBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpManagerDao.insert(entity);
        return entity;
    }

    private String appendNote(String oldNote, String append) {
        String result;
        if (StringUtils.isBlank(append)) {
            result = oldNote;
        } else {
            result = StringUtils.isBlank(oldNote) ? append : oldNote + "；" + append;
        }
        // 落库前截断到列宽 512
        return result != null && result.length() > 512 ? result.substring(0, 512) : result;
    }

    @Transactional
    @Override
    public void delEmpManager(String id) {
        HrEmpManager entity = getEmpManagerById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("汇报关系记录不存在:?", id));
        // 护栏：当前有效汇报关系禁止直接删除（删了汇报链断档且无留痕），应先换上级或随任职结束
        if ("1".equals(entity.getState()) && "NONE".equals(entity.getEnddate())) {
            throw new RuntimeException(I18n.msg("当前有效汇报关系禁止删除，请先换上级或结束任职:?", id));
        }
        entity.setState("9");
        FarmDbFields.initUpdateBean(entity, FarmUserContextLoader.getCurrentUser());
        hrEmpManagerDao.update(entity);
    }

    @Transactional
    @Override
    public void purgeAllByUserkey(String userkey) {
        hrEmpManagerDao.deleteAllByUserkey(userkey);
    }

    @Override
    public HrEmpManager getEmpManagerById(String id) {
        return hrEmpManagerDao.findById(id);
    }

    @Override
    public DataResult searchEmpManager(DataQuery query) {
        return hrEmpManagerDao.queryData(query);
    }

    @Override
    public int getNum(DataQuery query) {
        return hrEmpManagerDao.countData(query);
    }
}
