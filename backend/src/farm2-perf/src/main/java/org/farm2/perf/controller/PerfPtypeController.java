package org.farm2.perf.controller;

import org.apache.commons.lang3.StringUtils;
import org.farm2.base.dto.DoSortDto;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.domain.PerfPtype;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfPtypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 考核项目分类（树形；考核项目页左树）。蓝本=perf_itype。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfptype")
public class PerfPtypeController {

    @Autowired
    private PerfPtypeServiceInter perfPtypeServiceImpl;

    /**
     * 条件查询（分页；默认 SORTCODE ASC，关键字框映射 NAME 模糊）
     */
    @PreAuthorize("@farmAction.has('perfPtype.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = perfPtypeServiceImpl.searchPerfPtype(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * [tree] 查询分类树（懒加载：无 PARENTID 规则返回虚拟根；节点带 PROJECTCOUNT 项目数徽标）
     */
    @PreAuthorize("@farmAction.has('perfPtype.query')")
    @PostMapping("/tree")
    public FarmResponseResult tree(@RequestBody DataQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfPtypeServiceImpl.getTreeData(DataQuery.getInstance(query)));
    }

    /**
     * 祖先链含自身（项目抽屉分类 lazy el-tree-select 编辑回显展开用，蓝本 flowcategory/path）
     */
    @PreAuthorize("@farmAction.has('perfPtype.query')")
    @PostMapping("/path")
    public FarmResponseResult path(@RequestBody IdDto idDto) {
        if (idDto == null || StringUtils.isBlank(idDto.getId())) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, List.of());
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfPtypeServiceImpl.getPath(idDto.getId()));
    }

    /**
     * 新建分类（sortcode ≥1 指定位次，0/缺省追加同级末尾）
     */
    @PreAuthorize("@farmAction.has('perfPtype.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@RequestBody PerfPtype entity) {
        PerfPtype saved = perfPtypeServiceImpl.insertPerfPtype(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /**
     * 修改分类（白名单 name/note/sortcode；parentid 由 /move 维护）
     */
    @PreAuthorize("@farmAction.has('perfPtype.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @RequestBody PerfPtype entity) {
        entity.setId(id);
        perfPtypeServiceImpl.editPerfPtype(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除分类（有子分类或其下存在项目时拒绝，物理删除）
     */
    @PreAuthorize("@farmAction.has('perfPtype.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfPtypeServiceImpl.delPerfPtype(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 批量删除分类（逐条删除，任一被保护拒绝即中止，已删不回滚）
     */
    @PreAuthorize("@farmAction.has('perfPtype.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfPtypeServiceImpl.delPerfPtype(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 分类详情（实体 JSON，字段小驼峰）
     */
    @PreAuthorize("@farmAction.has('perfPtype.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfPtype entity = perfPtypeServiceImpl.getPerfPtypeById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("项目分类不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * [tree] 移动分类节点（ids=被移动节点，id=目标父节点 NONE=顶级；禁止移入自身子孙）
     */
    @PreAuthorize("@farmAction.has('perfPtype.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        perfPtypeServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * [tree] 单节点精确排序（插入同级第 sort 位，其余连续重排；权限复用 move）
     */
    @PreAuthorize("@farmAction.has('perfPtype.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        perfPtypeServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * [tree] 按 ids 顺序重排 SORTCODE（以首节点位次为起点连续编号）
     */
    @PreAuthorize("@farmAction.has('perfPtype.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autoSortSubmit(@RequestBody List<String> ids) {
        perfPtypeServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
