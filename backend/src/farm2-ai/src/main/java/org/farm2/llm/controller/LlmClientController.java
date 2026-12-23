package org.farm2.llm.controller;

import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.dto.KeyValueDto;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domainx.LlmAppKey;
import org.farm2.llm.domainx.LlmRegistClient;
import org.farm2.llm.dto.LlmClientDto;
import org.farm2.llm.dto.UserAppkeyDto;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.service.LlmClientRoleServiceInter;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.utils.LlmClientImplUtils;
import org.farm2.llm.utils.TestLog;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.tools.web.dto.StateDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 大模型接口
 *
 * @author cbtg自动生成  2025-2-13 22:00:30
 */
@RestController
@RequestMapping("/api/llmclient")
public class LlmClientController {
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private LlmClientRoleServiceInter llmClientRoleServiceImpl;

    /**
     * 用户模型加载配置
     *
     * @param userAppkey
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.usertest')")
    @PostMapping("/usertest")
    public FarmResponseResult userTest(@RequestBody UserAppkeyDto userAppkey) {
        TestLog log = new TestLog();
        if (userAppkey.getAppkey().equals("EMBEDDING")) {
            Farm2EmbedClientInter client = llmClientServiceImpl.getEmbeddingClient(userAppkey.getLoginName(), log);
        } else {
            Farm2LlmClientInter client = llmClientServiceImpl.getTalkClient(LlmCommandModelEnum.valueOf(userAppkey.getAppkey()), userAppkey.getLoginName(), log);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, log.getLogs());
    }

    /**
     * 查询可用的模型
     *
     * @param keyValueDto
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.query')")
    @PostMapping("/ableClients")
    public FarmResponseResult ableClients(@RequestBody KeyValueDto keyValueDto) {
        DataQuery dataQuery = DataQuery.getInstance();
        if (StringUtils.isNotBlank(keyValueDto.getKey()) && StringUtils.isNotBlank(keyValueDto.getVal())) {
            dataQuery.addRule(new DBRule(keyValueDto.getKey(), keyValueDto.getVal(), "="));
        }
        dataQuery.addRule(new DBRule("STATE", "1", "="));
        dataQuery.setPageSize(100);
        List<LlmClient> clients = llmClientServiceImpl.getLlmClients(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, clients);
    }

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("TITLE", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (TITLE like ?)", FarmDbLikeModel.ALL);
        DataResult result = llmClientServiceImpl.searchLlmClient(dataQuery);
        result.runDataHandle(new ResultDataHandle() {
            @Override
            public void handle(Map<String, Object> row) {
                String appKeys = (String) row.get("APPKEYS");
                row.put("APPTITLES", LlmCommandModelEnum.getTitles(appKeys));
                row.put("ROLES", llmClientRoleServiceImpl.getClientRoleTitles((String) row.get("ID")));
            }
        });
        Farm2Events.builder(F2EObjectT.LLM_CLIENT, Farm2Events.ANY, F2EActionT.REFRESH).emit();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 查询系统中的客户端实现类
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.clients')")
    @PostMapping("/clients")
    public FarmResponseResult clients() {
        List<LlmRegistClient> impls = LlmClientImplUtils.getImpls();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, impls);
    }

    /**
     * 查询系统中的客户端实现类
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.appkeys')")
    @PostMapping("/appkeys")
    public FarmResponseResult appkeys() {
        List<LlmAppKey> keys = LlmCommandModelEnum.getKeys();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, keys);
    }

    @PreAuthorize("@farmAction.has('llmClient.edit')")
    @PostMapping("/state")
    public FarmResponseResult state(@RequestBody StateDto state) {
        if (state.getIds() == null) {
            state.setIds(new ArrayList<>());
        }
        if (StringUtils.isNotBlank(state.getId())) {
            state.getIds().add(state.getId());
        }
        for (String id : state.getIds()) {
            LlmClient dbClient = llmClientServiceImpl.getLlmClientById(id);
            if (StringUtils.isBlank(state.getState())) {
                dbClient.setState((dbClient.getState().equals("1")) ? "0" : "1");
            } else {
                dbClient.setState(state.getState().equals("1") ? "1" : "0");
            }
            llmClientServiceImpl.editLlmClientEntity(dbClient);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**修改自动选择优先级（列表页直接修改，取值固定为 0:低/1:中/2:高，空值按低处理）
     * 缓存清理依赖前端随后触发的查询事件（query 接口会发送 LLM_CLIENT/REFRESH 事件）
     *
     * @param levelDto 仅需 id 与 modellevel 两个字段
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.edit')")
    @PostMapping("/modellevel")
    public FarmResponseResult modellevel(@RequestBody LlmClientDto levelDto) {
        Integer level = levelDto.getModellevel() == null ? 0 : levelDto.getModellevel();
        if (level < 0 || level > 2) {
            throw new RuntimeException(I18n.msg("优先级取值必须为0(低)/1(中)/2(高)"));
        }
        LlmClient dbClient = llmClientServiceImpl.getLlmClientById(levelDto.getId());
        FarmExceptionUtils.throwNullEx(dbClient, I18n.msg("大模型接口不存在:?", levelDto.getId()));
        dbClient.setModellevel(level);
        llmClientServiceImpl.editLlmClientEntity(dbClient);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 添加数据
     *
     * @param llmClientDto
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody LlmClientDto llmClientDto) {
        LlmClient llmClient = llmClientServiceImpl.insertLlmClientEntity(FarmBeanUtils.copyProperties(llmClientDto, new LlmClient()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, llmClient.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param llmClientDto
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody LlmClientDto llmClientDto) {
        llmClientDto.setId(id);
        llmClientServiceImpl.editLlmClientEntity(FarmBeanUtils.copyProperties(llmClientDto, new LlmClient()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 复制模型接口（含角色授权），副本默认禁用
     *
     * @param id 源接口id
     * @return 新接口id
     */
    @PreAuthorize("@farmAction.has('llmClient.add')")
    @PostMapping("/copy")
    public FarmResponseResult copy(@RequestBody IdDto id) {
        String newId = llmClientServiceImpl.copyLlmClient(id.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, newId);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        llmClientServiceImpl.delLlmClient(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('llmClient.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            llmClientServiceImpl.delLlmClient(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('llmClient.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        LlmClient llmClient = llmClientServiceImpl.getLlmClientById(id);
        return new FarmResponseResult(FarmResponseCode.SUCESS, FarmBeanUtils.copyProperties(llmClient, new LlmClientDto()));
    }
}
