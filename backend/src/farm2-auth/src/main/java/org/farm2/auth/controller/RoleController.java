package org.farm2.auth.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.service.*;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.elementplus.Icons;
import org.farm2.auth.domain.Role;
import org.farm2.auth.dto.RoleDto;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 角色
 *
 * @author cbtg自动生成  2025-1-6 15:10:13
 */
@RestController
@RequestMapping("/api/role")
public class RoleController {
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private AuthRtypeServiceInter authRtypeServiceImpl;
    @Autowired
    private AuthRoleRtypeServiceInter authRoleRtypeServiceImpl;
    @Autowired
    private RoleParaServiceInter roleParaServiceImpl;

    /**
     * 查询当前用户所拥有的角色
     *
     * @param query
     * @return
     */
    @PostMapping("/queryByPop")
    public FarmResponseResult queryByPop(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or KEYID like ?)", FarmDbLikeModel.ALL);
        if (!FarmUserContextLoader.isLogin()) {
            throw new RuntimeException("请登录");
        }
        List<FarmRole> roles = Objects.requireNonNull(FarmUserContextLoader.getCurrentUser()).getRoles();
        if (!FarmUserContextLoader.getCurrentUser().isSuperManager()) {
            dataQuery.addRule(new WhereInRule("ID", roles.stream().map(FarmRole::getId).collect(Collectors.toSet())));
        }
        DataResult result = roleServiceImpl.searchRole(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                String roleId = (String) row.get("ID");
                int usernum = roleServiceImpl.getRoleUserNum(roleId);
                row.put("USERNUM", usernum);
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('role.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or KEYID like ?)", FarmDbLikeModel.ALL);

        if (StringUtils.isNotBlank((String) dataQuery.getRuleValue("CATEGORYID"))) {
            String ptypeId = (String) dataQuery.getRuleValue("CATEGORYID");
            dataQuery.removeRule("CATEGORYID");
            Set<String> tagids = authRtypeServiceImpl.getRoleIds(ptypeId, 100);
            dataQuery.addRule(new WhereInRule("ID", tagids));
        }

        DataResult result = roleServiceImpl.searchRole(dataQuery);

        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                String roleId = (String) row.get("ID");
                int usernum = roleServiceImpl.getRoleUserNum(roleId);
                row.put("USERNUM", usernum);
                row.put("ACTIONNUM", roleServiceImpl.getRoleActionNum(roleId));
                row.put("PTYPENUM", authRtypeServiceImpl.getRtypeNum(roleId));
                row.put("PARANUM", roleParaServiceImpl.getRoleParasNum(roleId));
            }
        });
        //刷新权限相关缓存
        {
            FarmCaches.getInstance().clearCache(FarmCacheKeys.PERMISSION_USER_KNOW_POPS);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.USER_ROLES);
            FarmCaches.getInstance().clearCache(FarmCacheKeys.LOGIN_USER);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PostMapping("/roles")
    public FarmResponseResult roles(@RequestBody DataQueryDto query) {
        List<Role> roles = roleServiceImpl.getRoles(DataQuery.getInstance().setPageSize(100));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, roles);
    }

    /**
     * 获得可用角色
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('role.ables')")
    @PostMapping("/ables")
    public FarmResponseResult queryAbles(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setPageSizeAll();
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.addRule(new DBRule("A.STATE", "1", "="));
        DataResult result = roleServiceImpl.searchRole(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result.getData());
    }

    /**
     * 保存角色权限
     *
     * @param idAndIds id为角色id，ids为设置的权限ids
     * @return
     */
    @PreAuthorize("@farmAction.has('role.setactions')")
    @PostMapping("/setactions")
    public FarmResponseResult saveAction(@Valid @RequestBody IdAndIdsDto idAndIds) {
        roleServiceImpl.saveRoleActions(idAndIds.getId(), idAndIds.getIds());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 获得角色权限
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('role.getactions')")
    @PostMapping("/getactions")
    public FarmResponseResult getActions(@RequestBody IdDto id) {
        List<String> actions = roleServiceImpl.findActions(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, actions);
    }


    /**
     * 添加数据
     *
     * @param roleDto
     * @return
     */
    @PreAuthorize("@farmAction.has('role.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody RoleDto roleDto) {
        Role role = roleServiceImpl.insertRoleEntity(FarmBeanUtils.copyProperties(roleDto, new Role()));
        if (StringUtils.isNotBlank(roleDto.getCategoryId())) {
            authRoleRtypeServiceImpl.bind(role.getId(), roleDto.getCategoryId());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, role.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param roleDto
     * @return
     */
    @PreAuthorize("@farmAction.has('role.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody RoleDto roleDto) {
        roleDto.setId(id);
        roleServiceImpl.editRoleEntity(FarmBeanUtils.copyProperties(roleDto, new Role()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('role.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        roleServiceImpl.delRole(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('role.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            roleServiceImpl.delRole(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('role.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        Role role = roleServiceImpl.getRoleById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(role, new RoleDto()));
    }
}
