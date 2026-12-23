package org.farm2.main.cecurity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.auth.dto.MenusDto;
import org.farm2.auth.face.FarmKeysUtils;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.service.ActionsServiceInter;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.db.resource.Farm2SystemResource;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.password.FarmPasswordEncoder;
import org.farm2.base.web.Farm2WebVisitListenner;
import org.farm2.files.domain.ex.FarmFilePath;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.luser.dto.ResetPasswordDto;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.main.cecurity.dto.KeyDto;
import org.farm2.main.cecurity.dto.UserInfoDto;
import org.farm2.main.cecurity.service.FarmImplicitActions;
import org.farm2.main.cecurity.service.FarmUserOnlines;
import org.farm2.service.impl.FarmComputeParameterService;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.skc.service.SkcTagServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.structure.ResourceInfo;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 当前用户状态
 */
@RestController
@Slf4j
@Tag(name = "当前用户相关", description = "登录相关操作的API")
@RequestMapping("/api/current")
public class CurrentController {
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private AuthenticationManager authenticationManager;
    @Autowired
    private ActionsServiceInter actionsServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private FarmComputeParameterService farmComputeParameterService;
    @Autowired
    private SkcTagServiceInter skcTagServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    @Autowired
    private AiflowAppServiceInter aiflowAppServiceImpl;

    @Operation(summary = "当前用戶信息(用户和菜单)获取", description = "")
    @PostMapping(value = "/user")
    @ResponseBody
    public FarmResponseResult user(HttpServletRequest request) {
        FarmUserContext user = new FarmUserContext();
        FarmBeanUtils.copyProperties(FarmUserContextLoader.getCurrentUser(), user);
        if (user.getLoginname() == null) {
            return new FarmResponseResult<Map>(FarmResponseCode.SUCESS);
        }
        user.setPassword("");
        List<MenusDto> frameMenus = farmUserService.getUserMenus(user, "FRAME");
        frameMenus = FarmKeysUtils.filteFrameMenus(frameMenus);
        List<MenusDto> appMenus = farmUserService.getUserMenus(user, "APP");
        Map<String, Object> map = new HashMap<>();
        user.setFrameMenuNum(frameMenus.size());
        user.setIsChangePassword(farmUserService.isChangePassword(user.getLoginname()));
        map.put("user", user);
        map.put("frameMenus", frameMenus);
        map.put("appMenus", appMenus);
        //前端按钮/列级权限判定用：框架隐式通配 key（豁免收窄）+ 具体权限点全集
        map.put("implicitActions", FarmImplicitActions.KEYS);
        map.put("concreteActions", actionsServiceImpl.getConcreteActionKeys());
        //虚拟默认角色（farm2.config.permission.default.roles 合并、未直接授予的角色），供"我的角色"审查展示
        map.put("virtualRoles", actionsServiceImpl.getVirtualDefaultRoles(user.getLoginname()));
        return new FarmResponseResult<Map>(FarmResponseCode.SUCESS, map);
    }


    @PostMapping(value = "/eidt")
    @ResponseBody
    public FarmResponseResult eidt(@RequestBody UserInfoDto user) {
        // 仅更新头像；姓名禁止本人修改，DTO 已不含 name 字段
        farmUserService.editUser(user.getPhotoid());
        FarmCaches.getInstance().removeCacheData(FarmUserContextLoader.getCurrentUserKey(), FarmCacheKeys.LOGIN_USER);
        return new FarmResponseResult<Map>(FarmResponseCode.SUCESS);
    }


