package org.farm2.service.inter;

import jakarta.validation.constraints.NotBlank;
import org.farm2.auth.dto.MenusDto;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserMin;

import java.util.List;
import java.util.Set;

public interface FarmUserServiceInter {
    public FarmUserContext getUserByLoginName(String userKey);

    public FarmUserContext getUserByLoginName(String userKey, Boolean isCache);

    public String getUserNameByLoginName(String userKey);

    public String getUserPhotoIdByLoginName(String userKey);

    public List<MenusDto> getUserMenus(FarmUserContext user, String domain);

    public long getUserAllNum();

    /** 当前登录用户自助修改个人信息：仅允许更新头像，姓名禁止本人修改 */
    public void editUser(String photoid);

    public Set<String> getUserkeysByRole(String roleKey);

    public FarmUserMin getMinUserByLoginName(String cuserkey);

    public List<FarmUserMin> getUsersByLoginName(String word);

    public boolean isChangePassword(String loginname);
}
