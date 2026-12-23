package org.farm2.hr.face;

import org.farm2.flow.dto.FlowUserDetailDto;
import org.farm2.hr.dto.profile.ProfileViewDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * FlowUserDetailFaceImpl：用户/机构/当前任职/档案聚合为只读详情。
 */
@ExtendWith(MockitoExtension.class)
class FlowUserDetailFaceImplTest {

    @Mock private LocalUserServiceInter localUserService;
    @Mock private LocalOrgServiceInter localOrgService;
    @Mock private HrEmpPositionServiceInter hrEmpPositionService;
    @Mock private HrEmpProfileServiceInter hrEmpProfileService;
    @InjectMocks private FlowUserDetailFaceImpl face;

    @Test
    void loadAggregatesBaseCurrentMainAndProfile() {
        LocalUser user = new LocalUser();
        user.setLoginname("huangys");
        user.setName("黄药师");
        user.setState("1");
        user.setType("1");
        user.setOrgid("org1");
        user.setPhotoid("photo1");
        when(localUserService.getLocalUserByLoginName("huangys")).thenReturn(user);
        LocalOrg org = new LocalOrg();
        org.setName("研发部");
        when(localOrgService.getLocalOrgById("org1")).thenReturn(org);
        when(hrEmpPositionService.getCurrentMainsInfo(List.of("huangys")))
                .thenReturn(List.of(Map.of(
                        "POSITIONID", "pos1",
                        "POSITIONNAME", "后端组长",
                        "SERIESNAME", "技术序列",
                        "LEVELNAME", "P6",
                        "DUTYNAME", "工程师")));
        ProfileViewDto profile = new ProfileViewDto();
        when(hrEmpProfileService.getProfile("huangys")).thenReturn(profile);

        FlowUserDetailDto dto = face.load("huangys");

        assertEquals("huangys", dto.getLoginname());
        assertEquals("黄药师", dto.getName());
        assertEquals("研发部", dto.getOrgname());
        assertEquals("photo1", dto.getPhotoid());
        assertEquals("后端组长", dto.getCurrentMain().getPositionName());
        assertEquals("P6", dto.getCurrentMain().getLevelName());
        assertEquals(profile, dto.getProfile());
    }

    @Test
    void loadReturnsNullWhenUserMissing() {
        when(localUserService.getLocalUserByLoginName("ghost")).thenReturn(null);
        assertNull(face.load("ghost"));
    }
}
