package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.PerfBatchItypeDto;
import org.farm2.perf.dto.PerfIndicatorDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfIndicatorServiceInter;
import org.farm2.perf.utils.PerfItypeConstants;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 指标库（指标管理页右侧列表 + 指标表单；R15 目标页"绑定指标"抽屉复用 /byTarget）
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfindicator")
public class PerfIndicatorController {

    @Autowired
    private PerfIndicatorServiceInter perfIndicatorServiceImpl;
    @Autowired
    private PerfTargetDao perfTargetDao;

    /**
     * 条件查询（分页；默认 CTIME DESC；关键字映射 NAME/INDKEY；TYPEID 经 rel EXISTS 过滤）
     */
    @PreAuthorize("@farmAction.has('perfIndicator.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ? or INDKEY like ?)", FarmDbLikeModel.ALL);
        transformTypeidRule(dataQuery);
        transformValuetypeRule(dataQuery);
        DataResult result = perfIndicatorServiceImpl.searchPerfIndicator(dataQuery);
        enrichBindName(result);
        enrichRefCount(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 指标的引用方案清单（指标管理"方案引用"列弹窗）：有效挂接（perf_gitem STATE='1'）按方案分组，
     * 含发布态与涉及评价组；无引用返空表。权限复用查询点，不新增权限项。
     */
    @PreAuthorize("@farmAction.has('perfIndicator.query')")
    @GetMapping("/{id}/refprojects")
    public FarmResponseResult refProjects(@PathVariable String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                perfIndicatorServiceImpl.listRefProjects(id));
    }

