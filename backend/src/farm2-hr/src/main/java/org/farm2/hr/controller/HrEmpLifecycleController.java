package org.farm2.hr.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrEmpLifecycle;
import org.farm2.hr.dto.LifecycleCorrectDto;
import org.farm2.hr.dto.LifecycleLeaveDto;
import org.farm2.hr.dto.LifecycleOnboardDto;
import org.farm2.hr.dto.LifecycleRegularizeDto;
import org.farm2.hr.service.HrEmpLifecycleServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 员工生命周期（手工办理入口；任职/账号动作由服务层编排；
 * del 为逻辑删 STATE='9'，存在后续记录时拒删）
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hremplifecycle")
public class HrEmpLifecycleController {
    @Autowired
    private HrEmpLifecycleServiceInter hrEmpLifecycleServiceImpl;

    /**
     * 条件查询（按人时间轴：USERKEY 规则 + EVENTDATE DESC）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("EVENTDATE", DBSort.SORT_TYPE.DESC));
        DataResult result = hrEmpLifecycleServiceImpl.searchLifecycle(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 批量查询员工当前生命周期状态（用户管理列表"员工状态"列富化用；
     * 返回行 USERKEY/EVENT/EVENTDATE/STATUSCODE，无生命周期记录的员工不出现）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.query')")
    @PostMapping("/currentstates")
    public FarmResponseResult getCurrentStates(@RequestBody List<String> userkeys) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, hrEmpLifecycleServiceImpl.getCurrentStates(userkeys));
    }

    /**
     * 数据浏览
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrEmpLifecycle entity = hrEmpLifecycleServiceImpl.getLifecycleById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("生命周期记录不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * 删除（逻辑删 STATE='9'；存在后续生命周期记录时拒删）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        hrEmpLifecycleServiceImpl.delLifecycle(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 入职办理（写入职事件；可带岗位同事务定岗；停用账号恢复启用）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.onboard')")
    @PostMapping("/onboard")
    public FarmResponseResult onboard(@Valid @RequestBody LifecycleOnboardDto dto) {
        HrEmpLifecycle entity = hrEmpLifecycleServiceImpl.onboard(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 转正办理（写转正事件，需有有效主岗）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.regularize')")
    @PostMapping("/regularize")
    public FarmResponseResult regularize(@Valid @RequestBody LifecycleRegularizeDto dto) {
        HrEmpLifecycle entity = hrEmpLifecycleServiceImpl.regularize(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 离职/退休办理（结束任职与汇报关系 + 停用账号 + 写离职/退休事件，同一事务）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.leave')")
    @PostMapping("/leave")
    public FarmResponseResult leave(@Valid @RequestBody LifecycleLeaveDto dto) {
        HrEmpLifecycle entity = hrEmpLifecycleServiceImpl.leave(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 清空用户全部 HR 业务数据（任职/汇报/生命周期物理删除 + 角色绑定删除；
     * 账号状态与所属机构不动，PURGE 事件留痕；不可恢复）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.purge')")
    @PostMapping("/purge")
    public FarmResponseResult purge(@RequestBody IdDto userkey) {
        hrEmpLifecycleServiceImpl.purge(userkey.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 纠错（旧记录 STATE='0' 作废 + 重开正确记录，不级联任职/汇报）
     */
    @PreAuthorize("@farmAction.has('hrEmpLifecycle.correct')")
    @PostMapping("/correct")
    public FarmResponseResult correct(@Valid @RequestBody LifecycleCorrectDto dto) {
        HrEmpLifecycle entity = hrEmpLifecycleServiceImpl.correct(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }
}
