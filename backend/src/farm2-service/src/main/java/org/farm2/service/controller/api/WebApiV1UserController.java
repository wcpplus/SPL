package org.farm2.service.controller.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.dto.api.ApiOrgsDto;
import org.farm2.luser.dto.api.ApiUserDto;
import org.farm2.luser.dto.api.ApiUsersDto;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


/**
 * 知识
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/v1/user")
@Slf4j
public class WebApiV1UserController {
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    /**
     * 本方法实现一个外部用户导入的功能
     *
     * @param users       从外部同步的用户数据{users:[{}]}
     * @param httpRequest
     * @return
     */
    @PostMapping("/sync")
    public FarmResponseResult syncUsers(@RequestBody ApiUsersDto users,// 如果不需要 body 可设为 false
                                        HttpServletRequest httpRequest) {
        //获得接口用户（从head的token中加载）
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        if (users == null || CollectionUtils.isEmpty(users.getUsers())) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "用户列表不能为空");
        }
        localUserServiceImpl.syncUsers(users, apiUser);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    /**
     * 插入或更新一个用户
     *
     * @param user        从外部同步的用户数据{users:[{}]}
     * @param httpRequest
     * @return
     */
    @PostMapping("/update")
    public FarmResponseResult update(@RequestBody ApiUserDto user,// 如果不需要 body 可设为 false
                                     HttpServletRequest httpRequest) {
        //获得接口用户（从head的token中加载）
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        if (user == null || StringUtils.isBlank(user.getLoginName())) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "用户不能为空");
        }
        localUserServiceImpl.syncUser(user, apiUser, FarmTimeTool.getTimeDate14());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除一个用户
     *
     * @param user        从外部同步的用户数据{users:[{}]}
     * @param httpRequest
     * @return
     */
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody ApiUserDto user,// 如果不需要 body 可设为 false
                                  HttpServletRequest httpRequest) {
        //获得接口用户（从head的token中加载）
        LocalUser apiUser = FarmSkcApiUtils.getApiUser(httpRequest);
        if (user == null || StringUtils.isBlank(user.getLoginName())) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "用户不能为空");
        }
        LocalUser dbUser = localUserServiceImpl.getLocalUserByLoginName(user.getLoginName());
        //用户不存在时显式报错，避免 null 指针被全局异常兜底成含义不明的通用错误
        if (dbUser == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR,
                    "用户不存在：" + user.getLoginName());
        }
        if (dbUser.getEuserkey().equals(apiUser.getLoginname())) {
            localUserServiceImpl.delLocalUserBylogic(dbUser.getId());
        } else {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "无权限删除该用户");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

}
