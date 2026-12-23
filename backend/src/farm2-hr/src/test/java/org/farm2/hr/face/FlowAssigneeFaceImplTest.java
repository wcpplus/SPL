package org.farm2.hr.face;

import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.domain.HrEmpManager;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * FlowAssigneeFaceImpl 分支测试（Mockito，无需 DB）：
 * NONE/落空归一为 null、机构父链递归、机构成环保护、岗位命中。
 */
@ExtendWith(MockitoExtension.class)
class FlowAssigneeFaceImplTest {

    @Mock
    private HrEmpManagerServiceInter hrEmpManagerService;
    @Mock
    private HrEmpPositionDao hrEmpPositionDao;
    @Mock
    private LocalOrgServiceInter localOrgService;
    @Mock
    private HrPositionServiceInter hrPositionService;
    @Mock
    private org.farm2.hr.dao.HrDutyDao hrDutyDao;
    @Mock
    private org.farm2.hr.service.HrEmpLifecycleServiceInter hrEmpLifecycleService;
    @InjectMocks
    private FlowAssigneeFaceImpl face;

    private HrPosition position(String id, String orgid) {
        HrPosition p = new HrPosition();
        p.setId(id);
        p.setOrgid(orgid);
        return p;
    }

    private HrEmpManager managerLine(String managerkey) {
        HrEmpManager m = new HrEmpManager();
        m.setManagerkey(managerkey);
        return m;
    }

    @Test
    void directManagerResolvesAndNoneBecomesNull() {
        when(hrEmpManagerService.getCurrentManager("u1")).thenReturn(managerLine("boss"));
        assertEquals("boss", face.getDirectManager("u1"));

        when(hrEmpManagerService.getCurrentManager("u2")).thenReturn(managerLine("NONE"));
        assertNull(face.getDirectManager("u2"));

        when(hrEmpManagerService.getCurrentManager("u3")).thenReturn(null);
        assertNull(face.getDirectManager("u3"));
    }

    @Test
    void dutyUporgReturnsNullOnBadDutyOrNoMainOrg() {
        assertNull(face.getDutyUporg("u1", null));
        assertNull(face.getDutyUporg("u1", "NONE"));

        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn(null);
        assertNull(face.getDutyUporg("u1", "duty1"));
    }

    @Test
    void dutyUporgFindsHolderInStartingOrg() {
        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn("org1");
        when(hrEmpPositionDao.findDutyHolderInOrg("org1", "duty1", "u1"))
                .thenReturn("holder");
        assertEquals("holder", face.getDutyUporg("u1", "duty1"));
    }

