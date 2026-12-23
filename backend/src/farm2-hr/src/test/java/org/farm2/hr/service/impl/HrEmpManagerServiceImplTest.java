package org.farm2.hr.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpManagerDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrJobGradeDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrDuty;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrJobGrade;
import org.farm2.hr.domain.HrPosition;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HrEmpManagerServiceImpl 汇报关系推导（职务级别版）：
 * 同职务级别互不指认、严格更高才合格、机构就近上溯、自动线结构性防环。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpManagerServiceImplTest {

    @Mock private HrEmpManagerDao hrEmpManagerDao;
    @Mock private HrEmpPositionDao hrEmpPositionDao;
    @Mock private HrPositionDao hrPositionDao;
    @Mock private HrJobGradeDao hrJobGradeDao;
    @Mock private HrDutyDao hrDutyDao;
    @Mock private LocalOrgServiceInter localOrgServiceImpl;
    @Mock private LocalUserServiceInter localUserServiceImpl;
    @InjectMocks private HrEmpManagerServiceImpl service;

    private FarmUserContext user;

    @BeforeEach
    void setUp() {
        user = new FarmUserContext();
        user.setLoginname("u1");
        user.setName("张三");
        FarmUserContextLoader.put(user);
    }

    @AfterEach
    void clear() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    private DataResult rows(Map<String, Object>... maps) {
        return new DataResult(List.of(maps), maps.length);
    }

    private HrPosition position(String dutyid, String gradeid) {
        HrPosition p = new HrPosition();
        p.setDutyid(dutyid);
        p.setGradeid(gradeid);
        return p;
    }

    private HrDuty duty(String gradeid) {
        HrDuty d = new HrDuty();
        d.setGradeid(gradeid);
        return d;
    }

    private HrJobGrade grade(int levelnum) {
        HrJobGrade g = new HrJobGrade();
        g.setLevelnum(levelnum);
        g.setState("1");
        return g;
    }

    private LocalOrg org(String id, String treecode, String parentid) {
        LocalOrg o = new LocalOrg();
        o.setId(id);
        o.setTreecode(treecode);
        o.setParentid(parentid);
        return o;
    }

    private Map<String, Object> post(String userkey, String positionid, String orgid, String ctime) {
        return Map.of("USERKEY", userkey, "POSITIONID", positionid, "ORGID", orgid, "CTIME", ctime);
    }

    private HrEmpManager line(String userkey, String managerkey, String reltype, String startdate) {
        HrEmpManager m = new HrEmpManager();
        m.setUserkey(userkey);
        m.setManagerkey(managerkey);
        m.setReltype(reltype);
        m.setState("1");
        m.setStartdate(startdate);
        m.setEnddate("NONE");
        return m;
    }

    // ============================== 职务级别推导：同级排除 + 上溯 ==============================

    @Test
    void sameDutyLevelSkipsPeerAndWalksUpToHigherDuty() {
        //复刻郭靖/张虎成：u1 与同机构 u2 同为经理（级别3），同级互不指认；上溯父机构 u3 董事长（级别5）
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                //①currentUserDutyLevel 本人主岗 ②org1 子树在任主岗 ③org2 子树在任主岗
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002")),
                rows(post("u3", "pos3", "org2", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyMgr", "g3"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyMgr", "g3"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyChair", "g5"));
        when(hrDutyDao.findById("dutyMgr")).thenReturn(duty("g3"));
        when(hrDutyDao.findById("dutyChair")).thenReturn(duty("g5"));
        when(hrJobGradeDao.findById("g3")).thenReturn(grade(3));
        when(hrJobGradeDao.findById("g5")).thenReturn(grade(5));
        LocalOrg org1 = org("org1", "T001", "org2");
        LocalOrg org2 = org("org2", "T002", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgById("org2")).thenReturn(org2);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1), List.of(org2, org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u3", saved.getManagerkey());
        assertEquals("1", saved.getReltype());
    }

    @Test
    void siblingSubtreeCandidateFoundWhenParentBodyEmpty() {
        //本机构无候选、父机构本体无人，父的兄弟子机构里有合格管理者 → 能命中（管理者可挂在兄弟部门）
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "orgChild1", "20260101000001")),
                rows(post("u1", "pos1", "orgChild1", "20260101000001")),
                rows(post("u2", "pos2", "orgChild2", "20260101000002")));
        //u1 无职务（最低哨兵 DUTY_LEVEL_NONE=-2），不产生 duty/grade 查询
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyLead", "g2"));
        when(hrDutyDao.findById("dutyLead")).thenReturn(duty("g2"));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        LocalOrg child1 = org("orgChild1", "PC1", "orgParent");
        LocalOrg parent = org("orgParent", "P", "NONE");
        LocalOrg child2 = org("orgChild2", "PC2", "orgParent");
        when(localOrgServiceImpl.getLocalOrgById("orgChild1")).thenReturn(child1);
        when(localOrgServiceImpl.getLocalOrgById("orgParent")).thenReturn(parent);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(
                List.of(child1), List.of(parent, child1, child2));

        HrEmpManager saved = service.ensureDefaultManager("u1", "orgChild1", "20260101", null);

        assertEquals("u2", saved.getManagerkey());
    }

    @Test
    void parentBodyWinsOverSiblingSubtreeByOrgProximity() {
        //父本体 u3（级别5）与兄弟子机构 u2（级别2）同时合格 → 机构就近优先，选父本体的 u3 而非级别更低的 u2
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "orgChild1", "20260101000001")),
                rows(post("u1", "pos1", "orgChild1", "20260101000001")),
                rows(post("u3", "pos3", "orgParent", "20260101000002"),
                     post("u2", "pos2", "orgChild2", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyChair", "g5"));
        when(hrDutyDao.findById("dutyChair")).thenReturn(duty("g5"));
        when(hrJobGradeDao.findById("g5")).thenReturn(grade(5));
        //u2 是合格候选（级别2），但父本体第一层即命中 u3，按机构就近优先不会评估到他——lenient 表达"他本合格，只是输在距离"
        org.mockito.Mockito.lenient().when(hrPositionDao.findById("pos2")).thenReturn(position("dutyLead", "g2"));
        org.mockito.Mockito.lenient().when(hrDutyDao.findById("dutyLead")).thenReturn(duty("g2"));
        org.mockito.Mockito.lenient().when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        LocalOrg child1 = org("orgChild1", "PC1", "orgParent");
        LocalOrg parent = org("orgParent", "P", "NONE");
        LocalOrg child2 = org("orgChild2", "PC2", "orgParent");
        when(localOrgServiceImpl.getLocalOrgById("orgChild1")).thenReturn(child1);
        when(localOrgServiceImpl.getLocalOrgById("orgParent")).thenReturn(parent);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(
                List.of(child1), List.of(parent, child1, child2));

        HrEmpManager saved = service.ensureDefaultManager("u1", "orgChild1", "20260101", null);

        assertEquals("u3", saved.getManagerkey());
    }

    @Test
    void sameOrLowerDutyOnlyAcrossWholeChainReturnsNone() {
        //本机构只有同级（3）、父机构只有更低级（2）→ 全链无严格更高者，落空 NONE
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002")),
                rows(post("u3", "pos3", "org2", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyMgr", "g3"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyMgr", "g3"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyLead", "g2"));
        when(hrDutyDao.findById("dutyMgr")).thenReturn(duty("g3"));
        when(hrDutyDao.findById("dutyLead")).thenReturn(duty("g2"));
        when(hrJobGradeDao.findById("g3")).thenReturn(grade(3));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        LocalOrg org1 = org("org1", "T001", "org2");
        LocalOrg org2 = org("org2", "T002", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgById("org2")).thenReturn(org2);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1), List.of(org2, org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("NONE", saved.getManagerkey());
    }

    @Test
    void dutylessEmployeeLedByDutyHolderAndDutylessPeersSkipped() {
        //u1 无职务（哨兵-2）：同机构另一个无职务者 u2 同级排除，挂主管职务的 u3（级别2）命中
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002"),
                     post("u3", "pos3", "org1", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyLead", "g2"));
        when(hrDutyDao.findById("dutyLead")).thenReturn(duty("g2"));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u3", saved.getManagerkey());
    }

    @Test
    void unconfiguredDutyCanLeadDutylessEmployee() {
        //职务未配职等 → 保守哨兵-1：能领导无职务员工（-1 > -2），且不占真实职等取值域
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyX", "g9"));
        when(hrDutyDao.findById("dutyX")).thenReturn(duty("NONE"));
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u2", saved.getManagerkey());
    }

    @Test
    void unconfiguredDutyCannotLeadHigherConfiguredDuty() {
        //u1 职务级别2，u2 的职务未配职等（保守哨兵-1）→ -1 不严格大于 2，排除，全链落空
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyLead", "g2"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyX", "g9"));
        when(hrDutyDao.findById("dutyLead")).thenReturn(duty("g2"));
        when(hrDutyDao.findById("dutyX")).thenReturn(duty("NONE"));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("NONE", saved.getManagerkey());
    }

    @Test
    void dutyLevelResolvedOncePerDutyWithinSingleRun() {
        //同机构两个候选人挂同一职务 dutyA：运行内缓存下 duty/grade 各只解析一次，u2 建档最早胜出
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002"),
                     post("u3", "pos3", "org1", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyA", "g2"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyA", "g2"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("g2"));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org("org1", "T001", "NONE"));
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org("org1", "T001", "NONE")));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u2", saved.getManagerkey());
        verify(hrDutyDao, org.mockito.Mockito.times(1)).findById("dutyA");
        verify(hrJobGradeDao, org.mockito.Mockito.times(1)).findById("g2");
    }

    // ============================== 公共锚点版 deriveChargeOfOrg ==============================

    @Test
    void deriveChargeOfOrgAnchorsOnDutyAndPicksNearestHigher() {
        //锚点职务 dutyAnchor=级别2；同机构候选级别3/5，取严格更高的最低者=3（u2）
        when(hrDutyDao.findById("dutyAnchor")).thenReturn(duty("g2"));
        when(hrJobGradeDao.findById("g2")).thenReturn(grade(2));
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u2", "pos2", "org1", "20260101000002"),
                     post("u3", "pos3", "org1", "20260101000003")));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyA", "g3"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyB", "g5"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("g3"));
        when(hrDutyDao.findById("dutyB")).thenReturn(duty("g5"));
        when(hrJobGradeDao.findById("g3")).thenReturn(grade(3));
        when(hrJobGradeDao.findById("g5")).thenReturn(grade(5));
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1));

        assertEquals("u2", service.deriveChargeOfOrg("org1", "dutyAnchor"));
    }

    @Test
    void deriveChargeOfOrgReturnsNoneAtTop() {
        //子树无机构候选、父为 NONE → 全链落空 "NONE"
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of());

        assertEquals("NONE", service.deriveChargeOfOrg("org1", "dutyAnchor"));
    }

    // ============================== 全量重推导：计数 + 环体检 ==============================

    @Test
    void rederiveScopeAdjustsCreatesSkipsManualAndReportsRings() {
        //三员工：u1 手工线跳过 / u2 自动线 old→cand 调整 / u3 无线补建 cand；体检无环 rings=0
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                //①范围主岗 ②u2 本人主岗 ③org1 子树候选 ④u3 本人主岗 ⑤org1 子树候选
                rows(post("u1", "p9", "org1", "20260101000001"),
                     post("u2", "p9", "org1", "20260101000002"),
                     post("u3", "p9", "org1", "20260101000003")),
                rows(post("u2", "p9", "org1", "20260101000002")),
                rows(post("cand", "posC", "org1", "20260101000009")),
                rows(post("u3", "p9", "org1", "20260101000003")),
                rows(post("cand", "posC", "org1", "20260101000009")));
        //u2/u3 的 p9 无职务（哨兵-2）；候选 cand 职务未配职等→保守哨兵-1，-1>-2 合格
        when(hrPositionDao.findById("p9")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("posC")).thenReturn(position("dutyA", "g2"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("NONE"));
        LocalOrg org1 = org("org1", "T001", "NONE");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1), List.of(org1));
        //汇报线：①u1 手工 ②u2 自动旧线 ③u3 无；体检 findFirstUpChain 再取 6 段（三人各沿链 2 跳后断裂）
        HrEmpManager manual = line("u1", "m9", "2", "20260101");
        HrEmpManager auto = line("u2", "old", "1", "20260101");
        HrEmpManager toCand = line("u2", "cand", "1", "20260101");
        when(hrEmpManagerDao.queryData(any())).thenReturn(
                rows(toMap(manual)), rows(toMap(auto)), rows(),
                rows(toMap(manual)), rows(),
                rows(toMap(toCand)), rows(),
                rows(toMap(toCand)), rows());

        Map<String, Integer> stats = service.rederiveScope(null);

        assertEquals(3, stats.get("total"));
        assertEquals(1, stats.get("skippedManual"));
        assertEquals(1, stats.get("adjusted"));
        assertEquals(1, stats.get("created"));
        assertEquals(0, stats.get("unchanged"));
        assertEquals(0, stats.get("rings"));
    }

    @Test
    void rederiveAutoLinesCascadesDownToChildOrgFallenLine() {
        //父机构到任触发级联：子机构 wolf 的落空线（NONE）沿树上溯，父机构本体 sysadmin 合格→补建
        LocalOrg orgParent = org("orgParent", "T001", "NONE");
        LocalOrg orgChild = org("orgChild", "T001C", "orgParent");
        when(localOrgServiceImpl.getLocalOrgById("orgParent")).thenReturn(orgParent);
        when(localOrgServiceImpl.getLocalOrgById("orgChild")).thenReturn(orgChild);
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                //①子树范围主岗 ②wolf 本人主岗 ③orgChild 子树（空）④orgParent 子树 sysadmin
                rows(post("wolf", "posW", "orgChild", "20260101000001")),
                rows(post("wolf", "posW", "orgChild", "20260101000001")),
                rows(),
                rows(post("sysadmin", "posS", "orgParent", "20260101000002")));
        //wolf 无职务（哨兵-2）；sysadmin 职务未配职等=保守哨兵-1，-1>-2 合格
        when(hrPositionDao.findById("posW")).thenReturn(position("NONE", "g3"));
        when(hrPositionDao.findById("posS")).thenReturn(position("dutyA", "g5"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("NONE"));
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(
                List.of(orgChild), List.of(orgParent, orgChild));
        HrEmpManager fallen = line("wolf", "NONE", "1", "20260101");
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows(toMap(fallen)));

        service.rederiveAutoLines("orgParent", "20260105");

        //旧落空线结束于生效日前一天；新线指向父机构负责人 sysadmin
        org.mockito.ArgumentCaptor<HrEmpManager> uc =
                org.mockito.ArgumentCaptor.forClass(HrEmpManager.class);
        verify(hrEmpManagerDao).update(uc.capture());
        assertEquals("20260104", uc.getValue().getEnddate());
        org.mockito.ArgumentCaptor<HrEmpManager> ic =
                org.mockito.ArgumentCaptor.forClass(HrEmpManager.class);
        verify(hrEmpManagerDao).insert(ic.capture());
        assertEquals("wolf", ic.getValue().getUserkey());
        assertEquals("sysadmin", ic.getValue().getManagerkey());
        assertEquals("20260105", ic.getValue().getStartdate());
        assertEquals("1", ic.getValue().getReltype());
    }

    @Test
    void countRingsDetectsRingAndTreatsNoneLineAsClean() {
        //u1→u2、u2→u1 互指：两人走上链都回到见过的节点 → 2 处环；u3 上级 NONE → 干净
        HrEmpManager u1toU2 = line("u1", "u2", "1", "20260101");
        HrEmpManager u2toU1 = line("u2", "u1", "1", "20260101");
        HrEmpManager u3None = line("u3", "NONE", "1", "20260101");
        when(hrEmpManagerDao.queryData(any())).thenReturn(
                rows(toMap(u1toU2)), rows(toMap(u2toU1)),
                rows(toMap(u2toU1)), rows(toMap(u1toU2)),
                rows(toMap(u3None)));

        assertEquals(2, service.countRings(List.of("u1", "u2")));
        assertEquals(0, service.countRings(List.of("u3")));
    }

    // ============================== 脏数据与防御分支（交叉审查 N3 补测） ==============================

    @Test
    void missingOrgRowBreaksWalkAndReturnsNone() {
        //机构行被删：getLocalOrgById 返回 null，推导立即终止，不抛异常、落空 NONE
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "orgGhost", "20260101000001")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(localOrgServiceImpl.getLocalOrgById("orgGhost")).thenReturn(null);

        HrEmpManager saved = service.ensureDefaultManager("u1", "orgGhost", "20260101", null);

        assertEquals("NONE", saved.getManagerkey());
    }

    @Test
    void blankTreecodeSkipsAncestorAndReturnsNoneAtTop() {
        //treecode 空白无法做子树前缀查询：本圈跳过，父为 NONE 则到顶落空
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org("org1", "", "NONE"));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("NONE", saved.getManagerkey());
    }

    @Test
    void deletedDutyRowFallsToUnconfiguredSentinelAndCanLeadDutyless() {
        //u1 无职务（哨兵-2）；u2 的职务行被物理删 → 保守哨兵-1，-1 > -2 仍可领导无职务员工
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyGone", "g9"));
        when(hrDutyDao.findById("dutyGone")).thenReturn(null);
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org("org1", "T001", "NONE"));
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org("org1", "T001", "NONE")));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u2", saved.getManagerkey());
    }

    @Test
    void missingGradeRowOrNullLevelnumFallsToUnconfiguredSentinel() {
        //职等行被删/LEVELNUM 为空：两候选都落保守哨兵-1，u1 无职务（-2）→ 取建档最早的 u2
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001"),
                     post("u2", "pos2", "org1", "20260101000002"),
                     post("u3", "pos3", "org1", "20260101000003")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("pos2")).thenReturn(position("dutyA", "g9"));
        when(hrPositionDao.findById("pos3")).thenReturn(position("dutyB", "g9"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("gradeGone"));
        when(hrDutyDao.findById("dutyB")).thenReturn(duty("gradeNull"));
        when(hrJobGradeDao.findById("gradeGone")).thenReturn(null);
        HrJobGrade nullLevel = grade(0);
        nullLevel.setLevelnum(null);
        when(hrJobGradeDao.findById("gradeNull")).thenReturn(nullLevel);
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org("org1", "T001", "NONE"));
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org("org1", "T001", "NONE")));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("u2", saved.getManagerkey());
    }

    @Test
    void orgParentCycleTerminatesWithoutInfiniteLoop() {
        //异常机构树 org1→org2→org1：visitedOrgs 拦截重回节点，不死循环，全链落空 NONE
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001")),
                rows(post("u1", "pos1", "org1", "20260101000001")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyMgr", "g3"));
        when(hrDutyDao.findById("dutyMgr")).thenReturn(duty("g3"));
        when(hrJobGradeDao.findById("g3")).thenReturn(grade(3));
        LocalOrg org1 = org("org1", "T1", "org2");
        LocalOrg org2 = org("org2", "T2", "org1");
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgById("org2")).thenReturn(org2);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1), List.of(org2, org1));

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", null);

        assertEquals("NONE", saved.getManagerkey());
    }

    @Test
    void rederiveLinesPointingToLeavingManagerRepointsAutoLine() {
        //负责人 m9 离开：指向他的自动线 u2→m9 按新口径重推导，org1 子树候选 cand 合格 → 调整到 cand
        LocalOrg org1 = org("org1", "T001", "NONE");
        HrEmpManager oldLine = line("u2", "m9", "1", "20260101");
        //①入口查指向 m9 的自动线 ②replaceAutoLine 内 getCurrentManager(u2)
        when(hrEmpManagerDao.queryData(any())).thenReturn(
                rows(toMap(oldLine)), rows(toMap(oldLine)));
        //①u2 当前主岗 ②currentUserDutyLevel 主岗 ③org1 子树候选
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(post("u2", "p9", "org1", "20260101000002")),
                rows(post("u2", "p9", "org1", "20260101000002")),
                rows(post("cand", "posC", "org1", "20260101000009")));
        when(hrPositionDao.findById("p9")).thenReturn(position("NONE", "g1"));
        when(hrPositionDao.findById("posC")).thenReturn(position("dutyA", "g2"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("NONE"));
        when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(org1);
        when(localOrgServiceImpl.getLocalOrgs(any())).thenReturn(List.of(org1));

        service.rederiveLinesPointingTo("m9", "20260105");

        org.mockito.ArgumentCaptor<HrEmpManager> ic =
                org.mockito.ArgumentCaptor.forClass(HrEmpManager.class);
        verify(hrEmpManagerDao).insert(ic.capture());
        assertEquals("u2", ic.getValue().getUserkey());
        assertEquals("cand", ic.getValue().getManagerkey());
    }

    @Test
    void ensureDefaultManagerWithExplicitManagerSkipsDerivation() {
        //定岗显式带 managerkey：不触发任何推导查询，原样落线（人工指定语义，不做职务级别断言）
        when(hrEmpManagerDao.queryData(any())).thenReturn(rows());

        HrEmpManager saved = service.ensureDefaultManager("u1", "org1", "20260101", "boss");

        assertEquals("boss", saved.getManagerkey());
        assertEquals("1", saved.getReltype());
        verify(hrEmpPositionDao, never()).queryData(any());
    }

    // ============================== resolveEffectiveGradeNum（智能体数据权限 M2，语义不动） ==============================

    @Test
    void resolveEffectiveGradeNumPrefersDutyGrade() {
        //主岗挂职务且职务配了管理职等 → 取职务职等（职务优先，而非岗位专业职等 2）
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(Map.of("USERKEY", "u1", "POSITIONID", "pos1")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyA", "grade2"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("grade5"));
        when(hrJobGradeDao.findById("grade5")).thenReturn(grade(5));

        assertEquals(5, service.resolveEffectiveGradeNum("u1"));
    }

    @Test
    void resolveEffectiveGradeNumFallsBackToPositionGrade() {
        //职务未配职等（NONE）→ 回退岗位专业职等
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(Map.of("USERKEY", "u1", "POSITIONID", "pos1")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("dutyA", "grade2"));
        when(hrDutyDao.findById("dutyA")).thenReturn(duty("NONE"));
        when(hrJobGradeDao.findById("grade2")).thenReturn(grade(2));

        assertEquals(2, service.resolveEffectiveGradeNum("u1"));
    }

    @Test
    void resolveEffectiveGradeNumNoMainPositionIsSentinel() {
        //无当前主岗 → 哨兵（比任何真实职等大，权限侧 fail-closed 不可见/视为无职务）
        when(hrEmpPositionDao.queryData(any())).thenReturn(rows());

        assertEquals(Integer.MAX_VALUE - 1, service.resolveEffectiveGradeNum("u1"));
    }

    @Test
    void resolveEffectiveGradeNumUnmaintainedGradeIsSentinel() {
        //岗位职等未维护（gradeid=NONE）→ 哨兵
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(Map.of("USERKEY", "u1", "POSITIONID", "pos1")));
        when(hrPositionDao.findById("pos1")).thenReturn(position("NONE", "NONE"));
        assertEquals(Integer.MAX_VALUE - 1, service.resolveEffectiveGradeNum("u1"));
    }

    /** HrEmpManager → 行 Map（queryData 桩用） */
    private Map<String, Object> toMap(HrEmpManager m) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("USERKEY", m.getUserkey());
        row.put("MANAGERKEY", m.getManagerkey());
        row.put("RELTYPE", m.getReltype());
        row.put("STARTDATE", m.getStartdate());
        row.put("ENDDATE", m.getEnddate() == null ? "NONE" : m.getEnddate());
        row.put("STATE", m.getState());
        return row;
    }
}