    /**
     * 目标已绑指标（R15 目标页"绑定指标"抽屉）：强制 TARGETID 规则，返回与 /query 同构的 DataResult 行
     */
    @PreAuthorize("@farmAction.has('perfIndicator.query')")
    @GetMapping("/byTarget")
    public FarmResponseResult byTarget(@RequestParam("targetId") String targetId) {
        if (targetId == null || targetId.isBlank()) {
            throw new RuntimeException("targetId 不能为空");
        }
        DataQuery dataQuery = DataQuery.getInstance();
        dataQuery.addRule(new DBRule("TARGETID", targetId, "="));
        dataQuery.addRule(new DBRule("STATE", "9", "<>"));
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        //抽屉全量列表：默认 pageSize=10 会静默拼 LIMIT 截断（DataQuery 分页坑），必须显式全量
        dataQuery.setCount(false);
        dataQuery.setPageSizeAll();
        transformValuetypeRule(dataQuery);
        DataResult result = perfIndicatorServiceImpl.searchPerfIndicator(dataQuery);
        enrichBindName(result);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * TYPEID 规则（非主表列）→ 参数化 EXISTS 子查询（蓝本=PerfTargetController TAGS 转换）。
     * 语义=直属归属 rel（不累计子孙分类），EXISTS 不产生重复行，data/count 同 where，分页 total 正确。
     */
    private void transformTypeidRule(DataQuery dataQuery) {
        if (dataQuery.getRules() == null) {
            return;
        }
        DBRule typeidRule = null;
        for (QueryRule rule : dataQuery.getRules()) {
            if (rule instanceof DBRule dbrule && "TYPEID".equals(dbrule.getKey()) && dbrule.getValue() != null
                    && !dbrule.getValue().toString().isBlank()
                    && !"NONE".equals(dbrule.getValue().toString())) {
                typeidRule = dbrule;
                break;
            }
        }
        if (typeidRule == null) {
            return;
        }
        dataQuery.getRules().remove(typeidRule);
        String typeId = typeidRule.getValue().toString();
        if (PerfItypeConstants.UNCATEGORIZED_ID.equals(typeId)) {
            //「未分类」虚拟节点：有效指标无任何有效 rel 归属（NOT EXISTS 与树徽标计数同源）
            dataQuery.addRule(new SqlRule(
                    "and not exists (select 1 from PERF_ITYPE_REL R where R.INDID = A.ID"
                            + " and R.STATE <> '9')",
                    List.of()));
            return;
        }
        dataQuery.addRule(new SqlRule(
                "and exists (select 1 from PERF_ITYPE_REL R where R.INDID = A.ID and R.TYPEID = ?"
                        + " and R.STATE <> '9')",
                List.of(typeId)));
    }

    /**
     * VALUETYPE 规则（R23 起不在主表，在 perf_ivalue）→ 参数化 EXISTS 子查询（同 TYPEID 改写蓝本）。
     * 命中任一值即匹配（多值指标含该类型）；类型码白名单防非法值；重复键直接拒绝
     *（只改写第一条会让残留规则落成主表 A.VALUETYPE 未知列 500，2026-10-25 审查 L4）。
     */
    private void transformValuetypeRule(DataQuery dataQuery) {
        if (dataQuery.getRules() == null) {
            return;
        }
        List<DBRule> matched = new ArrayList<>();
        for (QueryRule rule : dataQuery.getRules()) {
            if (rule instanceof DBRule dbrule && "VALUETYPE".equals(dbrule.getKey()) && dbrule.getValue() != null
                    && !dbrule.getValue().toString().isBlank()) {
                matched.add(dbrule);
            }
        }
        if (matched.isEmpty()) {
            return;
        }
        if (matched.size() > 1) {
            throw new RuntimeException("值类型条件重复");
        }
        DBRule typeRule = matched.get(0);
        String value = typeRule.getValue().toString();
        if (!Set.of("1", "2", "3", "4", "7", "11").contains(value)) {
            throw new RuntimeException("非法的值类型:" + value);
        }
        dataQuery.getRules().remove(typeRule);
        dataQuery.addRule(new SqlRule(
                "and exists (select 1 from PERF_IVALUE V where V.INDID = A.ID and V.VALUETYPE = ?"
                        + " and V.STATE <> '9')",
                List.of(value)));
    }

    /**
     * 行加工：绑定目标名称回填 BINDNAME + 层级回填 BINDLEVEL（供前端层级色点，
     * 与目标树/地图层级配色一致）；一页内按 TARGETID 缓存目标实体，NONE 跳过
     */
    private void enrichBindName(DataResult result) {
        Map<String, PerfTarget> targetCache = new HashMap<>();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                Object targetId = row.get("TARGETID");
                String bindName = "";
                String bindLevel = "";
                if (targetId != null && !"NONE".equals(targetId.toString())) {
                    String id = targetId.toString();
                    PerfTarget t = targetCache.computeIfAbsent(id, perfTargetDao::findById);
                    if (t != null) {
                        bindName = t.getName();
                        bindLevel = t.getTgtlevel();
                    } else {
                        bindName = id;
                    }
                }
                row.put("BINDNAME", bindName);
                row.put("BINDLEVEL", bindLevel);
            }
        });
    }

    /**
     * 行加工：回填 REFCOUNT（引用方案数，按方案去重）。先收本页指标 ID，一条 GROUP BY 批量查，
     * 无引用的指标缺省 0；空页不发查询（Dao 亦有空集合短路双保险）。
     */
    private void enrichRefCount(DataResult result) {
        List<String> ids = new ArrayList<>();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                Object id = row.get("ID");
                if (id != null && !id.toString().isBlank()) {
                    ids.add(id.toString());
                }
            }
        });
        if (ids.isEmpty()) {
            return;
        }
        Map<String, Integer> counts = perfIndicatorServiceImpl.countRefProjects(ids);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                Object id = row.get("ID");
                row.put("REFCOUNT", id == null ? 0 : counts.getOrDefault(id.toString(), 0));
            }
        });
    }

    /** 新建指标（分类归属随表单 typeIds 同事务写入） */
    @PreAuthorize("@farmAction.has('perfIndicator.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody PerfIndicatorDto dto) {
        String id = perfIndicatorServiceImpl.insertPerfIndicator(dto);
        //IdResult 包装避 String 重载吞 data（全绩效控制器统一范式）
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 修改指标（INDKEY 锁定；rel 整体重写） */
    @PreAuthorize("@farmAction.has('perfIndicator.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody PerfIndicatorDto dto) {
        perfIndicatorServiceImpl.editPerfIndicator(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除指标（物理删，级联 rel/指标值 perf_ivalue） */
    @PreAuthorize("@farmAction.has('perfIndicator.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfIndicatorServiceImpl.delPerfIndicator(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /**
     * 解绑目标（R15/F6a.2 目标页"绑定指标"抽屉）：TARGETID 置 NONE，指标本身保留。
     * 专用端点而非全量 PUT——抽屉场景只改绑定一列，避免 GET-改-PUT 覆盖并发修改。
     */
    @PreAuthorize("@farmAction.has('perfIndicator.edit')")
    @PutMapping("/{id}/unbindTarget")
    public FarmResponseResult unbindTarget(@PathVariable String id) {
        perfIndicatorServiceImpl.unbindTarget(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量删除（逐条，任一失败中止，已删不回滚——树形/标签批量删先例） */
    @PreAuthorize("@farmAction.has('perfIndicator.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            perfIndicatorServiceImpl.delPerfIndicator(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 批量设置分类归属（导入后补分类/批量纠错用）：APPEND 追加补缺、REPLACE 整体重写（空=清空归属）。
     * 单事务整体成败；权限复用指标编辑点，不新增权限项。
     */
    @PreAuthorize("@farmAction.has('perfIndicator.edit')")
    @PostMapping("/batch/itype")
    public FarmResponseResult batchUpdateTypes(@Valid @RequestBody PerfBatchItypeDto dto) {
        perfIndicatorServiceImpl.batchUpdateTypes(dto.getIds(), dto.getTypeIds(), dto.getMode());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 下一个自动 INDKEY（F4，P2-20：i### 库级 max+1；新建指标时取默认值，仍可手改。
     * 字面量路由优先于 /{id} 模板，无冲突）
     */
    @PreAuthorize("@farmAction.has('perfIndicator.add')")
    @GetMapping("/nextindkey")
    public FarmResponseResult nextindkey() {
        //IdResult 包装避 String 重载吞 data（全绩效控制器统一范式；前端取 data.id）
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                new IdResult(perfIndicatorServiceImpl.nextAutoIndkey()));
    }

    /**
     * 指标详情：实体字段（小写）+ typeIds + values（R23 指标值数组，OPTIONS 结构化）
     */
    @PreAuthorize("@farmAction.has('perfIndicator.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        PerfIndicatorDto dto = perfIndicatorServiceImpl.getDetail(id);
        FarmExceptionUtils.throwNullEx(dto, I18n.msg("指标不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dto);
    }
}