    @Test
    void dutyUporgWalksUpParentChain() {
        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn("org1");
        //org1 无任职者 → 父机构 org2 命中
        when(hrEmpPositionDao.findDutyHolderInOrg("org1", "duty1", "u1")).thenReturn(null);
        LocalOrg org1 = new LocalOrg();
        org1.setParentid("org2");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org1);
        when(hrEmpPositionDao.findDutyHolderInOrg("org2", "duty1", "u1"))
                .thenReturn("boss");
        assertEquals("boss", face.getDutyUporg("u1", "duty1"));
    }

    @Test
    void dutyUporgReturnsNullAtTopOrgAndToleratesMissingOrgRow() {
        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn("org1");
        when(hrEmpPositionDao.findDutyHolderInOrg("org1", "duty1", "u1")).thenReturn(null);
        //org 行缺失 → 链终止
        when(localOrgService.getLocalOrgById("org1")).thenReturn(null);
        assertNull(face.getDutyUporg("u1", "duty1"));

        //父为 NONE → 到顶
        LocalOrg org = new LocalOrg();
        org.setParentid("NONE");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org);
        assertNull(face.getDutyUporg("u1", "duty1"));
    }

    @Test
    void dutyUporgIsProtectedAgainstOrgCycle() {
        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn("org1");
        when(hrEmpPositionDao.findDutyHolderInOrg(any(), eq("duty1"), eq("u1"))).thenReturn(null);
        //org1→org2→org1 异常成环
        LocalOrg org1 = new LocalOrg();
        org1.setParentid("org2");
        LocalOrg org2 = new LocalOrg();
        org2.setParentid("org1");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org1, org2);
        assertNull(face.getDutyUporg("u1", "duty1"));
    }

    @Test
    void managerByPositionResolvesHolderThenManager() {
        //岗位编码 → 岗位 → 当前在任者 emp1 → emp1 的直属上级
        when(hrPositionService.getByCode("POS_CODE")).thenReturn(position("pos1", "org1"));
        when(hrEmpPositionDao.findCurrentHolder("pos1")).thenReturn("emp1");
        when(hrEmpManagerService.getCurrentManager("emp1")).thenReturn(managerLine("emp1_boss"));
        assertEquals("emp1_boss", face.getManagerByPosition("POS_CODE"));

        //岗位不存在 → null
        when(hrPositionService.getByCode("GHOST")).thenReturn(null);
        assertNull(face.getManagerByPosition("GHOST"));
        //岗位在任者为空且机构推导也落空 → null
        when(hrPositionService.getByCode("EMPTY")).thenReturn(position("pos2", "org1"));
        when(hrEmpPositionDao.findCurrentHolder("pos2")).thenReturn(null);
        when(hrEmpManagerService.deriveChargeOfOrg("org1", null)).thenReturn("NONE");
        assertNull(face.getManagerByPosition("EMPTY"));
    }

    @Test
    void managerByPositionVacantFallsBackToOrgCharge() {
        //空挂岗位（调岗审批常见）：按岗位所在机构推导负责人，锚点=岗位职务（职务级别口径）
        HrPosition vacant = position("posV", "org1");
        vacant.setDutyid("duty5");
        when(hrPositionService.getByCode("VAC")).thenReturn(vacant);
        when(hrEmpPositionDao.findCurrentHolder("posV")).thenReturn(null);
        when(hrEmpManagerService.deriveChargeOfOrg("org1", "duty5")).thenReturn("boss");
        assertEquals("boss", face.getManagerByPosition("VAC"));

        //机构推导落空（NONE）→ null
        when(hrEmpManagerService.deriveChargeOfOrg("org1", "duty5")).thenReturn("NONE");
        assertNull(face.getManagerByPosition("VAC"));

        //岗位无所属机构 → 无法定位起点 → null
        when(hrPositionService.getByCode("NOORG")).thenReturn(position("posN", "NONE"));
        when(hrEmpPositionDao.findCurrentHolder("posN")).thenReturn(null);
        assertNull(face.getManagerByPosition("NOORG"));
    }

    @Test
    void positionNameByCodeReturnsNameOrNull() {
        //岗位编码 → 岗位名称；编码不存在 → null
        HrPosition p = position("pos1", "org1");
        p.setName("后端组长");
        when(hrPositionService.getByCode("POS_LEAD")).thenReturn(p);
        assertEquals("后端组长", face.getPositionNameByCode("POS_LEAD"));

        when(hrPositionService.getByCode("GHOST")).thenReturn(null);
        assertNull(face.getPositionNameByCode("GHOST"));
    }

    @Test
    void dutyUporgByPositionFindsHolderFromPositionOrg() {
        //岗位编码 → 岗位(org1) → org1 内目标职务在任者（排除人为 null）
        when(hrPositionService.getByCode("POS_CODE")).thenReturn(position("pos1", "org1"));
        when(hrEmpPositionDao.findDutyHolderInOrg("org1", "duty1", null))
                .thenReturn("holder");
        assertEquals("holder", face.getDutyUporgByPosition("POS_CODE", "duty1"));

        //职务空 → null
        assertNull(face.getDutyUporgByPosition("POS_CODE", null));
        //岗位不存在 → null
        when(hrPositionService.getByCode("GHOST")).thenReturn(null);
        assertNull(face.getDutyUporgByPosition("GHOST", "duty1"));
        //岗位所属机构为 NONE → 无法定位起点
        when(hrPositionService.getByCode("NOORG")).thenReturn(position("pos3", "NONE"));
        assertNull(face.getDutyUporgByPosition("NOORG", "duty1"));
    }

    @Test
    void positionHoldersSanitizesAndDelegates() {
        //null/空集合 → 空列表，不触达 DAO
        assertEquals(List.of(), face.getPositionHolders(null));
        assertEquals(List.of(), face.getPositionHolders(List.of()));

        //空白/NONE 被清洗后才喂 DAO；返回值原样透传
        when(hrEmpPositionDao.findHoldersByPositionIds(Set.of("p1", "p2")))
                .thenReturn(List.of("h1", "h2"));
        assertEquals(List.of("h1", "h2"),
                face.getPositionHolders(List.of("p1", " ", "NONE", "p2")));

        //清洗后为空（全是占位值）→ 空列表，不触达 DAO
        assertEquals(List.of(), face.getPositionHolders(List.of("NONE", " ")));
    }

    @Test
    void userHoldsPositionReflectsCurrentEmployment() {
        when(hrEmpPositionDao.queryData(any()))
                .thenReturn(new DataResult(List.of(Map.of("USERKEY", "u1")), 1));
        assertTrue(face.userHoldsPosition("u1", "pos1"));

        when(hrEmpPositionDao.queryData(any()))
                .thenReturn(new DataResult(List.of(), 0));
        assertFalse(face.userHoldsPosition("u1", "pos2"));
    }

    //-------------------------------------------------------------------
    //推导路径解说（trace：台账事实 / 机构链重演）

    @Test
    void directManagerTraceTellsLedgerFacts() {
        //手工线：类型+去向+生效日+备注（不重演推导——过程未持久化，只能讲台账事实）
        HrEmpManager manual = new HrEmpManager();
        manual.setManagerkey("admin");
        manual.setReltype("2");
        manual.setStartdate("20260930");
        manual.setNote("M4.2联调设置上级");
        when(hrEmpManagerService.getCurrentManager("sysadmin")).thenReturn(manual);
        String manualTrace = face.getDirectManagerTrace("sysadmin");
        assertTrue(manualTrace.contains("汇报线[手工指定]"));
        assertTrue(manualTrace.contains("sysadmin→admin"));
        assertTrue(manualTrace.contains("20260930"));
        assertTrue(manualTrace.contains("M4.2联调设置上级"));

        //自动线：只标类型与生效日（无备注）
        HrEmpManager auto = new HrEmpManager();
        auto.setManagerkey("boss");
        auto.setReltype("1");
        auto.setStartdate("20260101");
        when(hrEmpManagerService.getCurrentManager("u1")).thenReturn(auto);
        assertTrue(face.getDirectManagerTrace("u1").contains("汇报线[自动推导]"));

        //无有效线（NONE 上级 / 无任何台账记录均算）
        when(hrEmpManagerService.getCurrentManager("u2")).thenReturn(managerLine("NONE"));
        assertTrue(face.getDirectManagerTrace("u2").contains("无有效汇报线"));
        when(hrEmpManagerService.getCurrentManager("u3")).thenReturn(null);
        assertTrue(face.getDirectManagerTrace("u3").contains("无有效汇报线"));
    }

    @Test
    void dutyUporgTraceReplaysOrgChainStepByStep() {
        //org1 未命中 → 父 org2 命中：逐步记录（机构名+职务名+结果）
        when(hrEmpPositionDao.findMainOrgid("u1")).thenReturn("org1");
        when(hrEmpPositionDao.findDutyHolderInOrg("org1", "duty1", "u1")).thenReturn(null);
        when(hrEmpPositionDao.findDutyHolderInOrg("org2", "duty1", "u1")).thenReturn("ceo");
        LocalOrg org1 = new LocalOrg();
        org1.setParentid("org2");
        org1.setName("研发部");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org1);
        LocalOrg org2 = new LocalOrg();
        org2.setParentid("NONE");
        org2.setName("公司");
        when(localOrgService.getLocalOrgById("org2")).thenReturn(org2);
        org.farm2.hr.domain.HrDuty duty = new org.farm2.hr.domain.HrDuty();
        duty.setName("总监");
        when(hrDutyDao.findById("duty1")).thenReturn(duty);

        String trace = face.getDutyUporgTrace("u1", "duty1");

        assertTrue(trace.contains("机构链重演"));
        assertTrue(trace.contains("研发部（职务[总监]未命中）"));
        assertTrue(trace.contains("公司（命中 职务[总监]=ceo）"));

        //无主岗：如实说明无法定位起点
        when(hrEmpPositionDao.findMainOrgid("u9")).thenReturn(null);
        assertTrue(face.getDutyUporgTrace("u9", "duty1").contains("无当前主岗"));
    }

    @Test
    void empStatusFollowsLifecycleEventFirst() {
        //有生命周期事件：直接用事件推导码，不再看主岗
        when(hrEmpLifecycleService.getCurrentStatusCode("u1")).thenReturn("3");
        assertEquals("3", face.getEmpStatus("u1"));
        verifyNoInteractions(hrEmpPositionDao);
    }

    @Test
    void empStatusInfersRegularFromMainPosition() {
        //无事件但有当前主岗 → 正式(推定)=2
        when(hrEmpLifecycleService.getCurrentStatusCode("u2")).thenReturn(null);
        when(hrEmpPositionDao.findMainOrgid("u2")).thenReturn("org1");
        assertEquals("2", face.getEmpStatus("u2"));
    }

    @Test
    void empStatusReturnsNotOnboardWhenNoRecord() {
        //无事件无主岗（含管理员等无档案账号）→ 未入职=0；NONE 占位同样按无主岗处理
        when(hrEmpLifecycleService.getCurrentStatusCode("u3")).thenReturn(null);
        when(hrEmpPositionDao.findMainOrgid("u3")).thenReturn(null);
        assertEquals("0", face.getEmpStatus("u3"));

        when(hrEmpLifecycleService.getCurrentStatusCode("u4")).thenReturn(null);
        when(hrEmpPositionDao.findMainOrgid("u4")).thenReturn("NONE");
        assertEquals("0", face.getEmpStatus("u4"));
    }
}
