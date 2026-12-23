package org.farm2.perf.controller;

import org.farm2.base.dto.DoSortDto;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.domain.PerfItype;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfItypeServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 指标分类（树形；指标管理页左树）
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfitype")
public class PerfItypeController {

    @Autowired
    private PerfItypeServiceInter perfItypeServiceImpl;

    /**
     * 条件查询（分页；默认 SORTCODE ASC，关键字框映射 NAME 模糊）
     */
    @PreAuthorize("@farmAction.has('perfItype.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = perfItypeServiceImpl.searchPerfItype(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * [tree] 查询分类树（懒加载：无 PARENTID 规则返回虚拟根；节点带 INDICATORCOUNT 指标数徽标）
     */
    @PreAuthorize("@farmAction.has('perfItype.query')")
    @PostMapping("/tree")
    public FarmResponseResult tree(@RequestBody DataQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfItypeServiceImpl.getTreeData(DataQuery.getInstance(query)));
    }

    /**
     * 全量分类扁平行（指标表单"分类归属"全量树多选数据源：ID/PARENTID/NAME/SORTCODE，DataResult 大写列）。
     * 不用懒加载 /tree——懒加载未展开层不在树 store 中，勾选回显不可靠（角色权限树 alltree 同先例）。
     */
    @PreAuthorize("@farmAction.has('perfItype.query')")
    @PostMapping("/map")
    public FarmResponseResult map() {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PerfItype t : perfItypeServiceImpl.getAllEnabled()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ID", t.getId());
            row.put("PARENTID", t.getParentid());
            row.put("NAME", t.getName());
            row.put("SORTCODE", t.getSortcode());
            rows.add(row);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new DataResult(rows, rows.size()));
    }

    /**
     * 新建分类（sortcode ≥1 指定位次，0/缺省追加同级末尾）
     */
    @PreAuthorize("@farmAction.has('perfItype.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@RequestBody PerfItype entity) {
        PerfItype saved = perfItypeServiceImpl.insertPerfItype(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(saved.getId()));
    }

    /**
     * 修改分类（白名单 name/note/sortcode；parentid 由 /move 维护）
     */
    @PreAuthorize("@farmAction.has('perfItype.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @RequestBody PerfItype entity) {
        entity.setId(id);
        perfItypeServiceImpl.editPerfItype(entity);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除分类（有子分类/被指标归属引用拒绝，物理删除）
     */
    @PreAuthorize("@farmAction.has('perfItype.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfItypeServiceImpl.delPerfItype(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 批量删除分类（逐条删除，任一被保护拒绝即中止，已删不回滚）
     */
    @PreAuthorize("@farmAction.has('perfItype.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfItypeServiceImpl.delPerfItype(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 分类详情（实体 JSON，字段小驼峰）
     */
    @PreAuthorize("@farmAction.has('perfItype.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfItype entity = perfItypeServiceImpl.getPerfItypeById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("指标分类不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity);
    }

    /**
     * [tree] 移动分类节点（ids=被移动节点，id=目标父节点 NONE=顶级；禁止移入自身子孙）
     */
    @PreAuthorize("@farmAction.has('perfItype.move')")
    @PostMapping("/move")
    public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
        perfItypeServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * [tree] 单节点精确排序（插入同级第 sort 位，其余连续重排）
     */
    @PreAuthorize("@farmAction.has('perfItype.move')")
    @PostMapping("/doSort")
    public FarmResponseResult doSort(@RequestBody DoSortDto sortDto) {
        perfItypeServiceImpl.doSort(sortDto.getId(), sortDto.getParentId(), sortDto.getSort());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * [tree] 按 ids 顺序重排 SORTCODE（以首节点位次为起点连续编号）
     */
    @PreAuthorize("@farmAction.has('perfItype.autosort')")
    @PostMapping("/autosort")
    public FarmResponseResult autoSortSubmit(@RequestBody List<String> ids) {
        perfItypeServiceImpl.autoSort(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
