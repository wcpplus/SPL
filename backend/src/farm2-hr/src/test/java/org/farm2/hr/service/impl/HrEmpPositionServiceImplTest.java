package org.farm2.hr.service.impl;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.F2EventBuilder;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.hr.dao.HrDutyDao;
import org.farm2.hr.dao.HrEmpLifecycleDao;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrJobLevelDao;
import org.farm2.hr.dao.HrJobSeriesDao;
import org.farm2.hr.dao.HrPositionDao;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.service.HrEmpManagerServiceInter;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * HrEmpPositionServiceImpl.transfer 生效日规则：
 * 倒签禁止 / 同日调岗=纠错语义作废旧记录 / 正常调岗填结束日；
 * v0.18.0 增：成功发 USER.TRANSFER 事件、校验失败不发。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpPositionServiceImplTest {

    @Mock private HrEmpPositionDao hrEmpPositionDao;
    @Mock private HrPositionDao hrPositionDao;
    @Mock private HrEmpManagerServiceInter hrEmpManagerServiceImpl;
    @Mock private HrPositionRoleServiceInter hrPositionRoleServiceImpl;
    @Mock private org.farm2.auth.service.RoleServiceInter roleServiceImpl;
    @Mock private org.farm2.auth.service.UserRoleServiceInter userRoleServiceImpl;
    @Mock private LocalUserServiceInter localUserServiceImpl;
    @Mock private HrJobSeriesDao hrJobSeriesDao;
    @Mock private HrJobLevelDao hrJobLevelDao;
    @Mock private HrDutyDao hrDutyDao;
    @Mock private HrEmpLifecycleDao hrEmpLifecycleDao;
    @Mock private LocalOrgServiceInter localOrgServiceImpl;
    @InjectMocks private HrEmpPositionServiceImpl service;

    @BeforeEach
    void setUp() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("admin");
        user.setName("管理员");
        FarmUserContextLoader.put(user);

        //公共桩 lenient（倒签用例在校验处即返回，走不到部分桩）：目标岗位/机构/员工均有效；无生命周期事件；岗位无默认角色
        HrPosition position = new HrPosition();
        position.setId("pos2");
        position.setName("目标岗位");
        position.setOrgid("org1");
        position.setState("1");
        org.mockito.Mockito.lenient().when(hrPositionDao.findById("pos2")).thenReturn(position);
        LocalOrg orgRow = new LocalOrg();
        orgRow.setState("1");
        org.mockito.Mockito.lenient().when(localOrgServiceImpl.getLocalOrgById("org1")).thenReturn(orgRow);
        org.mockito.Mockito.lenient().when(localUserServiceImpl.getLocalUserByLoginName("u1"))
                .thenReturn(new LocalUser());
        org.mockito.Mockito.lenient().when(hrEmpLifecycleDao.queryData(any()))
                .thenReturn(new DataResult(List.of(), 0));
        org.mockito.Mockito.lenient().when(hrPositionRoleServiceImpl.getByPosition(any()))
                .thenReturn(List.of());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private DataResult rows(Map<String, Object>... maps) {
        return new DataResult(List.of(maps), maps.length);
    }

    /** 当前主岗记录（生效日 20261004） */
    private Map<String, Object> oldMain() {
        return Map.of("ID", "ep1", "USERKEY", "u1", "POSITIONID", "pos1",
                "ORGID", "org1", "ISMAIN", "1", "STATE", "1",
                "STARTDATE", "20261004", "ENDDATE", "NONE");
    }

    private EmpAssignDto dto(String startdate) {
        EmpAssignDto dto = new EmpAssignDto();
        dto.setUserkey("u1");
        dto.setPositionid("pos2");
        dto.setStartdate(startdate);
        dto.setChangetype("2");
        return dto;
    }

    @Test
    void transferSameDayVoidsOldRecordAsCorrection() {
        //同日调岗：旧记录作废（STATE='0'，ENDDATE 不动），新记录当日生效
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(oldMain()), rows(oldMain()), rows());

        HrEmpPosition created = service.transfer(dto("20261004"));

        ArgumentCaptor<HrEmpPosition> updateCaptor = ArgumentCaptor.forClass(HrEmpPosition.class);
        verify(hrEmpPositionDao).update(updateCaptor.capture());
        HrEmpPosition oldRow = updateCaptor.getValue();
        assertEquals("0", oldRow.getState());//纠错语义：作废
        assertEquals("NONE", oldRow.getEnddate());//不填结束日（避免负寿命记录）
        assertTrue(oldRow.getNote() != null && oldRow.getNote().contains("同日调岗作废"));
        assertEquals("20261004", created.getStartdate());
    }

    @Test
    void transferBackdatingRejected() {
        //倒签（新生效日<旧生效日）=改写历史：报错，旧记录不动、新记录不插
        when(hrEmpPositionDao.queryData(any())).thenReturn(rows(oldMain()));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.transfer(dto("20261003")));
        assertTrue(ex.getMessage().contains("不能早于原任职生效日"));
        verify(hrEmpPositionDao, never()).update(any());
        verify(hrEmpPositionDao, never()).insert(any());
    }

    @Test
    void transferNormalDayEndsOldRecordAsBefore() {
        //正常调岗（新生效日>旧生效日）：旧记录填 ENDDATE=前一天，状态保持有效
        when(hrEmpPositionDao.queryData(any())).thenReturn(
                rows(oldMain()), rows(oldMain()), rows());

        HrEmpPosition created = service.transfer(dto("20261005"));

        ArgumentCaptor<HrEmpPosition> updateCaptor = ArgumentCaptor.forClass(HrEmpPosition.class);
        verify(hrEmpPositionDao).update(updateCaptor.capture());
        HrEmpPosition oldRow = updateCaptor.getValue();
        assertEquals("1", oldRow.getState());
        assertEquals("20261004", oldRow.getEnddate());//新生效日前一天
        assertEquals("20261005", created.getStartdate());
    }

    @Test
    void transferEmitsUserTransferEvent() {
        //调岗成功发 USER.TRANSFER（流程 HR_TRANSFER 与手工调岗共用发射点）：四参数+描述+emit
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.USER, "u1", F2EActionT.TRANSFER))
                    .thenReturn(b);
            HrPosition oldPos = new HrPosition();
            oldPos.setId("pos1");
            oldPos.setName("原岗位");
            when(hrPositionDao.findById("pos1")).thenReturn(oldPos);
            LocalUser user = new LocalUser();
            user.setName("张三");
            when(localUserServiceImpl.getLocalUserByLoginName("u1")).thenReturn(user);
            when(hrEmpPositionDao.queryData(any())).thenReturn(
                    rows(oldMain()), rows(oldMain()), rows());

            EmpAssignDto transfer = dto("20261005");
            transfer.setNote("流程自动调岗，实例:ins-1");
            service.transfer(transfer);

            verify(b).text("emp_name", "张三");
            verify(b).text("from_position", "原岗位");
            verify(b).text("to_position", "目标岗位");
            verify(b).date("start_date", "20261005000000");
            verify(b).content(contains("原岗位 → 目标岗位"));
            verify(b).content(contains("流程自动调岗，实例:ins-1"));//note 进描述，流程/手工来源可区分
            verify(b).emit();
        }
    }

    @Test
    void transferBackdatingDoesNotEmitEvent() {
        //校验失败（倒签）路径不发事件
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(any(F2EObjectT.class), anyString(), any(F2EActionT.class)))
                    .thenReturn(b);
            when(hrEmpPositionDao.queryData(any())).thenReturn(rows(oldMain()));

            assertThrows(RuntimeException.class, () -> service.transfer(dto("20261003")));

            verify(b, never()).emit();
        }
    }

    @Test
    void transferSameDayMarksCorrectionInEventContent() {
        //同日调岗=纠错语义：描述追加"（同日纠错）"，防动态读者误认曾任职原岗位（审查修复 N1）
        try (MockedStatic<Farm2Events> ms = mockStatic(Farm2Events.class)) {
            F2EventBuilder b = mock(F2EventBuilder.class, Answers.RETURNS_SELF);
            ms.when(() -> Farm2Events.builder(F2EObjectT.USER, "u1", F2EActionT.TRANSFER))
                    .thenReturn(b);
            when(hrEmpPositionDao.queryData(any())).thenReturn(
                    rows(oldMain()), rows(oldMain()), rows());

            service.transfer(dto("20261004"));

            verify(b).content(contains("（同日纠错）"));
            verify(b).emit();
        }
    }

    //------------ 门户聚合（v0.19 F2③）：调岗去重计数 / 序列环图装配 ------------

    @Test
    void countTransferUsersPassThrough() {
        when(hrEmpPositionDao.countTransferUsersInRange("20261001", "20261014")).thenReturn(2);
        assertEquals(2, service.countTransferUsers("20261001", "20261014"));
    }

    @Test
    void listSeriesStructureMapsRows() {
        //大写行键装配为小写 DTO；CNT 取 Number 防 Long/Integer 驱动差异
        when(hrEmpPositionDao.countCurrentMainsGroupBySeries()).thenReturn(List.of(
                Map.of("SERIESID", "s1", "SERIESNAME", "技术序列", "CNT", 132L),
                Map.of("SERIESID", "s2", "SERIESNAME", "销售序列", "CNT", 8L)));

        List<org.farm2.hr.dto.HrSeriesStructureItemDto> items = service.listSeriesStructure();

        assertEquals(2, items.size());
        assertEquals("s1", items.get(0).getSeriesid());
        assertEquals("技术序列", items.get(0).getSeriesname());
        assertEquals(132, items.get(0).getCount());
        assertEquals(8, items.get(1).getCount());
    }

    //------------ F2a-1 批量在任任职：分组装配/空键兜底/空入参短路 ------------

    private HrEmpPosition post(String userkey, String positionId, String isMain) {
        HrEmpPosition p = new HrEmpPosition();
        p.setUserkey(userkey);
        p.setPositionid(positionId);
        p.setIsmain(isMain);
        return p;
    }

    @Test
    void findCurrentPosts_groupsAndKeepsEmptyKey() {
        when(hrEmpPositionDao.findCurrentPostsByUserKeys(any())).thenReturn(List.of(
                post("u1", "pos1", "1"), post("u1", "pos2", "0"), post("u2", "pos3", "1")));

        Map<String, List<HrEmpPosition>> r =
                service.findCurrentPostsByUserKeys(List.of("u1", "u2", "u3"));

        assertEquals(3, r.size());
        assertEquals(2, r.get("u1").size());
        assertEquals("pos1", r.get("u1").get(0).getPositionid());
        assertEquals(1, r.get("u2").size());
        assertTrue(r.get("u3").isEmpty(), "无任职者键保留且为空列表，不丢键");
    }

    @Test
    void findCurrentPosts_emptyInputShortCircuit() {
        assertTrue(service.findCurrentPostsByUserKeys(List.of()).isEmpty());
        verify(hrEmpPositionDao, never()).findCurrentPostsByUserKeys(any());
    }

    @Test
    void findCurrentPosts_blankKeysFilteredBeforeQuery() {
        assertTrue(service.findCurrentPostsByUserKeys(java.util.Arrays.asList(" ", null)).isEmpty());
        verify(hrEmpPositionDao, never()).findCurrentPostsByUserKeys(any());
    }

    //------------ 超编软门控（编制已满：未确认拒绝/确认带原因放行留痕/同岗调岗跳过） ------------

    /** 编制 1 人的满编岗位（公共 lenient 桩 pos2 无 headcount，用例内覆盖） */
    private HrPosition fullPosition() {
        HrPosition p = new HrPosition();
        p.setId("pos2");
        p.setName("技术经理");
        p.setOrgid("org1");
        p.setState("1");
        p.setHeadcount(1);
        return p;
    }

    @Test
    void assignOverStaffWithoutConfirmRejected() {
        when(hrPositionDao.findById("pos2")).thenReturn(fullPosition());
        when(hrEmpPositionDao.countData(any())).thenReturn(1);
        EmpAssignDto d = dto("20261004");
        d.setChangetype("1");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assign(d));
        assertTrue(ex.getMessage().contains("超编"));
        verify(hrEmpPositionDao, never()).insert(any());
    }

    @Test
    void assignOverStaffConfirmedWithReasonPassesAndNoteKept() {
        when(hrPositionDao.findById("pos2")).thenReturn(fullPosition());
        when(hrEmpPositionDao.countData(any())).thenReturn(1);
        //assign 路径三次空查询：规则1主岗检查、时段重叠校验、insertEmpPosition 内主岗唯一性兜底
        when(hrEmpPositionDao.queryData(any())).thenReturn(rows(), rows(), rows());
        EmpAssignDto d = dto("20261004");
        d.setChangetype("1");
        d.setHeadcountConfirmed("1");
        d.setHeadcountReason("新老经理交接期双人顶岗");

        HrEmpPosition created = service.assign(d);

        ArgumentCaptor<HrEmpPosition> cap = ArgumentCaptor.forClass(HrEmpPosition.class);
        verify(hrEmpPositionDao).insert(cap.capture());
        assertTrue(cap.getValue().getNote().contains("【超编任职】"));
        assertTrue(cap.getValue().getNote().contains("新老经理交接期双人顶岗"));
        assertEquals("20261004", created.getStartdate());
    }

    @Test
    void overStaffConfirmedWithoutReasonRejected() {
        when(hrPositionDao.findById("pos2")).thenReturn(fullPosition());
        when(hrEmpPositionDao.countData(any())).thenReturn(1);
        EmpAssignDto d = dto("20261004");
        d.setChangetype("1");
        d.setHeadcountConfirmed("1");

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.assign(d));
        assertTrue(ex.getMessage().contains("必须填写超编原因"));
        verify(hrEmpPositionDao, never()).insert(any());
    }

    @Test
    void checkHeadcountReportsOverStaffFlag() {
        when(hrPositionDao.findById("pos2")).thenReturn(fullPosition());
        when(hrEmpPositionDao.countData(any())).thenReturn(1);

        Map<String, Object> over = service.checkHeadcount("pos2");
        assertEquals(Boolean.TRUE, over.get("overStaff"));
        assertEquals(1, over.get("headcount"));
        assertEquals(1, over.get("currentNum"));

        HrPosition noLimit = fullPosition();
        noLimit.setHeadcount(null);
        when(hrPositionDao.findById("pos2")).thenReturn(noLimit);
        Map<String, Object> open = service.checkHeadcount("pos2");
        assertEquals(Boolean.FALSE, open.get("overStaff"));
    }

    @Test
    void transferToSamePositionSkipsHeadcountGuard() {
        //员工本就在目标岗 pos2（编制1在岗1）：同岗调岗不增员，未确认也放行，且不触发在岗计数
        when(hrPositionDao.findById("pos2")).thenReturn(fullPosition());
        Map<String, Object> sameMain = Map.of("ID", "ep1", "USERKEY", "u1", "POSITIONID", "pos2",
                "ORGID", "org1", "ISMAIN", "1", "STATE", "1", "STARTDATE", "20261004", "ENDDATE", "NONE");
        when(hrEmpPositionDao.queryData(any())).thenReturn(rows(sameMain), rows(sameMain), rows());

        HrEmpPosition created = service.transfer(dto("20261005"));

        assertEquals("20261005", created.getStartdate());
        verify(hrEmpPositionDao, never()).countData(any());
    }
}
