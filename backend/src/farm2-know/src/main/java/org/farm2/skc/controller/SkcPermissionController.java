package org.farm2.skc.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.Role;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.elementplus.Icons;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.skc.domain.SkcPermission;
import org.farm2.skc.domain.SkcType;
import org.farm2.skc.dto.SkcDelPermDto;
import org.farm2.skc.dto.SkcPermissionAddDto;
import org.farm2.skc.dto.SkcPermissionDto;
import org.farm2.skc.enums.FarmPermAppModelEnum;
import org.farm2.skc.enums.FarmPermModelEnum;
import org.farm2.skc.enums.FarmPermObjModelEnum;
import org.farm2.skc.service.SkcPermissionServiceInter;
import org.farm2.skc.service.SkcTypeServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.*;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 授权信息
 *
 * @author cbtg自动生成  2025-5-8 12:40:57
 */
@RestController
@RequestMapping("/api/skcpermission")
public class SkcPermissionController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SkcPermissionController.class);
    @Autowired
    private SkcPermissionServiceInter skcPermissionServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private SkcTypeServiceInter skcTypeServiceImpl;
    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('skcPermission.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and ((APPTITLE like ?) or (OBJKEY like ?))", FarmDbLikeModel.ALL);
        if (dataQuery.getRuleValue("APPID") != null && dataQuery.getRuleValue("APPID").toString().indexOf("-") >= 0) {
            String appIds = (String) dataQuery.getRuleValue("APPID");
            dataQuery.removeRule("APPID");
            dataQuery.addRule(new WhereInRule("APPID", Arrays.stream(appIds.split("-")).collect(Collectors.toSet())));
        }
        DataResult result = skcPermissionServiceImpl.searchSkcPermission(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                try {
                    if (FarmPermAppModelEnum.valueOf((String) row.get("APPMODEL")) != null) {
                        row.put("APPMODEL", FarmPermAppModelEnum.valueOf((String) row.get("APPMODEL")).getTitle());
                    }
                    if (FarmPermObjModelEnum.valueOf((String) row.get("OBJMODEL")) != null) {
                        if (FarmPermObjModelEnum.valueOf((String) row.get("OBJMODEL")).equals(FarmPermObjModelEnum.ROLE)) {
                            Role role = roleServiceImpl.getRoleByKey((String) row.get("OBJKEY"));
                            if (role != null) {
                                row.put("OBJTITLE", role.getName());
                            } else {
                                row.put("OBJTITLE", "失效角色");
                            }
                        }
                        if (FarmPermObjModelEnum.valueOf((String) row.get("OBJMODEL")).equals(FarmPermObjModelEnum.AUDIT_FLOW)) {
                            //审批模块已移除，历史审核流程授权数据均视为失效
                            row.put("OBJTITLE", "失效流程");
                        }
                        row.put("OBJMODEL", FarmPermObjModelEnum.valueOf((String) row.get("OBJMODEL")).getTitle());
                    }
                    if (FarmPermModelEnum.valueOf((String) row.get("PERMMODEL")) != null) {
                        row.put("PERMMODEL", FarmPermModelEnum.valueOf((String) row.get("PERMMODEL")).getTitle());
                    }
                } catch (Exception e) {
                    log.error("授权列表行数据转换失败", e);
                }
            }
        });

        Farm2Events.builder(F2EObjectT.PERMISSION, "NONE", F2EActionT.REFRESH).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }


    /**
     * 添加数据
     *
     * @param skcPermissionDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcPermission.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@RequestBody SkcPermissionAddDto skcPermissionDto) {
        for (String appid : skcPermissionDto.getAppid().split("-")) {
            skcPermissionDto.setAppid(appid);
            checkTypeMngPop(skcPermissionDto.getAppmodel(), appid);
            skcPermissionServiceImpl.addPermissions(skcPermissionDto);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改数据
     *
     * @param id
     * @param skcPermissionDto
     * @return
     */
    @PreAuthorize("@farmAction.has('skcPermission.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody SkcPermissionDto skcPermissionDto) {
        skcPermissionDto.setId(id);
        SkcPermission existPermission = skcPermissionServiceImpl.getSkcPermissionById(id);
        if (existPermission != null) {
            checkTypeMngPop(existPermission.getAppmodel(), existPermission.getAppid());
        }
        checkTypeMngPop(skcPermissionDto.getAppmodel(), skcPermissionDto.getAppid());
        skcPermissionServiceImpl.editSkcPermissionEntity(FarmBeanUtils.copyProperties(skcPermissionDto, new SkcPermission()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcPermission.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        SkcPermission permission = skcPermissionServiceImpl.getSkcPermissionById(id);
        if (permission != null) {
            checkTypeMngPop(permission.getAppmodel(), permission.getAppid());
        }
        skcPermissionServiceImpl.delSkcPermission(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('skcPermission.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody SkcDelPermDto ids) {
        for (String id : ids.getIds()) {
            SkcPermission permission = skcPermissionServiceImpl.getSkcPermissionById(id);
            if (permission != null) {
                checkTypeMngPop(permission.getAppmodel(), permission.getAppid());
            }
        }
        skcPermissionServiceImpl.delSkcPermission(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 授权对象为分类(TYPE)时，校验当前用户对该分类的管理权（超管或TYPE_MNG授权+子孙继承）
     */
    private void checkTypeMngPop(String appmodel, String appid) {
        if (FarmPermAppModelEnum.TYPE.name().equals(appmodel)) {
            skcPermissionServiceImpl.checkCurrentUserTypeMngPop(appid);
        }
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('skcPermission.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        SkcPermission skcPermission = skcPermissionServiceImpl.getSkcPermissionById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(skcPermission, new SkcPermissionDto()));
    }
}
