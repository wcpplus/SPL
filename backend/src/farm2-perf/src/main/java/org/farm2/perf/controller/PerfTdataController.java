package org.farm2.perf.controller;

import org.farm2.perf.dto.PerfTdataDto;
import org.farm2.perf.service.PerfTdataServiceInter;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 测试数据域（P3-F6a 编辑现场测试体系，详设 §2.3）：套 CRUD/切换启用/人档案/参数值/组级
 * DATAJSON。管理入口长在组编辑绿卡内（无独立后台页），全部门控 perfProject.edit——
 * 测试数据即项目编辑能力的一部分，不单设权限点。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftdata")
public class PerfTdataController {

    @Autowired
    private PerfTdataServiceInter perfTdataServiceImpl;
    @Autowired
    private org.farm2.perf.service.impl.PerfTdataExtractService perfTdataExtractService;

    /** 项目内全部套（套排序；卡内单选启用的数据源） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @GetMapping("/list")
    public FarmResponseResult list(@RequestParam String projectId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.listByProject(projectId));
    }

    /** 新建套（不自动启用） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping
    public FarmResponseResult create(@RequestBody PerfTdataDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.createSet(dto.getProjectId(), dto.getSetName()));
    }

    /** 改套名 */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult rename(@PathVariable String id, @RequestBody PerfTdataDto dto) {
        perfTdataServiceImpl.renameSet(id, dto.getSetName());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 删套（级联组级行；删的是启用套则项目回到"未启用任何套"） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delete(@PathVariable String id) {
        perfTdataServiceImpl.deleteSet(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 切换启用套（项目级全局语义，影响所有组取数） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}/active")
    public FarmResponseResult switchActive(@PathVariable String id) {
        perfTdataServiceImpl.switchActive(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 套级被评人档案（含事件/等次参数行） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @GetMapping("/{id}/persons")
    public FarmResponseResult getPersons(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.getPersons(id));
    }

    /** 保存人档案（删除的被评人级联清其全部票与引用分；renameFrom=单人改名级联迁移数据键） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}/persons")
    public FarmResponseResult savePersons(@PathVariable String id, @RequestBody PerfTdataDto dto) {
        perfTdataServiceImpl.savePersons(id, dto.getPersonsJson(), dto.getRenameFrom());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 套级引用参数值 {paramKey:分} */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @GetMapping("/{id}/params")
    public FarmResponseResult getParams(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.getParams(id));
    }

    /** 保存套级参数值 */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}/params")
    public FarmResponseResult saveParams(@PathVariable String id, @RequestBody PerfTdataDto dto) {
        perfTdataServiceImpl.saveParams(id, dto.getParamValsJson());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 组级测试数据 DATAJSON（评价组 tickets / 引用组 refScores） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @GetMapping("/{id}/groupdata/{groupId}")
    public FarmResponseResult getGroupData(@PathVariable String id, @PathVariable String groupId) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.getGroupData(id, groupId));
    }

    /** 保存组级 DATAJSON（形状校验+票查重+被评人自动建档） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PutMapping("/{id}/groupdata/{groupId}")
    public FarmResponseResult saveGroupData(@PathVariable String id, @PathVariable String groupId,
                                            @RequestBody PerfTdataDto dto) {
        perfTdataServiceImpl.saveGroupData(id, groupId, dto.getDataJson());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
    }

    /** 套摘要（绿卡常显：被评人数/有数据的组） */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @GetMapping("/{id}/summary")
    public FarmResponseResult summary(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataServiceImpl.summary(id));
    }

    /**
     * F7-S4 试算模拟取数（不落库）：测试抽屉对 7 型单元按选定日期范围从数据池实时取数，
     * 与生产运行期共用 ExtractionValueCollector 口径，结果回传供试算窗展示，人工确认后才随组数据落库。
     */
    @PreAuthorize("@farmAction.has('perfProject.edit')")
    @PostMapping("/extract")
    public FarmResponseResult extract(@RequestBody org.farm2.perf.dto.tdata.PerfTdataExtractDto dto) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfTdataExtractService.extract(dto));
    }
}
