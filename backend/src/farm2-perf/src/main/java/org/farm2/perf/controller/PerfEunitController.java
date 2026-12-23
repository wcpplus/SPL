package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.perf.domain.PerfEunit;
import org.farm2.perf.dto.PerfEunitSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfEunitServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 评分单元（P2-F3；4 端点）。设计器骨架数据走 GET /api/perfproject/{id}/design。
 * 创建/编辑同一入参（创建一步填全，2026-10-26 真机拍板）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfeunit")
public class PerfEunitController {

    @Autowired
    private PerfEunitServiceInter perfEunitServiceImpl;

    /** 条件查询（DataResult 大写列；按 GROUPID 查同组单元，全量返回防 10 条静默截断） */
    @PreAuthorize("@farmAction.has('perfEunit.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setCount(false).setPageSizeAll();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfEunitServiceImpl.queryUnits(dataQuery));
    }

    /** 新建单元（一步填全：七型评价人/降级/匿名/聚合/只读回显；落同组末位） */
    @PreAuthorize("@farmAction.has('perfEunit.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfEunitSaveDto dto) {
        PerfEunit saved = perfEunitServiceImpl.addUnit(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /** 编辑单元（groupid/unitkey 锁定忽略；sortcode 非空时同组位次重排） */
    @PreAuthorize("@farmAction.has('perfEunit.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfEunitSaveDto dto) {
        perfEunitServiceImpl.editUnit(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除单元（被 SHOWUNITS 引用拒绝；物理删除，同组位次收编） */
    @PreAuthorize("@farmAction.has('perfEunit.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        perfEunitServiceImpl.deleteUnit(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }
}
