package org.farm2.auth.controller;

import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.farm2.base.elementplus.Icons;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.domain.EventLogMeta;
import org.farm2.auth.dto.EventLogDto;
import org.farm2.auth.dao.EventLogMetaDao;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.event.face.FarmRamLogs;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.farm2.tools.web.dto.IdAndIdsDto;
import org.farm2.tools.db.ResultDataHandle;
import org.farm2.tools.web.dto.IdDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.enums.F2EUserT;
import org.farm2.base.event.registry.EventDefinitionRegistry;
import org.farm2.base.utils.FarmValueKey;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 事件日志
 *
 * @author cbtg自动生成  2025-1-8 22:28:50
 */
@RestController
@RequestMapping("/api/eventlog")
public class EventLogController {
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private EventLogMetaDao eventLogMetaDao;

    /**
     * 条件查询
     *
     * @param query
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.addDefaultSort(new DBSort("CTIME", DBSort.SORT_TYPE.DESC));
        dataQuery.setRuleAsSql("default", "and (SUBJECT like ?)", FarmDbLikeModel.ALL);
        DataResult result = eventLogServiceImpl.searchEventLog(dataQuery);
        result.runDataHandle((row) -> {
            String objId = (String) row.get("OBJID");
            if (objId != null && FarmRamLogs.hasLogs(objId)) {
                row.put("RAMLOG", true);
            }
        });
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    @PostMapping("/ramlogs")
    public FarmResponseResult ramlogs(@RequestBody IdDto objid) {
        List<String> logs = FarmRamLogs.getLogs(objid.getId());
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, logs);
    }

    /**[tree：树形结构使用]
     * 条件查询(树形结构)
     *
     * @param query
     * @return
     @PreAuthorize("@farmAction.has('eventLog.query')")
     @PostMapping("/query") public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     if(!dataQuery.hasRules()){
     dataQuery.addRule(new DBRule("PARENTID","NONE","="));
     }
     DataResult result = eventLogServiceImpl.searchEventLog(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", eventLogServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 查询树
     *
     * @param query
     * @return

     @PreAuthorize("@farmAction.has('eventLog.query')")
     @PostMapping("/tree") public FarmResponseResult treeload(@RequestBody DataQueryDto query) {
     DataQuery dataQuery = DataQuery.getInstance(query);
     dataQuery.addDefaultSort(new DBSort("SORTCODE", DBSort.SORT_TYPE.ASC));
     dataQuery.setPageSizeAll();
     dataQuery.setRuleAsSql("default", "and (NAME like '%?%')");
     Object parentid = dataQuery.getRuleValue("PARENTID");
     if (parentid == null || StringUtils.isBlank(parentid.toString())) {
     List<Map<String, Object>> list = new ArrayList<>();
     Map<String, Object> node = new HashMap<>();
     node.put("ID", "NONE");
     node.put("value", "NONE");
     node.put("ICON", Icons.HomeFilled.getSvg());
     node.put("NAME", "事件日志");
     node.put("isLeaf", eventLogServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", "NONE", "="))) <= 0);
     list.add(node);
     DataResult result = new DataResult(list, 1);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     DataResult result = eventLogServiceImpl.searchEventLog(dataQuery);
     result.runDataHandle(new ResultDataHandle() {
     @Override public void handle(Map<String, Object> row) {
     row.put("isLeaf", eventLogServiceImpl.getNum(DataQuery.getInstance().addRule(new DBRule("PARENTID", row.get("ID"), "="))) <= 0);
     row.put("value", row.get("ID"));
     }
     });
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
     }
     */


    /**[tree：树形结构使用]
     * 移动节点结构
     *
     * @param paras
     * @return

     @PreAuthorize("@farmAction.has('eventLog.move')")
     @PostMapping("/move") public FarmResponseResult move(@RequestBody IdAndIdsDto paras) {
     eventLogServiceImpl.moveTreeNode(paras.getIds(), paras.getId());
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }
     */

    /**[tree：树形结构使用]
     * 自动设置排序
     *
     * @param ids
     * @return

     @PreAuthorize("@farmAction.has('eventLog.autosort')")
     @PostMapping("/autosort") public FarmResponseResult autosort(@RequestBody List<String> ids) {
     eventLogServiceImpl.autoSort(ids);
     return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, null);
     }*/


