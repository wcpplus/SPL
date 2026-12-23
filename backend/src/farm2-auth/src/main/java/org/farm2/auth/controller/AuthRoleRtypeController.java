package org.farm2.auth.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.AuthRtype;
import org.farm2.auth.domain.Role;
import org.farm2.auth.service.AuthRtypeServiceInter;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.auth.service.UserRoleServiceInter;
import org.farm2.base.elementplus.Icons;
import org.farm2.auth.domain.AuthRoleRtype;
import org.farm2.auth.dto.AuthRoleRtypeDto;
import org.farm2.auth.service.AuthRoleRtypeServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.bean.FarmBeanUtils;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 角色类别关系
 *
 * @author cbtg自动生成  2025-10-29 11:56:43
 */
@RestController
@RequestMapping("/api/authrolertype")
public class AuthRoleRtypeController {
    @Autowired
    private AuthRoleRtypeServiceInter authRoleRtypeServiceImpl;
    @Autowired
    private RoleServiceInter roleServiceImpl;
    @Autowired
    private UserRoleServiceInter userRoleServiceImpl;
    @Autowired
    private AuthRtypeServiceInter authRtypeServiceImpl;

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
        if (StringUtils.isNotBlank((String) dataQuery.getRuleValue("ROLEIDS"))) {
            String roleIds = ((String) dataQuery.getRuleValue("ROLEIDS")).replace("-", ",");
            dataQuery.addRule(new WhereInRule("ROLEID", FarmStringUtils.splitString(roleIds).stream().collect(Collectors.toSet())));
            dataQuery.removeRule("ROLEIDS");
        }
        dataQuery.addDefaultSort(new DBSort("ROLEID", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = authRoleRtypeServiceImpl.searchAuthRoleRtype(dataQuery);
        result.runDataHandle((node) -> {
            String roleId = (String) node.get("ROLEID");
            String ptypeId = (String) node.get("RTYPEID");
            Role role = roleServiceImpl.getRoleById(roleId);
            AuthRtype ptype = authRtypeServiceImpl.getAuthRtypeById(ptypeId);
            node.put("ROLE", role != null ? role.getName() : "已失效");
            node.put("RTYPE", ptype != null ? ptype.getName() : "已失效");
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('authRoleRtype.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = authRoleRtypeServiceImpl.searchAuthRoleRtype(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", authRoleRtypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return

     @PreAuthorize("@farmAction.has('authRoleRtype.query')")
     @PostMapping("/tree") public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setPageSizeAll();
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     Object parentid = dataQuery.getRuleValue("PARENTID");
     if (parentid == null || StringUtils.isBlank(parentid.toString())) {
     List<Map<String, Object>> list = new ArrayList<>();
     Map<String, Object> node = new HashMap<>();
     node.put("ID", "NONE");
     node.put("value", "NONE");
     node.put("ICON", Icons.HomeFilled.getSvg());
     node.put("NAME", "角色类别关系");
     node.put("isLeaf", authRoleRtypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = authRoleRtypeServiceImpl.searchAuthRoleRtype(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", authRoleRtypeServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     row.put("value", row.get("ID"));
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return

     @PreAuthorize("@farmAction.has('authRoleRtype.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     authRoleRtypeServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('authRoleRtype.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     authRoleRtypeServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('role.query')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody IdAndIdsDto ids) {
        for (String roleId : ids.getIds()) {
            authRoleRtypeServiceImpl.bind(roleId,ids.getId());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 修改数据
     *
     * @param id
     * @param authRoleRtypeDto
     * @return
     */
    @PreAuthorize("@farmAction.has('role.query')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AuthRoleRtypeDto authRoleRtypeDto) {
        authRoleRtypeDto.setId(id);
        authRoleRtypeServiceImpl.editAuthRoleRtypeEntity(FarmBeanUtils.copyProperties(authRoleRtypeDto, new AuthRoleRtype()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('role.query')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        authRoleRtypeServiceImpl.delAuthRoleRtype(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('role.query')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            authRoleRtypeServiceImpl.delAuthRoleRtype(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('authRoleRtype.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AuthRoleRtype authRoleRtype = authRoleRtypeServiceImpl.getAuthRoleRtypeById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(authRoleRtype, new AuthRoleRtypeDto()));
    }
}