    @Operation(summary = "当前系统资源信息", description = "")
    @PostMapping(value = "/resource")
    @ResponseBody
    public FarmResponseResult resource(HttpServletRequest request) {
        FarmFilePath filePath = resourceFileServiceImpl.getBasePath(null);
        Map<String, Object> map = new HashMap<>();
        //磁盘百分比
        ResourceInfo diskInfo = Farm2SystemResource.getDiskPercentage(filePath.getBasepath());
        map.put("disk", diskInfo);
        //用户总数
        map.put("userCount", farmUserService.getUserAllNum());
        //知识总数
        map.put("knowCount", skcKnowServiceImpl.getknowAllNum());
        //分类数量
        {
            ResourceInfo info = new ResourceInfo("分类数量", farmParameter.getIntParameter("farm2.config.data.knowtype.size"), skcTypeServiceImpl.getNum(DataQuery.getInstance()));
            map.put("types", info);
        }
        //标签数量
        {
            ResourceInfo info = new ResourceInfo("标签数量", farmParameter.getIntParameter("farm2.config.data.tag.size"), skcTagServiceImpl.getNum(DataQuery.getInstance()));
            map.put("tags", info);
        }
        {
            //附件数量
            int allnum = resourceFileServiceImpl.getAllNum();
            //临时附件数量
            int freenum = resourceFileServiceImpl.getFreeNum();
            ResourceInfo info = new ResourceInfo("附件量", allnum, freenum);
            map.put("files", info);
        }
        //内存百分比
        {
            ResourceInfo info = Farm2SystemResource.getRamPercentage();
            map.put("ram", info);
        }
        //缓存数量
        {
            ResourceInfo info = FarmCaches.getInstance().getAllSize();
            map.put("cache", info);
        }
        //在线用户
        {
            ResourceInfo info = FarmUserOnlines.getOnlineNum();
            map.put("online", info);
        }
        //事件日志
        {
            ResourceInfo info = eventLogServiceImpl.getAllNum();
            map.put("elog", info);
        }
        //访问量
        {
            ResourceInfo info = Farm2WebVisitListenner.getCurentNum();
            map.put("visit", info);
        }
        //事件池
        {
            ResourceInfo info = Farm2Events.getResourceInfo();
            map.put("event", info);
        }
        return new FarmResponseResult<Map>(FarmResponseCode.SUCESS, map);
    }


    /**
     * 重置当前用户密码（指定密码）
     *
     * @param data
     * @return
     */
    @Operation(summary = "当前用戶密码修改", description = "")
    @PostMapping("/reset.password")
    public FarmResponseResult resetPassword(@RequestBody ResetPasswordDto data) {
        FarmPasswordEncoder passwordEncoder = new FarmPasswordEncoder();
        FarmUserContext currentUser = farmUserService.getUserByLoginName(FarmUserContextLoader.getCurrentUser().getLoginname());
        if (passwordEncoder.matches(data.getWebPassword(), passwordEncoder.getSaltByCode(data.getCode()), currentUser.getPassword())) {
            for (String loginname : data.getUserkeys()) {
                if (loginname.equals(currentUser.getLoginname())) {
                    localUserServiceImpl.resetPasswordByDbPassword(loginname, data.getNewSysPassword());
                } else {
                    throw new RuntimeException(I18n.msg("仅可修改当前用户"));
                }
            }
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
        } else {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, FarmPasswordEncoder.MATCHES_FALSEMSG, null);
        }
    }


    @Operation(summary = "读取AI配置参数", description = "")
    @PostMapping("/aiAppState")
    public FarmResponseResult readAiConfig(@RequestBody KeyDto key) {
        Boolean able = FarmCaches.getInstance().getCacheData(key.getKey(), FarmCacheKeys.AI_APP_STATE, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                AiflowApp app = aiflowAppServiceImpl.getAppByKey(key);
                return app != null && app.getState().equals("1");
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, able);
    }


    @Operation(summary = "读取当前用户配置参数", description = "")
    @PostMapping("/config")
    public FarmResponseResult readConfig(@RequestBody KeyDto key) {
        Set<String> ableKeys = new HashSet<>();
        ableKeys.add("farm2.conf.server.version");
        ableKeys.add("farm2.compute.ai.able");
        List<String> frontendKeys = farmParameter.getParameterKeysByScope("frontend");
        // 自动添加所有标记为frontend的参数
        ableKeys.addAll(frontendKeys);
        Map<String, Object> backPara = new HashMap<>();
        for (String keystr : key.getKeys()) {
            if (ableKeys.contains(keystr)) {
                //计算参数加载
                if (keystr.equals("farm2.compute.ai.able")) {
                    backPara.put(keystr, farmComputeParameterService.getAiAble());
                } else {
                    //可配置参数加载
                    Object value = Farm2ConfigUtils.getInstance(Farm2ConfigEnum.FARM2_PROPERTIES).getData(keystr);
                    if (value == null) {
                        value = Farm2ConfigUtils.getInstance(Farm2ConfigEnum.INFO_PROPERTIES).getData(keystr);
                    }
                    if (value == null) {
                        value = farmParameter.getObjectParameter(keystr);
                    }
                    if (value == null) {
                        value = "NO_VALUE";
                    }
                    backPara.put(keystr, value);
                }
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, backPara);
    }

    @Operation(summary = "刷新系统缓存", description = "")
    @PostMapping("/clearcache")
    public FarmResponseResult clearCache() {
        FarmCaches.getInstance().clearAllCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
