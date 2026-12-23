package org.farm2.service.portal;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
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
import org.farm2.service.portal.dto.PortalMeSummaryDto;
import org.farm2.service.portal.service.impl.PortalMeServiceImpl;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 员工自助装配：强制当前登录人收口、空值归一、合同序（times）与当前份选取。
 */
@ExtendWith(MockitoExtension.class)
class PortalMeServiceImplTest {

    @Mock private LocalUserServiceInter localUserService;
    @Mock private LocalOrgServiceInter localOrgService;
    @Mock private HrEmpStatusClassifier classifier;
    @Mock private HrEmpPositionServiceInter empPositionService;
    @Mock private HrEmpLifecycleServiceInter lifecycleService;
    @Mock private HrEmpManagerServiceInter managerService;
    @Mock private FlowInstanceServiceInter flowInstanceService;
    @Mock private HrEmpProfileServiceInter profileService;
    @Mock private HrContractServiceInter contractService;
    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;
    @InjectMocks private PortalMeServiceImpl service;

    @BeforeEach
    void setUp() {
        FarmUserContext ctx = new FarmUserContext();
        ctx.setLoginname("zhangwei");
        ctx.setName("张伟");
        FarmUserContextLoader.put(ctx);
    }

    @AfterEach
    void clear() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    private HrEmpStatusClassifier.Snapshot snapshot(Map<String, String> codes, Set<String> inferred) {
        Set<String> universe = Set.copyOf(codes.keySet());
        try {
            java.lang.reflect.Constructor<HrEmpStatusClassifier.Snapshot> ctor =
                    HrEmpStatusClassifier.Snapshot.class.getDeclaredConstructor(
                            Set.class, Map.class, Set.class, Map.class, Set.class);
            ctor.setAccessible(true);
            return ctor.newInstance(universe, codes, inferred, new HashMap<>(), Set.of());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private DataResult resultWith(int total) {
        //真实 DataResult（勿在 thenReturn 实参里内嵌 mock().when，会触发 UnfinishedStubbing）
        return new DataResult(List.of(), total);
    }

    @Test
    void assemblesFullProfileWithCurrentContractOrdinal() {
        LocalUser user = new LocalUser();
        user.setName("张伟");
        user.setOrgid("org1");
        user.setPhotoid("fid123");
        when(localUserService.getLocalUserByLoginName("zhangwei")).thenReturn(user);
        LocalOrg org = new LocalOrg();
        org.setName("技术部");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org);
        when(classifier.load()).thenReturn(snapshot(Map.of("zhangwei", "2"), Set.of()));
        Map<String, Object> main = new HashMap<>();
        main.put("POSITIONNAME", "高级前端工程师");
        main.put("SERIESNAME", "技术序列");
        main.put("LEVELNAME", "");
        main.put("DUTYNAME", "NONE");
        when(empPositionService.getCurrentMainsInfo(List.of("zhangwei"))).thenReturn(List.of(main));
        HrEmpLifecycle onboard = new HrEmpLifecycle();
        onboard.setEventdate("20230701");
        when(lifecycleService.findActiveEvent("zhangwei", "1")).thenReturn(onboard);
        when(lifecycleService.getTenureText("zhangwei")).thenReturn("3 年 3 个月");
        HrEmpManager manager = new HrEmpManager();
        manager.setManagerkey("lijianguo");
        when(managerService.getCurrentManager("zhangwei")).thenReturn(manager);
        LocalUser managerUser = new LocalUser();
        managerUser.setName("李建国");
        when(localUserService.getLocalUserByLoginName("lijianguo")).thenReturn(managerUser);

        when(flowInstanceService.getMine(any())).thenReturn(resultWith(5), resultWith(2));
        when(profileService.getCompletion("zhangwei"))
                .thenReturn(new ProfileMergeResultDto(86, 72));

        //合同：第一份已解除、第二份有效未解除 → 当前份=第二份，times=2
        HrContract c1 = new HrContract();
        c1.setCtstart("20200701");
        c1.setCtterminate("20230630");
        c1.setCtno("HT-1");
        c1.setCttype("FIXED_TERM");
        HrContract c2 = new HrContract();
        c2.setCtstart("20230701");
        c2.setCtterminate("NONE");
        c2.setCtno("HT-2");
        c2.setCttype("FIXED_TERM");
        c2.setCtend("20270630");
        when(contractService.getContracts(any())).thenReturn(List.of(c1, c2));
        DicEntity entity = new DicEntity();
        entity.setId("dic1");
        when(dicEntityService.getDicEntityByKeyId("HR_CONTRACT_TYPE")).thenReturn(entity);
        DicType type = new DicType();
        type.setKeyid("FIXED_TERM");
        type.setName("固定期限劳动合同");
        when(dicTypeService.getDicTypes(any())).thenReturn(List.of(type));

        PortalMeSummaryDto dto = service.buildSummary();

        assertEquals("zhangwei", dto.getProfile().getLoginname());
        assertEquals("张伟", dto.getProfile().getName());
        assertEquals("fid123", dto.getProfile().getPhotoid());
        assertEquals("2", dto.getProfile().getStatusCode());
        assertEquals("正式", dto.getProfile().getStatusName());
        assertFalse(dto.getProfile().isStatusInferred());
        assertEquals("高级前端工程师", dto.getProfile().getPositionName());
        assertEquals("技术序列", dto.getProfile().getSeriesName());
        assertNull(dto.getProfile().getLevelName());//空串归一 null
        assertNull(dto.getProfile().getDutyName());//NONE 归一 null
        assertEquals("org1", dto.getProfile().getOrgId());
        assertEquals("技术部", dto.getProfile().getOrgName());
        assertEquals("20230701", dto.getProfile().getEntryDate());
        assertEquals("3 年 3 个月", dto.getProfile().getTenureText());
        assertEquals("lijianguo", dto.getProfile().getManagerKey());
        assertEquals("李建国", dto.getProfile().getManagerName());

        //P6-9：myTodo 已下线（待办合计归前端角标单例），counts 只剩申请两计数
        assertEquals(5, dto.getCounts().getMyApply());
        assertEquals(2, dto.getCounts().getMyApplying());
        assertEquals(86, dto.getProfileCompletion().getPercent());
        assertEquals(72, dto.getProfileCompletion().getPercentAll());

        assertEquals("HT-2", dto.getCurrentContract().getCtno());
        assertEquals(2, dto.getCurrentContract().getTimes());
        assertEquals("固定期限劳动合同", dto.getCurrentContract().getCttypeName());
        assertEquals("20270630", dto.getCurrentContract().getCtend());
        //times 位序依赖 CTSTART/CTIME 双键排序（addDefaultSort 覆盖式，误用会只剩一键）
        @SuppressWarnings("rawtypes")
        ArgumentCaptor<org.farm2.tools.db.DataQuery> qCap =
                ArgumentCaptor.forClass(org.farm2.tools.db.DataQuery.class);
        verify(contractService).getContracts(qCap.capture());
        List<org.farm2.tools.db.commons.DBSort> sorts = qCap.getValue().getSorts();
        assertEquals(2, sorts.size());
        assertEquals("A.CTSTART", sorts.get(0).getField());
        assertEquals("A.CTIME", sorts.get(1).getField());
        //零入参：所有人员查询只围绕登录上下文的 loginname
        verify(localUserService).getLocalUserByLoginName(eq("zhangwei"));
    }

    @Test
    void emptyStateContractAndCompletionAreNull() {
        LocalUser user = new LocalUser();
        user.setName("张伟");
        user.setOrgid("NONE");
        user.setPhotoid("NONE");
        when(localUserService.getLocalUserByLoginName("zhangwei")).thenReturn(user);
        when(classifier.load()).thenReturn(snapshot(new HashMap<>(), Set.of()));
        when(empPositionService.getCurrentMainsInfo(any())).thenReturn(List.of());
        when(lifecycleService.findActiveEvent("zhangwei", "1")).thenReturn(null);
        when(managerService.getCurrentManager("zhangwei")).thenReturn(null);
        when(flowInstanceService.getMine(any())).thenReturn(resultWith(0), resultWith(0));
        when(profileService.getCompletion("zhangwei")).thenReturn(null);
        when(contractService.getContracts(any())).thenReturn(List.of());

        PortalMeSummaryDto dto = service.buildSummary();

        assertNull(dto.getProfile().getStatusCode());
        assertNull(dto.getProfile().getStatusName());
        assertNull(dto.getProfile().getPhotoid());
        assertNull(dto.getProfile().getOrgId());
        assertNull(dto.getProfile().getOrgName());
        assertNull(dto.getProfile().getEntryDate());
        assertNull(dto.getProfile().getTenureText());
        assertNull(dto.getProfile().getManagerKey());
        assertNull(dto.getProfileCompletion());
        assertNull(dto.getCurrentContract());
    }
}
