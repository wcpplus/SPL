package org.farm2.perf.controller;

import org.farm2.perf.constant.PerfDataConstants;
import org.farm2.perf.dto.data.PerfDataRegisterSaveDto;
import org.farm2.perf.dto.data.PerfValueCancelDto;
import org.farm2.perf.dto.process.IdResult;
import org.farm2.perf.service.PerfDataRegisterServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据注册治理面（F6-1，菜单 027，路由 /api/perfdataregister）。
 *
 * <p>注册行五端点（query/get/post/put/batch 删，点码 110~113）+ 池行查询/作废（110/114）
 * + 推送批次日志（115）。硬校全在服务层；HTTP/Excel/事件三入口接收端点在 F6-2/F6-3 另建，
 * 手工录入端点（/values/manual，SOURCE=4）2026-12 另建，见 PerfDataManualController。
 *
 * @author farm2-perf
 */
@RestController
@RequestMapping("/api/perfdataregister")
public class PerfDataRegisterController {

    private final PerfDataRegisterServiceInter dataRegisterService;

    public PerfDataRegisterController(PerfDataRegisterServiceInter dataRegisterService) {
        this.dataRegisterService = dataRegisterService;
    }

    /**
     * 注册行分页（默认 SORTCODE ASC）。两档：可用档强制 STATE != '9'（默认，同 LocalUser/FormDefine 口径）；
     * 回收站档传 STATE='9' 规则，仅返回软删行，供物理删除。行附 ZOMBIE/ZOMBIEFLAGS/DATACOUNT。
     */
    @PreAuthorize("@farmAction.has('perfDataRegister.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        //列表搜索框 default 规则翻译为注册名称模糊匹配；不翻译会原样拼 `DEFAULT LIKE`（保留字）致 SQL 异常
        dataQuery.setRuleAsSql("default", "and REGNAME like ?", FarmDbLikeModel.ALL);
        //QueryRule 接口不暴露字段 getter，按框架范式 instanceof DBRule 判定回收站档（STATE='9'）
        boolean recycleMode = dataQuery.getRules() != null
                && dataQuery.getRules().stream().anyMatch(r -> r instanceof DBRule db
                        && "STATE".equals(db.getKey())
                        && "9".equals(String.valueOf(db.getValue()))
                        && "=".equals(db.getCompara()));
        if (!recycleMode) {
            //可用档：软删行不进列表，与前端启用/停用筛选（STATE=1/0）AND 共存
            dataQuery.addRule(new DBRule("STATE", "9", "!="));
        }
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        DataResult result = dataRegisterService.search(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /** 注册行详情（实体小驼峰；僵尸原因另由前端按需取或读列表 ZOMBIEFLAGS） */
    @PreAuthorize("@farmAction.has('perfDataRegister.query')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable("id") String id) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dataRegisterService.getById(id));
    }

    /** 新建注册行（快照四列服务端继承，入参不含），返回新 ID */
    @PreAuthorize("@farmAction.has('perfDataRegister.add')")
    @PostMapping
    public FarmResponseResult create(@RequestBody PerfDataRegisterSaveDto dto) {
        String id = dataRegisterService.create(dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, new IdResult(id));
    }

    /** 修改注册行（坐标段锁定；治理字段白名单窄更新，null 可清空） */
    @PreAuthorize("@farmAction.has('perfDataRegister.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult update(@PathVariable("id") String id, @RequestBody PerfDataRegisterSaveDto dto) {
        dataRegisterService.update(id, dto);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量删除（STATE→9 软删+审计+位次收编；其池行由保留期清理兼扫） */
    @PreAuthorize("@farmAction.has('perfDataRegister.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelete(@RequestBody List<String> ids) {
        dataRegisterService.delete(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 回收站物理删除：仅接受 STATE=9 行，级联物理删其全部池行，不可恢复；
     * 复用 perfDataRegister.del 点码（113），软删审计已留痕故不再重复写审计。
     */
    @PreAuthorize("@farmAction.has('perfDataRegister.del')")
    @PostMapping("/purge")
    public FarmResponseResult purge(@RequestBody List<String> ids) {
        dataRegisterService.purge(ids);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 池行分页：强制只看 STATE=1 有效行（作废留痕走审计，默认按接收时间倒序）；关键字映射主体键/指标 key/值 key */
    @PreAuthorize("@farmAction.has('perfDataRegister.query')")
    @PostMapping("/values/query")
    public FarmResponseResult valuesQuery(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setRuleAsSql("default",
                "and (SUBJECTKEY like ? or INDKEY like ? or VALUEKEY like ?)", FarmDbLikeModel.ALL);
        dataQuery.addRule(new DBRule("STATE", PerfDataConstants.POOL_STATE_ACTIVE, "="));
        dataQuery.addDefaultSort(new DBSort("RECEIVETIME", DBSort.SORT_TYPE.DESC));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dataRegisterService.searchValues(dataQuery));
    }

    /** 池行批量作废（1→9 软删，逐条 REGDATA_VALUE_CANCEL 审计，原因必填；物理删只认保留期清理） */
    @PreAuthorize("@farmAction.has('perfDataRegister.delValue')")
    @PostMapping("/values/cancel")
    public FarmResponseResult valuesCancel(@RequestBody PerfValueCancelDto dto) {
        dataRegisterService.cancelValues(dto.getIds(), dto.getReason());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 推送批次日志分页（四通道批次台账，含手工录入；默认创建时间倒序）；关键字映射批次号/推送账号 */
    @PreAuthorize("@farmAction.has('perfDataBatch.query')")
    @PostMapping("/batchlog/query")
    public FarmResponseResult batchLogQuery(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setRuleAsSql("default",
                "and (BATCHID like ? or APICUSER like ?)", FarmDbLikeModel.ALL);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, dataRegisterService.searchBatchLog(dataQuery));
    }
}
