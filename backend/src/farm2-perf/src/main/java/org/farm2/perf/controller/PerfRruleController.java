package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.PerfRruleSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfRruleServiceInter;
import org.farm2.perf.service.impl.PerfRuleRunService;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 结果运用规则（P2-F7，仅项目级；P2 只配置，P5 结果执行时才发射事件）。
 * 动作事件目录复用现成 POST /eventlog/cascade（事件消息模块端点），本控制器不另开端点。
 * R4b 增 GET /runs 结果执行记录查询（点码 134，与规则配置点码隔离）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfrrule")
public class PerfRruleController {

    @Autowired
    private PerfRruleServiceInter service;

    @Autowired
    private PerfRuleRunService ruleRunService;

    @Autowired
    private org.farm2.perf.service.impl.PerfRrunDispatchService rrunDispatchService;

    /**
     * R4b 结果执行记录分页（点码 134 perfRrule.runQuery）：JOIN 考核表/周期表取姓名与周期名。
     * 过滤条件只落 A 表列（CYCLEID/RSTATE/ACTIONTYPE），服务端补骨架闸 STATE='1' 与默认排序。
     */
    @PreAuthorize("@farmAction.has('perfRrule.runQuery')")
    @GetMapping("/runs")
    public FarmResponseResult runs(@RequestParam(required = false) String cycleId,
                                   @RequestParam(required = false) String rstate,
                                   @RequestParam(required = false) String actionType,
                                   @RequestParam(defaultValue = "1") Integer page,
                                   @RequestParam(required = false) Integer pagesize) {
        DataQuery query = DataQuery.getInstance();
        query.addRule(new SqlRule(" and A.STATE = ?", "1"));
        if (StringUtils.isNotBlank(cycleId)) {
            query.addRule(new SqlRule(" and A.CYCLEID = ?", cycleId.trim()));
        }
        if (StringUtils.isNotBlank(rstate)) {
            query.addRule(new SqlRule(" and A.RSTATE = ?", rstate.trim()));
        }
        if (StringUtils.isNotBlank(actionType)) {
            query.addRule(new SqlRule(" and A.ACTIONTYPE = ?", actionType.trim()));
        }
        if (page != null && page > 0) {
            query.setPage(page);
        }
        if (pagesize != null && pagesize > 0) {
            query.setPageSize(pagesize);
        }
        query.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        query.addSort(new DBSort("A.ID", DBSort.SORT_TYPE.DESC));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                (Object) ruleRunService.queryRuns(query));
    }

    /**
     * R4c 手工重试（点码 135 perfRrule.runRetry）：仅待人工（RSTATE=3）记录可重试。
     * 三段事务（认领 3→1／无事务发射／回写 2 或 3），同 EXECKEY 幂等、ATTEMPTS 累加。
     * data=true 表示重试后成功发射；false 表示重试后仍被拒（原因落该记录 LASTERROR，仍为待人工）。
     */
    @PreAuthorize("@farmAction.has('perfRrule.runRetry')")
    @PostMapping("/runs/{id}/retry")
    public FarmResponseResult retryRun(@PathVariable String id) {
        boolean emitted = rrunDispatchService.retry(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, (Object) emitted);
    }

    /** 项目内全部规则（位次升序） */
    @PreAuthorize("@farmAction.has('perfRrule.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody RruleQueryDto query) {
        List<PerfRrule> rows = service.listByProject(query.projectid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rows);
    }

    @PreAuthorize("@farmAction.has('perfRrule.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfRruleSaveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, service.addRow(dto).getId());
    }

    @PreAuthorize("@farmAction.has('perfRrule.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfRruleSaveDto dto) {
        service.editRow(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('perfRrule.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        service.deleteRow(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 局部查询入参（仅按项目） */
    public record RruleQueryDto(String projectid) {
    }
}
