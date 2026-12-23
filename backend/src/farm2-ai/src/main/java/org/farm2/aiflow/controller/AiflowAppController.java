package org.farm2.aiflow.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.enums.AiAppKeyIdEnums;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.dto.AiflowAppDto;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能应用
 *
 * @author cbtg自动生成  2026-3-7 11:49:05
 */
@RestController
@RequestMapping("/api/aiflowapp")
public class AiflowAppController {
    @Autowired
    private AiflowAppServiceInter aiflowAppServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = aiflowAppServiceImpl.searchAiflowApp(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 清理"AI 应用可用状态"缓存（CurrentController#aiAppState 使用，10 分钟 TTL）。
     * 只在应用增删改/启停时调用；查询接口不得清理（否则缓存形同虚设，每次查询还多一次缓存操作开销）。
     */
    private void clearAppStateCache() {
        FarmCaches.getInstance().clearCache(FarmCacheKeys.AI_APP_STATE);
    }

    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/loadSysAppKeys")
    public FarmResponseResult loadSysAppKeys(@RequestBody DataQueryDto query) {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, AiAppKeyIdEnums.getSysKeys());
    }

    /**
     * 查询一次运行的节点执行轨迹（流程测试-执行轨迹）。
     * 轨迹仅调试模式（logLevel非None）采集，随运行上下文在内存中保留约2小时。
     * 安全说明：轨迹含prompt原文等敏感信息，必须挂在需登录的路径下
     * （/api/aiAppRunner/** 是permitAll，绝不能放那里），并校验运行属主。
     *
     * @param body {id: 运行id}
     * @return 节点执行记录列表
     */
    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/runTrace")
    public FarmResponseResult runTrace(@RequestBody Map<String, String> body) {
        String id = body.get("id");
        if (StringUtils.isBlank(id)) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "运行id不能为空");
        }
        AiAppRunnerContext context = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.AI_APP_HIS_CONTEXT);
        if (context == null) {
            context = FarmCaches.getInstance().getCacheData(id, FarmCacheKeys.AI_APP_CONTEXT);
        }
        if (context == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "运行记录已过期（内存保留约2小时）");
        }
        //属主或系统管理员(type=3)可查看轨迹（管理员在事件日志页审计历史AI调用）
        boolean isAdmin = FarmUserContextLoader.getCurrentUser() != null
                && "3".equals(FarmUserContextLoader.getCurrentUser().getType());
        String currentLoginName = FarmUserContextLoader.getCurrentUser() != null
                ? FarmUserContextLoader.getCurrentUser().getLoginname() : null;
        String ownerLoginName = context.getCurrentUser() != null
                ? context.getCurrentUser().getLoginname() : null;
        if (!isAdmin && (currentLoginName == null || !currentLoginName.equals(ownerLoginName))) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "无权查看该运行记录");
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, context.getNodeRuns());
    }

    /**
     * 获得应用组件实现类定义
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowChunker.query')")
    @PostMapping("/appComponentConfigs")
    public FarmResponseResult appComponentConfigs(@RequestBody DataQueryDto query) {
        List<ComponentImpleDto> configs = aiflowAppServiceImpl.getAppComponentImpls();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, configs);
    }

    @PreAuthorize("@farmAction.has('aiflowApp.edit')")
    @PostMapping("/toggleStatus")
    public FarmResponseResult toggleStatus(@RequestBody IdDto id) {
        aiflowAppServiceImpl.toggleStatus(id.getId());
        clearAppStateCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


    @PreAuthorize("@farmAction.has('aiflowApp.edit')")
    @PostMapping("/saveFlowJson")
    public FarmResponseResult saveFlowJson(@RequestBody KeyValueDto flowjson) {
        aiflowAppServiceImpl.saveFlowJson(flowjson.getKey(), flowjson.getVal());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/getFlow")
    public FarmResponseResult getFlow(@RequestBody IdDto id) {
        AiflowApp chunkFlow = aiflowAppServiceImpl.getAiflowAppById(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, chunkFlow);
    }

    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/getApp")
    public FarmResponseResult getApp(@RequestBody IdDto id) {
        AiflowApp app = aiflowAppServiceImpl.getAiflowAppById(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, app);
    }

    /**
     * 扫描所有 aiflowapp 的 flowjson，返回每个 aiflowappcomponent 被哪些流程节点引用
     * 给"从同类型组件复用"抽屉的节点名列展示用——不限于当前流程，能看到所有流程对该组件的引用情况
     * 每次全量扫描（不缓存），适用于 aiflowapp 数量 < 100 的内部配置场景
     */
    @PreAuthorize("@farmAction.has('aiflowApp.query')")
    @PostMapping("/component-references")
    public FarmResponseResult componentReferences() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS,
            aiflowAppServiceImpl.getComponentNodeReferences());
    }

    /**
     * 添加数据
     *
     * @param aiflowAppDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowApp.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody AiflowAppDto aiflowAppDto) {
        AiflowApp aiflowApp = aiflowAppServiceImpl.insertAiflowAppEntity(FarmBeanUtils.copyProperties(aiflowAppDto, new AiflowApp()));
        clearAppStateCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, aiflowApp.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param aiflowAppDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowApp.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AiflowAppDto aiflowAppDto) {
        aiflowAppDto.setId(id);
        aiflowAppServiceImpl.editAiflowAppEntity(FarmBeanUtils.copyProperties(aiflowAppDto, new AiflowApp()));
        clearAppStateCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowApp.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        aiflowAppServiceImpl.delAiflowApp(id);
        clearAppStateCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('aiflowApp.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            aiflowAppServiceImpl.delAiflowApp(id);
        }
        clearAppStateCache();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowApp.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AiflowApp aiflowApp = aiflowAppServiceImpl.getAiflowAppById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(aiflowApp, new AiflowAppDto()));
    }
}
