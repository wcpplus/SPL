package org.farm2.aiflow.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.aiflow.app.component.dto.ComponentImpleDto;
import org.farm2.aiflow.app.component.enums.AiAppValsEnum;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowChunker;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.aiflow.service.AiflowAppServiceInter;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.elementplus.Icons;
import org.farm2.aiflow.domain.AiflowApp;
import org.farm2.aiflow.domain.AiflowAppComponent;
import org.farm2.aiflow.dto.AiflowAppComponentDto;
import org.farm2.aiflow.service.AiflowAppComponentServiceInter;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.web.FarmResponseCode;
import com.alibaba.fastjson2.JSON;
import org.farm2.tools.web.FarmResponseResult;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.InvocationTargetException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 智能组件
 *
 * @author cbtg自动生成  2026-3-9 12:11:46
 */
@RestController
@RequestMapping("/api/aiflowappcomponent")
public class AiflowAppComponentController {
    @Autowired
    private AiflowAppComponentServiceInter aiflowAppComponentServiceImpl;
    @Autowired
    private AiflowAppServiceInter aiflowAppServiceImpl;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (NAME like ?)", FarmDbLikeModel.ALL);
        DataResult result = aiflowAppComponentServiceImpl.searchAiflowAppComponent(dataQuery);
        // 填充展示层字段：所属应用名称（appname）。从结果里收集非空 appid，
        // 按需单条查 aiflowapp 表（同类型组件列表通常 < 50 条，N+1 在内部配置场景无影响），
        // 然后转 AiflowAppComponent → AiflowAppComponentDto 并 set appname。
        // 给"从同类型组件复用"抽屉列表展示该组件属于哪个智能应用。
        List<AiflowAppComponent> rows = result.getData(AiflowAppComponent.class);
        if (rows != null && !rows.isEmpty()) {
            Map<String, String> appNameCache = new HashMap<>();
            List<AiflowAppComponentDto> dtoList = new ArrayList<>(rows.size());
            for (AiflowAppComponent com : rows) {
                AiflowAppComponentDto dto = FarmBeanUtils.copyProperties(com, new AiflowAppComponentDto());
                String appid = com.getAppid();
                if (StringUtils.isNotBlank(appid)) {
                    String name = appNameCache.computeIfAbsent(appid, id -> {
                        AiflowApp app = aiflowAppServiceImpl.getAiflowAppById(id);
                        return app == null ? null : app.getName();
                    });
                    dto.setAppname(name);
                }
                dtoList.add(dto);
            }
            // DataResult.setData 签名是 List<Map<String, Object>>，需要真正把 DTO 转 Map。
            // 不能用 raw cast 绕过——Jackson 序列化时严格检查元素类型，
            // 否则报 "Class Dto not subtype of Map<String,Object>"。
            // 用 Java Introspector 反射把 DTO 字段拷到 LinkedHashMap，key 转大写——
            // 跟原始 superDao 生成的 Map 风格保持一致（数据库列名大写），
            // 前端 el-table 的 prop="APPNAME"/"PARAS" 等大写匹配才能命中。
            // 不能用 JSON.toJSONString 路线：lombok @Data 字段名小写，序列化后 key 是小写，
            // 反序列化后前端大写 prop 匹配不到导致所有列显示空白。
            List<Map<String, Object>> mapList = new ArrayList<>(dtoList.size());
            for (AiflowAppComponentDto dto : dtoList) {
                Map<String, Object> map = new LinkedHashMap<>();
                try {
                    for (PropertyDescriptor pd : Introspector.getBeanInfo(dto.getClass()).getPropertyDescriptors()) {
                        if ("class".equals(pd.getName())) continue;
                        Object value = pd.getReadMethod().invoke(dto);
                        map.put(pd.getName().toUpperCase(), value);
                    }
                } catch (IntrospectionException | IllegalAccessException | InvocationTargetException e) {
                    throw new RuntimeException("DTO 字段反射拷贝失败: " + dto.getId(), e);
                }
                mapList.add(map);
            }
            result.setData(mapList);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PreAuthorize("@farmAction.has('aiflowAppComponent.query')")
    @PostMapping("/loadAllVars")
    public FarmResponseResult loadAllVars(@RequestBody KeyValueDto info) {
        //加载流程上下文中的变量
        List<KeyValueDto> vars = Arrays.stream(AiAppValsEnum.values()).map(item -> new KeyValueDto(item.getKey(), item.getDescription())).toList();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, vars);
    }

    /**
     * 获得切片器配置项
     *
     * @param info
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.query')")
    @PostMapping("/loadFields")
    public FarmResponseResult loadFields(@RequestBody KeyValueDto info) {
        String modelType = info.getKey();
        String chunkerId = info.getVal();
        List<ComponentImpleDto> configs = aiflowAppServiceImpl.getAppComponentImpls();
        List<JsonParamFieldModel> fields = new ArrayList<>();
        if (chunkerId != null) {
            fields = aiflowAppComponentServiceImpl.getParams(chunkerId);
        }
        if (fields.isEmpty()) {
            ComponentImpleDto config = configs.stream()
                    .filter(node -> node.getModelKey().equals(modelType))
                    .findFirst()
                    .orElse(null);
            if (config != null) {
                fields = config.getParams();
            }
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, fields);
    }

    @PreAuthorize("@farmAction.has('aiflowAppComponent.query')")
    @PostMapping("/saveFields")
    public FarmResponseResult saveFields(@RequestBody KeyValueDto info) {
        String modelType = info.getKey();
        String comId = info.getVal();
        String json = info.getNote();
        if (StringUtils.isNotBlank(comId)) {
            aiflowAppComponentServiceImpl.saveJson(comId, json);
        } else {
            AiflowAppComponent com = aiflowAppComponentServiceImpl.createComponent(modelType, json);
            comId = com.getId();
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, "NONE", comId);
    }

    /**
     * 添加数据
     *
     * @param aiflowAppComponentDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody AiflowAppComponentDto aiflowAppComponentDto) {
        AiflowAppComponent aiflowAppComponent = aiflowAppComponentServiceImpl.insertAiflowAppComponentEntity(FarmBeanUtils.copyProperties(aiflowAppComponentDto, new AiflowAppComponent()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, aiflowAppComponent.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param aiflowAppComponentDto
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody AiflowAppComponentDto aiflowAppComponentDto) {
        aiflowAppComponentDto.setId(id);
        aiflowAppComponentServiceImpl.editAiflowAppComponentEntity(FarmBeanUtils.copyProperties(aiflowAppComponentDto, new AiflowAppComponent()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        aiflowAppComponentServiceImpl.delAiflowAppComponent(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            aiflowAppComponentServiceImpl.delAiflowAppComponent(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('aiflowAppComponent.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        AiflowAppComponent aiflowAppComponent = aiflowAppComponentServiceImpl.getAiflowAppComponentById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(aiflowAppComponent, new AiflowAppComponentDto()));
    }
}
