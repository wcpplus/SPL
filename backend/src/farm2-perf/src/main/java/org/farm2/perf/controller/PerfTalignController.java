package org.farm2.perf.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.perf.domain.PerfTalign;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.dto.PerfTalignDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfTalignServiceInter;
import org.farm2.perf.service.PerfTargetServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 目标对齐关系（纵向承接/横向协同）
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perftalign")
public class PerfTalignController {
    @Autowired
    private PerfTalignServiceInter perfTalignServiceImpl;
    @Autowired
    private PerfTargetServiceInter perfTargetServiceImpl;

    /**
     * 查某目标的对齐关系（规则 TARGETID=目标ID，SRC 或 DST 任一命中；对端目标名称/状态回填）
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTalign.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        //TARGETID 规则转 SRC/DST 的 OR 条件
        Object targetId = dataQuery.getRuleValue("TARGETID");
        if (targetId != null && StringUtils.isNotBlank(targetId.toString())) {
            dataQuery.getRules().removeIf(rule -> rule instanceof DBRule dbr && "TARGETID".equals(dbr.getKey()));
            dataQuery.addRule(new SqlRule(" and (A.SRCID=? or A.DSTID=?)",
                    targetId.toString(), targetId.toString()));
        }
        DataResult result = perfTalignServiceImpl.searchPerfTalign(dataQuery);
        //对端目标名称/状态回填（小表按行查询，带缓存）
        Map<String, PerfTarget> targetCache = new HashMap<>();
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                PerfTarget src = targetCache.computeIfAbsent(String.valueOf(row.get("SRCID")),
                        perfTargetServiceImpl::getPerfTargetById);
                PerfTarget dst = targetCache.computeIfAbsent(String.valueOf(row.get("DSTID")),
                        perfTargetServiceImpl::getPerfTargetById);
                row.put("SRCNAME", src == null ? row.get("SRCID") : src.getName());
                row.put("DSTNAME", dst == null ? row.get("DSTID") : dst.getName());
                row.put("SRCSTATE", src == null ? "0" : src.getState());
                row.put("DSTSTATE", dst == null ? "0" : dst.getState());
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 新建对齐（横向自动双向，同事务；双向存在性预检）
     *
     * @param dto
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTalign.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody PerfTalignDto dto) {
        PerfTalign entity = perfTalignServiceImpl.insertPerfTalignEntity(
                FarmBeanUtils.copyProperties(dto, new PerfTalign()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /**
     * 删除对齐（横向联动删反向行）
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('perfTalign.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        perfTalignServiceImpl.delPerfTalign(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }
}
