package org.farm2.flow.controller;

import jakarta.validation.Valid;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.flow.domain.FlowDefine;
import org.farm2.flow.dto.FlowDefineCopyDto;
import org.farm2.flow.dto.FlowDefineDelDto;
import org.farm2.flow.dto.FlowDefineDto;
import org.farm2.flow.dto.FlowDefineSetCategoryDto;
import org.farm2.flow.dto.FlowDefineStateDto;
import org.farm2.flow.dto.FlowPortalTypeOptionDto;
import org.farm2.flow.service.FlowBiztypeServiceInter;
import org.farm2.flow.service.FlowDefineServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 流程定义（业务按 FLOWKEY 发起）
 *
 * @author SPL
 */
@RestController
@RequestMapping("/api/flowdefine")
public class FlowDefineController {

    @Autowired
    private FlowDefineServiceInter flowDefineServiceImpl;
    @Autowired
    private FlowBiztypeServiceInter flowBiztypeService;

    /** 分页查询（default 规则=按流程名称模糊） */
    @PreAuthorize("@farmAction.has('flowDefine.query')")
    @PostMapping("/query")
    public FarmResponseResult query(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        //默认排序由 service.search 统一给 SORTCODE ASC（位次制；addDefaultSort 仅一个槽位，此处不再给 CTIME）
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                flowDefineServiceImpl.search(dataQuery));
    }

    /** 详情 */
    @PreAuthorize("@farmAction.has('flowDefine.query')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        FlowDefine entity = flowDefineServiceImpl.getById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("流程定义不存在:?", id));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
                FarmBeanUtils.copyProperties(entity, new FlowDefineDto()));
    }

    /** 新增定义（校验 KEY 格式+唯一） */
    @PreAuthorize("@farmAction.has('flowDefine.add')")
    @PostMapping
    public FarmResponseResult add(@Valid @RequestBody FlowDefineDto dto) {
        FlowDefine entity = flowDefineServiceImpl.insert(FarmBeanUtils.copyProperties(dto, new FlowDefine()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, entity.getId());
    }

    /** 修改定义（KEY 不可改） */
    @PreAuthorize("@farmAction.has('flowDefine.edit')")
    @PutMapping
    public FarmResponseResult edit(@Valid @RequestBody FlowDefineDto dto) {
        flowDefineServiceImpl.update(FarmBeanUtils.copyProperties(dto, new FlowDefine()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 复制定义（底本=草稿优先/无草稿取当前发布；内联表单一并复制；副本仅含未发布草稿） */
    @PreAuthorize("@farmAction.has('flowDefine.add')")
    @PostMapping("/copy")
    public FarmResponseResult copy(@RequestBody FlowDefineCopyDto dto) {
        FlowDefine copied = flowDefineServiceImpl.copyDefine(
                dto.getId(), dto.getName(), dto.getFlowkey(), dto.getCategoryid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, copied.getId());
    }

    /** 业务类型选项（flow_biztype 动态分组表，按排序号升序；含禁用项供存量回显，供流程定义编辑窗多选） */
    @PreAuthorize("@farmAction.has('flowDefine.query')")
    @PostMapping("/portaltypes")
    public FarmResponseResult portalTypes() {
        List<FlowPortalTypeOptionDto> options = flowBiztypeService.findAllCached().stream()
                .map(t -> new FlowPortalTypeOptionDto(t.getTypekey(), t.getName(), t.getState()))
                .toList();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, options);
    }

    /** 批量设置分类（categoryid=NONE 移到未分类） */
    @PreAuthorize("@farmAction.has('flowDefine.edit')")
    @PostMapping("/setcategory")
    public FarmResponseResult setCategory(@RequestBody FlowDefineSetCategoryDto dto) {
        flowDefineServiceImpl.batchSetCategory(dto.getIds(), dto.getCategoryid());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 批量启用/停用（state=1启用、0停用；停用不影响在途实例，仅发起中心/门户不再展示） */
    @PreAuthorize("@farmAction.has('flowDefine.edit')")
    @PostMapping("/setstate")
    public FarmResponseResult setState(@RequestBody FlowDefineStateDto dto) {
        flowDefineServiceImpl.batchSetState(dto.getIds(), dto.getState());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /** 删除定义（批量；存在运行中/异常实例则拒，余者级联删节点/版本并回收内联表单） */
    @PreAuthorize("@farmAction.has('flowDefine.del')")
    @PostMapping("/del")
    public FarmResponseResult del(@RequestBody FlowDefineDelDto dto) {
        for (String id : dto.getIds()) {
            flowDefineServiceImpl.delete(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }
}
