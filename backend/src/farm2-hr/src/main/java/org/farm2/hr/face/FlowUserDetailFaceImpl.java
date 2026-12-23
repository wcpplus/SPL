package org.farm2.hr.face;

import org.farm2.flow.dto.FlowUserDetailDto;
import org.farm2.flow.face.FlowUserDetailFace;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 用户只读详情聚合 SPI 的 HR 实现：基础信息（用户/机构）+ 当前任职 + 员工档案。
 *
 * <p>复用 HR 现有装配能力，不含任职/生命周期/汇报关系等完整履历；
 * 供人工表单「用户详情」字段在免管理权限下查看。
 *
 * @author SPL
 */
@Service
public class FlowUserDetailFaceImpl implements FlowUserDetailFace {

    @Autowired
    private LocalUserServiceInter localUserService;
    @Autowired
    private LocalOrgServiceInter localOrgService;
    @Autowired
    private HrEmpPositionServiceInter hrEmpPositionService;
    @Autowired
    private HrEmpProfileServiceInter hrEmpProfileService;

    @Override
    public FlowUserDetailDto load(String loginname) {
        LocalUser user = localUserService.getLocalUserByLoginName(loginname);
        if (user == null) {
            return null;
        }
        FlowUserDetailDto dto = new FlowUserDetailDto();
        dto.setLoginname(user.getLoginname());
        dto.setName(user.getName());
        dto.setState(user.getState());
        dto.setType(user.getType());
        dto.setPhotoid(user.getPhotoid());
        dto.setLogintime(user.getLogintime());
        dto.setCtime(user.getCtime());
        dto.setNote(user.getNote());

        //所属机构名称（机构不存在/无机构则留空）
        if (user.getOrgid() != null && !"NONE".equals(user.getOrgid())) {
            LocalOrg org = localOrgService.getLocalOrgById(user.getOrgid());
            dto.setOrgname(org == null ? "" : org.getName());
        } else {
            dto.setOrgname("");
        }

        //当前主岗富化（无主岗则该方法不返回对应行 → null）
        List<Map<String, Object>> mains =
                hrEmpPositionService.getCurrentMainsInfo(List.of(loginname));
        if (mains != null && !mains.isEmpty()) {
            Map<String, Object> m = mains.get(0);
            FlowUserDetailDto.CurrentMain current = new FlowUserDetailDto.CurrentMain();
            current.setPositionId(str(m.get("POSITIONID")));
            current.setPositionName(str(m.get("POSITIONNAME")));
            current.setSeriesName(str(m.get("SERIESNAME")));
            current.setLevelName(str(m.get("LEVELNAME")));
            current.setDutyName(str(m.get("DUTYNAME")));
            dto.setCurrentMain(current);
        }

        //员工档案视图（未建立档案时 getProfile 仍返回 groups 空结构；序列化为 {groups:[]}）
        dto.setProfile(hrEmpProfileService.getProfile(loginname));
        return dto;
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
