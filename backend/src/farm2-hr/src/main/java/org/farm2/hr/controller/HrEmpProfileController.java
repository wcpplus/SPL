package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.hr.dto.profile.ProfileValueSaveDto;
import org.farm2.hr.dto.profile.ProfileViewDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工档案读取与维护
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/hempprofile")
public class HrEmpProfileController {

    private final HrEmpProfileServiceInter hrEmpProfileServiceImpl;

    /**
     * 内嵌联系方式的条件鉴权（v0.17.0）：@PreAuthorize 无法表达"载荷带 contacts 才要求
     * 联系方式权限"，经 Face 在方法内判定。实现由 farm2-main 提供；缺席（模块级测试）不阻断。
     */
    @Autowired(required = false)
    private ActionPermissionFace actionPermissionFace;

    public HrEmpProfileController(HrEmpProfileServiceInter hrEmpProfileServiceImpl) {
        this.hrEmpProfileServiceImpl = hrEmpProfileServiceImpl;
    }

    /**
     * 取员工档案（按当前发布模板组装）。
     * hrEmpProfile.query=HR 可查任意人；PROFILE_EDIT=员工自助，仅可读本人档案
     */
    @GetMapping("/{userkey}")
    @PreAuthorize("@farmAction.has('hrEmpProfile.query') or @farmAction.has('PROFILE_EDIT')")
    public FarmResponseResult getProfile(@PathVariable String userkey) {
        //自助通道（无 HR 查询权）强制只能读本人，防越权拉他人档案
        if (!hasAction("hrEmpProfile.query")
                && !userkey.equals(FarmUserContextLoader.getCurrentUser().getLoginname())) {
            throw new RuntimeException(I18n.msg("只能查看本人档案"));
        }
        ProfileViewDto view = hrEmpProfileServiceImpl.getProfile(userkey);
        //联系方式是独立权限域：无 localContacts.query 不下发（档案模板字段照常）
        if (view != null && !hasAction("localContacts.query")) {
            view.setContacts(null);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, view);
    }

    /**
     * 整表保存。
     * hrEmpProfile.edit=HR 可维护任意人；PROFILE_EDIT=员工自助，强制只能改本人
     */
    @PutMapping
    @PreAuthorize("@farmAction.has('hrEmpProfile.edit') or @farmAction.has('PROFILE_EDIT')")
    public FarmResponseResult saveProfile(@Valid @RequestBody ProfileValueSaveDto dto) {
        //自助通道（无 HR 编辑权）强制只能改本人，防改请求体越权改他人档案
        if (!hasAction("hrEmpProfile.edit")) {
            FarmUserContext current = FarmUserContextLoader.getCurrentUser();
            if (current == null || !dto.getUserkey().equals(current.getLoginname())) {
                throw new RuntimeException(I18n.msg("只能编辑本人档案"));
            }
        }
        //contacts 非 null=本次要对账联系方式（空数组=清空）：另需任一联系方式维护权限；
        //null（员工自助/流程档案动作/Excel 导入）不触碰，不额外要求
        if (dto.getContacts() != null && !hasAction(
                "localContacts.add", "localContacts.edit", "localContacts.del")) {
            throw new RuntimeException(I18n.msg("没有联系方式维护权限，不能随档案保存联系方式"));
        }
        hrEmpProfileServiceImpl.saveProfile(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 动作权限判定；Face 缺席（模块级测试）不阻断 */
    private boolean hasAction(String... keys) {
        return actionPermissionFace == null || actionPermissionFace.has(keys);
    }
}
