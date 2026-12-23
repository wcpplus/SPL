package org.farm2.hr.dto.profile;

import lombok.Data;
import org.farm2.luser.dto.LocalContactDto;

import java.util.List;

/**
 * 员工档案视图（按当前发布模板组装）
 *
 * @author SPL
 */
@Data
public class ProfileViewDto {
    /** 录入/解释用模板版本 ID；无发布模板为 null */
    private String templateid;
    private Integer version;
    private List<ProfileGroupViewDto> groups;
    /**
     * 用户联系方式（v0.17.0）：独立子表，不属于动态表单字段；
     * 档案窗内嵌"联系方式"区块与用户详情共用，首选在前。
     */
    private List<LocalContactDto> contacts;
}
