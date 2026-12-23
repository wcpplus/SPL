package org.farm2.auth.controller;

import jakarta.validation.Valid;
import org.farm2.auth.domain.UserRole;
import org.farm2.auth.dto.UserRoleDto;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户角色
 *
 * @author cbtg自动生成  2025-5-10 22:11:54
 */
@RestController
@RequestMapping("/api/userrole")
public class UserRoleController {
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;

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
        // dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (USERKEY like ? or B.NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = userRoleServiceImpl.searchUserRole(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据
     *
     * @param roleUserids
     * @return
     */
    @PreAuthorize("@farmAction.has('role.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody IdAndIdsDto roleUserids) {
        roleServiceImpl.saveRoleUser(roleUserids.getIds(), roleUserids.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改数据
     *
     * @param id
     * @param userRoleDto
     * @return
     */
    @PreAuthorize("@farmAction.has('role.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody UserRoleDto userRoleDto) {
        userRoleDto.setId(id);
        userRoleServiceImpl.editUserRoleEntity(FarmBeanUtils.copyProperties(userRoleDto, new UserRole()));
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
        userRoleServiceImpl.delUserRole(id);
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
            userRoleServiceImpl.delUserRole(id);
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
        UserRole userRole = userRoleServiceImpl.getUserRoleById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(userRole, new UserRoleDto()));
    }
}
