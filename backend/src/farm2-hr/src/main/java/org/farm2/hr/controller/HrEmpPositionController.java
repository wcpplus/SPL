package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrEmpPosition;
import org.farm2.hr.dto.EmpAssignDto;
import org.farm2.hr.dto.EmpCorrectDto;
import org.farm2.hr.dto.EmpEndDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 员工任职（不提供标准 add/edit——任职记录只追加留痕，变动走 assign/transfer/end/correct；
 * del 为逻辑删 STATE='9'，当前有效记录禁止删除）
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrempposition")
public class HrEmpPositionController {
    @Autowired
    private HrEmpPositionServiceInter hrEmpPositionServiceImpl;

    /**
     * 条件查询（按人时间轴：USERKEY 规则 + STARTDATE DESC；按岗：POSITIONID 规则）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("STARTDATE", DBSort.SORT_TYPE.DESC));
        DataResult result = hrEmpPositionServiceImpl.searchEmpPosition(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 批量查询员工当前主岗信息（用户管理列表"岗位"列富化用；
     * 返回行 USERKEY/POSITIONID/POSITIONNAME/SERIESNAME/LEVELNAME/DUTYNAME，无主岗员工不出现）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.query')")
    @PostMapping("/currentmains")
    public FarmResponseResult getCurrentMains(@RequestBody List<String> userkeys) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, hrEmpPositionServiceImpl.getCurrentMainsInfo(userkeys));
    }

    /**
     * 超编预检（定岗/调岗保存前）：返回岗位编制、在岗数、是否超编；不写任何数据
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.query')")
    @PostMapping("/headcount-check")
    public FarmResponseResult headcountCheck(@RequestParam String positionid) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                hrEmpPositionServiceImpl.checkHeadcount(positionid));
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrEmpPosition entity = hrEmpPositionServiceImpl.getEmpPositionById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("任职记录不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * 删除任职记录（逻辑删 STATE='9'；当前有效记录禁止删除，应先结束任职）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrEmpPositionServiceImpl.delEmpPosition(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 定岗（员工当前无有效主岗；事务：插新记录+单主岗校验+汇报关系推导+默认角色补齐）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.assign')")
    @PostMapping("/assign")
    public FarmResponseResult assign(@Valid @RequestBody EmpAssignDto dto) {
        HrEmpPosition entity = hrEmpPositionServiceImpl.assign(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 调岗/晋升（结束旧主岗+开新岗，同一事务）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.transfer')")
    @PostMapping("/transfer")
    public FarmResponseResult transfer(@Valid @RequestBody EmpAssignDto dto) {
        HrEmpPosition entity = hrEmpPositionServiceImpl.transfer(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 结束任职/离职（填 ENDDATE 不插新行，同事务结束有效汇报关系）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.end')")
    @PostMapping("/end")
    public FarmResponseResult end(@Valid @RequestBody EmpEndDto dto) {
        hrEmpPositionServiceImpl.endEmpPosition(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 历史纠错（旧记录 STATE='0' 作废 + 重开一条正确记录）
     */
    @PreAuthorize("@farmAction.has('hrEmpPosition.correct')")
    @PostMapping("/correct")
    public FarmResponseResult correct(@Valid @RequestBody EmpCorrectDto dto) {
        HrEmpPosition entity = hrEmpPositionServiceImpl.correct(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }
}
