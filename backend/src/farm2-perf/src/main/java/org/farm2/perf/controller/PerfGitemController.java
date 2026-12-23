package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.perf.domain.PerfGitem;
import org.farm2.perf.dto.PerfGitemSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfGitemServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 挂接指标（P2-F4a；5 端点）。设计器骨架数据走 GET /api/perfproject/{id}/design。
 * 创建/编辑同一入参（同一配置抽屉，2026-10-26 拍板）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfgitem")
public class PerfGitemController {

    @Autowired
    private PerfGitemServiceInter perfGitemServiceImpl;

    /** 条件查询（DataResult 大写列；按 GROUPID 查同组挂接，全量返回防 10 条静默截断） */
    @PreAuthorize("@farmAction.has('perfGitem.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setCount(false).setPageSizeAll();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfGitemServiceImpl.queryItems(dataQuery));
    }

    /** 配置抽屉开窗数据（挂接行+指标最新 values/options，鲜活比对用，P2-24） */
    @PreAuthorize("@farmAction.has('perfGitem.query')")
    @GetMapping("/{id}/detail")
    public FarmResponseResult detail(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfGitemServiceImpl.getDetail(id));
    }

    /** 新建挂接（仅可挂 STATE=1 指标；同组同指标唯一；落同组末位） */
    @PreAuthorize("@farmAction.has('perfGitem.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfGitemSaveDto dto) {
        PerfGitem saved = perfGitemServiceImpl.addItem(dto);
        //IdResult 包装避 String 重载吞 data（全绩效控制器统一范式）
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /** 编辑挂接（groupid/indid 锁定忽略；sortcode 非空时同组位次重排） */
    @PreAuthorize("@farmAction.has('perfGitem.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfGitemSaveDto dto) {
        perfGitemServiceImpl.editItem(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除挂接（物理删除，同组位次收编；RATABLEJSON 键清理随 F4b 接线） */
    @PreAuthorize("@farmAction.has('perfGitem.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        perfGitemServiceImpl.deleteItem(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }
}