    /**
     * 添加数据
     *
     * @param eventLogDto
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.add')")
    @PostMapping
    public FarmResponseResult addSubmit(@Valid @RequestBody EventLogDto eventLogDto) {
        EventLog eventLog = eventLogServiceImpl.insertEventLogEntity(FarmBeanUtils.copyProperties(eventLogDto, new EventLog()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, eventLog.getId());
    }

    /**
     * 修改数据
     *
     * @param id
     * @param eventLogDto
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.edit')")
    @PutMapping("/{id}")
    public FarmResponseResult editSubmit(@PathVariable String id, @Valid @RequestBody EventLogDto eventLogDto) {
        eventLogDto.setId(id);
        eventLogServiceImpl.editEventLogEntity(FarmBeanUtils.copyProperties(eventLogDto, new EventLog()));
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 删除数据
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.del')")
    @DeleteMapping("/{id}")
    public FarmResponseResult delSubmit(@PathVariable String id) {
        eventLogServiceImpl.delEventLog(id);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, id);
    }

    /**
     * 批量删除数据
     *
     * @param ids 要删除的记录ID列表
     * @return 操作结果
     */
    @PreAuthorize("@farmAction.has('eventLog.del')")
    @DeleteMapping("/batch")
    public FarmResponseResult batchDelSubmit(@RequestBody List<String> ids) {
        for (String id : ids) {
            eventLogServiceImpl.delEventLog(id);
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }

    /**
     * 数据浏览
     *
     * @param id
     * @return
     */
    @PreAuthorize("@farmAction.has('eventLog.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        EventLog eventLog = eventLogServiceImpl.getEventLogById(id);
        EventLogDto dto = FarmBeanUtils.copyProperties(eventLog, new EventLogDto());
        //事件描述/参数来自元数据表（短期保留，可能已过期清理）
        EventLogMeta meta = eventLogMetaDao.findById(id);
        if (meta != null) {
            dto.setContent(meta.getContent());
            dto.setParams(meta.getParams());
        }
        return new FarmResponseResult(FarmResponseCode.SUCESS, dto);
    }

    /**
     * 事件系统枚举下发（对象类型/动作类型/用户类型），供事件日志、事件统计、消息事件配置的下拉选项。
     * 原位于已删除积分模块的 /api/pointsetting/enums（与积分无关，属错放），现归位事件日志控制器。
     */
    /**
     * 事件级联：分组 → 对象 → 绑定动作。供事件消息注册等选择事件的场景，
     * 已退役对象与瞬态（EPHEMERAL）事件不出现，空分组自动隐藏。
     */
    @PostMapping("/cascade")
    public FarmResponseResult cascade() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, EventDefinitionRegistry.cascade());
    }

    @PostMapping("/enums")
    public FarmResponseResult enums() {
        //退役枚举（@Deprecated）从下拉隐藏，但不删除，历史日志仍可解码
        List<FarmValueKey> objectTypes = Arrays.stream(F2EObjectT.values())
                .filter(node -> !isRetired(F2EObjectT.class, node.name()))
                .map(node -> new FarmValueKey(node.getTitle(), node.name())).toList();
        List<FarmValueKey> actionTypes = Arrays.stream(F2EActionT.values())
                .filter(node -> !isRetired(F2EActionT.class, node.name()))
                .map(node -> new FarmValueKey(node.getTitle(), node.name())).toList();
        List<FarmValueKey> userTypes = Arrays.stream(F2EUserT.values()).map(node -> new FarmValueKey(node.getTitle(), node.name())).toList();
        Map<String, List<FarmValueKey>> data = new HashMap<>();
        data.put("ObjectTypes", objectTypes);
        data.put("ActionTypes", actionTypes);
        data.put("UserTypes", userTypes);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, data);
    }

    /**
     * 枚举常量是否标 @Deprecated（已退役）
     */
    private boolean isRetired(Class<? extends Enum<?>> enumClass, String name) {
        try {
            return enumClass.getField(name).isAnnotationPresent(Deprecated.class);
        } catch (NoSuchFieldException e) {
            return false;
        }
    }
}
