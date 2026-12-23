package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.dto.PerfRefprojectSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfRefprojectServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 引用组引用项目行（P2-F3.5 骨架，求值在 P4）。
 * 行是引用组（GROUPTYPE=3）的配置，权限复用 perfGroup.*（不新增权限点）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfgroupref")
public class PerfRefprojectController {

    @Autowired
    private PerfRefprojectServiceInter service;

    /** 组内全部行（/design 也带全项目行；此端点供局部刷新） */
    @PreAuthorize("@farmAction.has('perfGroup.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody GroupRefQueryDto query) {
        List<PerfGroupRefproject> rows = service.listByGroup(query.groupid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rows);
    }

    @PreAuthorize("@farmAction.has('perfGroup.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfRefprojectSaveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, service.addRow(dto).getId());
    }

    @PreAuthorize("@farmAction.has('perfGroup.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfRefprojectSaveDto dto) {
        service.editRow(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('perfGroup.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        service.deleteRow(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 局部查询入参（仅按组） */
    public record GroupRefQueryDto(String groupid) {
    }
}
