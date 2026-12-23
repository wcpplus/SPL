package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.perf.domain.PerfRaterGroup;
import org.farm2.perf.dto.PerfRaterGroupSaveDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfRaterGroupServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 360 评价人组（P4-F1，项目级资源；6 型评分单元按 ID 引用）。
 * 权限归考核项目设计器（perfProject.query/edit；第四窗同径，详设 §十一）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfratergroup")
public class PerfRaterGroupController {

    @Autowired
    private PerfRaterGroupServiceInter service;

    /** 项目内全部评价人组（位次升序） */
    @PreAuthorize("@farmAction.has('perfProject.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody RaterGroupQueryDto query) {
        List<PerfRaterGroup> rows = service.listByProject(query.projectid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, rows);
    }

    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfRaterGroupSaveDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, service.addGroup(dto).getId());
    }

    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfRaterGroupSaveDto dto) {
        service.editGroup(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        service.deleteGroup(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 局部查询入参（仅按项目） */
    public record RaterGroupQueryDto(String projectid) {
    }
}
