package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.dto.PerfGroupAddDto;
import org.farm2.perf.dto.PerfGroupEditDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfGroupServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 项目内分组（P2-F2 设计器组树；5 端点）。
 * 查询走 GET /api/perfproject/{id}/design（骨架）与 GET /tree（移动目标树）。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfgroup")
public class PerfGroupController {

    @Autowired
    private PerfGroupServiceInter perfGroupServiceImpl;

    /** 组树扁平行（大写列 DataResult；全量，单项目量小不分页） */
    @PreAuthorize("@farmAction.has('perfGroup.query')")
    @GetMapping("/tree")
    public FarmResponseResult tree(@RequestParam("projectId") String projectId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfGroupServiceImpl.getTreeData(projectId));
    }

    /** 新建组（结构操作小窗即时保存） */
    @PreAuthorize("@farmAction.has('perfGroup.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody PerfGroupAddDto dto) {
        PerfGroup saved = perfGroupServiceImpl.addGroup(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /** 面板编辑（白名单 name/weight/maxscore/initscore；根组 WEIGHT 服务端强制 NULL） */
    @PreAuthorize("@farmAction.has('perfGroup.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult edit(@PathVariable String id, @Valid @RequestBody PerfGroupEditDto dto) {
        perfGroupServiceImpl.editGroup(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除组（根组不可删；有子组拒绝，物理删除） */
    @PreAuthorize("@farmAction.has('perfGroup.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult del(@PathVariable String id) {
        perfGroupServiceImpl.deleteGroup(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 移动组（ids=被移动组，id=目标聚合组；同项目作用域、防环、落末位、TREECODE 重建） */
    @PreAuthorize("@farmAction.has('perfGroup.move')")
    @PutMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        perfGroupServiceImpl.moveGroup(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
