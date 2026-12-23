package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.domain.Role;
import org.farm2.base.elementplus.Icons;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.HrPositionDto;
import org.farm2.hr.dto.PositionBatchRolesDto;
import org.farm2.hr.dto.PositionCopyDto;
import org.farm2.hr.dto.PositionRolesDto;
import org.farm2.hr.dto.PositionSyncRolesDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrPositionRoleServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalOrgServiceInter;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.db.ResultDataHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 岗位
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrposition")
public class HrPositionController {
    @Autowired
    private HrPositionServiceInter hrPositionServiceImpl;
    @Autowired
    private HrEmpPositionServiceInter hrEmpPositionServiceImpl;
    @Autowired
    private HrPositionRoleServiceInter hrPositionRoleServiceImpl;
    @Autowired
    private LocalUserServiceInter localUserServiceImpl;
    @Autowired
    private LocalOrgServiceInter localOrgServiceImpl;

    /**
     * 条件查询（带 EMPNUM 在岗人数、ROLENUM 默认角色数、ORGNAME 机构名称；支持 ORGID 规则过滤）
     */
    @PreAuthorize("@farmAction.has('hrPosition.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or CODE like ?)", FarmDbLikeModel.ALL);
        DataResult result = hrPositionServiceImpl.searchPosition(dataQuery);
        //ROLENUM 一次批量统计（逐行 getByPosition 会形成页内 N+1）
        List<Map<String, Object>> rows = result.getData();
        Map<String, Integer> roleNums = rows.isEmpty() ? Map.of()
                : hrPositionRoleServiceImpl.countByPositions(
                        rows.stream().map(r -> (String) r.get("ID")).toList());
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("EMPNUM", hrEmpPositionServiceImpl.getCurrentEmpNum((String) row.get("ID")));
                row.put("ROLENUM", roleNums.getOrDefault((String) row.get("ID"), 0));
                LocalOrg org = localOrgServiceImpl.getLocalOrgById((String) row.get("ORGID"));
                row.put("ORGNAME", org == null ? "无" : org.getName());
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 机构树（逻辑同 /api/localorg/tree，追加 POSITIONCOUNT=直属岗位数（根节点例外=非删除岗位总数），排除逻辑删除；
     * 岗位数据在 farm2-hr、机构树在 farm2-auth，依赖方向决定此接口只能开在 HR 侧）
     */
    @PreAuthorize("@farmAction.has('hrPosition.query')")
    @PostMapping("/orgtree")
    public FarmResponseResult orgTree(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setPageSizeAll();
        Map<String, Integer> positionCounts = hrPositionServiceImpl.countPositionsGroupByOrg();
        Object parentid = dataQuery.getRuleValue("PARENTID");
        if (parentid == null || StringUtils.isBlank(parentid.toString())) {
            List<Map<String, Object>> list = new ArrayList<>();
            Map<String, Object> node = new HashMap<>();
            node.put("ID", "NONE");
            node.put("value", "NONE");
            node.put("icon", Icons.HomeFilled.getSvg());
            node.put("NAME", "组织机构");
            node.put("isLeaf", localOrgServiceImpl.getLocalOrgNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
            //根节点=全部岗位视图，徽标显示非删除岗位总数（与点根节点右侧列表条数一致）
            node.put("POSITIONCOUNT", positionCounts.values().stream().mapToInt(Integer::intValue).sum());
            list.add(node);
            DataResult result = new DataResult(list, 1);
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
        }
        DataResult result = localOrgServiceImpl.searchLocalOrg(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                row.put("isLeaf", localOrgServiceImpl.getLocalOrgNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
                row.put("value", row.get("ID"));
                row.put("POSITIONCOUNT", positionCounts.getOrDefault(String.valueOf(row.get("ID")), 0));
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 添加数据（GRADEID 由后端按 LEVELID 派生，不接受表单提交）
     */
    @PreAuthorize("@farmAction.has('hrPosition.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody HrPositionDto dto) {
        HrPosition entity = hrPositionServiceImpl.insertPositionEntity(FarmBeanUtils.copyProperties(dto, new HrPosition()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 修改数据
     */
    @PreAuthorize("@farmAction.has('hrPosition.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody HrPositionDto dto) {
        dto.setId(id);
        hrPositionServiceImpl.editPositionEntity(FarmBeanUtils.copyProperties(dto, new HrPosition()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据（逻辑删除 + 引用保护 + 级联逻辑删默认角色映射）
     */
    @PreAuthorize("@farmAction.has('hrPosition.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrPositionServiceImpl.delPosition(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量复制岗位到目标机构（整批事务：新 ID/新编码、状态一律启用、SORTCODE 追加目标机构末尾、
     * 职等照常按职级派生；默认角色随岗复制，任职记录不复制）
     */
    @PreAuthorize("@farmAction.has('hrPosition.add')")
    @PostMapping("/copy")
    public FarmResponseResult copySubmit(@Valid @RequestBody PositionCopyDto dto) {
        List<HrPosition> positions = hrPositionServiceImpl.copyPositions(dto.getIds(), dto.getOrgid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, positions.size());
    }

    /**
     * 批量删除数据
     */
    @PreAuthorize("@farmAction.has('hrPosition.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            hrPositionServiceImpl.delPosition(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrPosition.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrPosition entity = hrPositionServiceImpl.getPositionById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("岗位不存在:?", id));
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(entity, new HrPositionDto()));
    }

    /**
     * 岗位当前在岗人员（在岗人数弹窗展示用，含员工姓名；口径=STATE'1'且ENDDATE'NONE'，与 EMPNUM 一致）
     */
    @PreAuthorize("@farmAction.has('hrPosition.emps')")
    @GetMapping("/{id}/emps")
    public FarmResponseResult getCurrentEmps(@PathVariable String id) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (HrEmpPosition emp : hrEmpPositionServiceImpl.getCurrentByPosition(id)) {
            Map<String, Object> row = new HashMap<>();
            row.put("ID", emp.getId());
            row.put("USERKEY", emp.getUserkey());
            LocalUser user = localUserServiceImpl.getLocalUserByLoginName(emp.getUserkey());
            row.put("USERNAME", user == null ? emp.getUserkey() : user.getName());
            row.put("ISMAIN", emp.getIsmain());
            row.put("STARTDATE", emp.getStartdate());
            row.put("CHANGETYPE", emp.getChangetype());
            row.put("NOTE", emp.getNote());
            rows.add(row);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rows);
    }

    /**
     * 查询岗位默认角色（回显用，含 KEYID/NAME）
     */
    @PreAuthorize("@farmAction.has('hrPosition.getRoles')")
    @GetMapping("/{id}/roles")
    public FarmResponseResult getRoles(@PathVariable String id) {
        List<Role> roles = hrPositionServiceImpl.getDefaultRoles(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, roles);
    }

    /**
     * 保存岗位默认角色（入参角色 KEYID 列表，全量替换语义）
     */
    @PreAuthorize("@farmAction.has('hrPosition.setRoles')")
    @PutMapping("/{id}/roles")
    public FarmResponseResult setRoles(@PathVariable String id, @RequestBody PositionRolesDto dto) {
        hrPositionServiceImpl.saveDefaultRoles(id, dto.getRoleKeyids());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量设置岗位默认角色（整批事务）：mode=replace（默认）全量替换，空角色列表=批量清空；
     * mode=fill 增量追加（保留现有默认角色，只插缺失项，空列表报错）。
     * 只影响岗位默认配置，不直接改动在岗用户已有角色，需同步到人另调 /roles/sync
     */
    @PreAuthorize("@farmAction.has('hrPosition.setRoles')")
    @PostMapping("/roles/batch")
    public FarmResponseResult batchSetRoles(@Valid @RequestBody PositionBatchRolesDto dto) {
        int count = hrPositionServiceImpl.batchSaveDefaultRoles(dto.getPositionIds(), dto.getRoleKeyids(), dto.getMode());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, count);
    }

    /**
     * 批量同步默认角色到在岗用户（多选岗位按用户聚合：同一用户应得角色=所属选中岗位默认角色并集；
     * mode=replace 清空用户全部角色后写入并集/fill 只补缺；dryRun=true 只返回计划不执行，前端预览确认后再真执行）
     */
    @PreAuthorize("@farmAction.has('hrPosition.setRoles')")
    @PostMapping("/roles/sync")
    public FarmResponseResult syncRoles(@Valid @RequestBody PositionSyncRolesDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                hrPositionServiceImpl.syncRolesToEmps(dto.getPositionIds(), dto.getMode(), dto.isDryRun()));
    }
}
