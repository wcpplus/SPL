package org.farm2.auth.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.auth.dao.EventLogDao;
import org.farm2.auth.domain.EventLog;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.QueryRule;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.structure.ResourceInfo;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 事件日志
 *
 * @author cbtg自动生成  2025-1-8 22:28:50
 */
@Service
@Slf4j
public class EventLogServiceImpl implements EventLogServiceInter {


    @Autowired
    private EventLogDao eventLogDao;

    @Transactional
    @Override
    public EventLog insertEventLogEntity(EventLog eventLog) {
        FarmDbFields.initInsertBean(eventLog, FarmUserContextLoader.getCurrentUser());
        //FarmBeanUtils.runFunctionByBlank(eventLog.getType(), "1", eventLog::setType);
        eventLogDao.insert(eventLog);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return eventLog;
    }

    @Transactional
    @Override
    public EventLog editEventLogEntity(EventLog eventLog) {
        EventLog saveEventLog = getEventLogById(eventLog.getId());
        FarmExceptionUtils.throwNullEx(saveEventLog, I18n.msg("事件日志不存在:?", eventLog.getId()));
        saveEventLog.setId(eventLog.getId());
        saveEventLog.setCtime(eventLog.getCtime());
        saveEventLog.setActiontype(eventLog.getActiontype());
        saveEventLog.setObjtype(eventLog.getObjtype());
        saveEventLog.setObjid(eventLog.getObjid());
        saveEventLog.setUserip(eventLog.getUserip());
        saveEventLog.setUserkey(eventLog.getUserkey());
        saveEventLog.setNote(eventLog.getNote());
        saveEventLog.setSubject(eventLog.getSubject());

        FarmDbFields.initUpdateBean(saveEventLog, FarmUserContextLoader.getCurrentUser());
        eventLogDao.update(saveEventLog);
        return saveEventLog;
    }

    @Transactional
    @Override
    public EventLog getEventLogById(String id) {
        return eventLogDao.findById(id);
    }

    @Override
    public List<EventLog> getEventLogs(DataQuery query) {
        return eventLogDao.queryData(query.setCount(false)).getData(EventLog.class);
    }


    @Transactional
    @Override
    public DataResult searchEventLog(DataQuery query) {
        DataResult result = eventLogDao.queryData(query);
        return result;
    }

    @Override
    public int getEventLogNum(DataQuery query) {
        return eventLogDao.countData(query);
    }


    @Transactional
    @Override
    public void delEventLog(String id) {
        /*[tree：树形结构使用]
        if ( eventLogDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        eventLogDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return eventLogDao.countData(query);
    }

    @Override
    public ResourceInfo getAllNum() {
        return new ResourceInfo("事件日志", eventLogDao.countData(new ArrayList<>()));
    }

    // 仅允许清理事件日志两张表，防止 tableName 透传形成注入
    private static final Set<String> CLEARABLE_TABLES = Set.of("FARM2_AUTH_EVENTLOG", "FARM2_AUTH_EVENTLOG_META");

    /**
     * 批间间隔毫秒，降低对在线业务与binlog的冲击
     */
    private static final long BATCH_SLEEP_MS = 800;

    @Override
    public int clearLogsSharded(String tableName, Date maxDate, int batchSize) {
        if (!CLEARABLE_TABLES.contains(tableName)) {
            throw new IllegalArgumentException("不允许清理的表:" + tableName);
        }
        String maxDateStr = FarmTimeTool.getTimeDate(maxDate, "yyyyMMddHHmmss");
        int total = 0;
        int rows;
        while ((rows = eventLogDao.deleteBatch(tableName, maxDateStr, batchSize)) > 0) {
            total += rows;
            try {
                Thread.sleep(BATCH_SLEEP_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return total;
    }

    @Override
    public void delEventLogs(List<QueryRule> rules) {
        eventLogDao.delete(rules);
    }

    @Override
    public List<EventLog> findEventLog(List<QueryRule> rules) {
        return eventLogDao.find(rules);
    }

    @Override
    public Map<String, Integer> getTodayNums(boolean isCache) {
        String userKey = FarmUserContextLoader.getCurrentUserKey();
        return FarmCaches.getInstance().getCacheData(userKey, FarmCacheKeys.USER_TODAY_EVENT_NUMS,
                new FarmCachesCreator() {
                    @Override
                    public Object handle(String key) {
                        String time14 = FarmTimeTool.getTimeDate14ForDay(-7, new Date());
                        Map<String, Integer> map = new HashMap<>();
                        map.put("creatKnowNum", getNum(DataQuery.getInstance()
                                .addRule(new DBRule("OBJTYPE", F2EObjectT.KNOW.name(), "="))
                                .addRule(new DBRule("ACTIONTYPE", F2EActionT.ADD.name(), "="))
                                .addRule(new DBRule("USERKEY", userKey, "="))
                                .addRule(new DBRule("CTIME", time14, ">="))
                        ));
                        return map;
                    }
                }, isCache);
    }

    @Override
    public List<String> getHotVisits(List<String> knowIds, F2EActionT actionEnum, F2EObjectT objectEnum, int num) {
        // 1. 获取所有符合条件的访问日志的 objid
        List<String> logs = getEventLogs(
                DataQuery.getInstance()
                        .setPageSize(5000)
                        .addRule(new DBRule("ACTIONTYPE", actionEnum.name(), "="))
                        .addRule(new DBRule("OBJTYPE", objectEnum.name(), "="))
        )
                .stream()
                .map(log -> log.getObjid())
                .toList();

        // 2. 将 knowIds 转为 Set 便于快速查找
        Set<String> validKnowIds = new HashSet<>(knowIds);

        // 3. 统计 logs 中属于 knowIds 的 objid 的出现次数
        Map<String, Long> countMap = logs.stream()
                .filter(validKnowIds::contains) // 只保留 knowIds 中的 ID
                .collect(Collectors.groupingBy(
                        Function.identity(),
                        Collectors.counting()
                ));

        // 4. 按访问次数降序排序得到有访问记录的知识
        List<String> result = new ArrayList<>(countMap.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .toList());

        // 5. 将没有访问记录的知识追加到结果末尾（保持原有顺序）
        for (String knowId : knowIds) {
            if (!countMap.containsKey(knowId) && result.size() < num) {
                result.add(knowId);
            }
        }

        // 6. 最终返回不超过 num 个
        return result.size() <= num ? result : result.subList(0, num);
    }
    
    /*[tree：树形结构使用]
    @Transactional
    @Override
    public void moveTreeNode(List<String> sourceIds, String targetId) {
        for (String sourceId : sourceIds) {
            // 移动节点
            EventLog node = getEventLogById(sourceId);
            if (!"NONE".equals(targetId)) {
                EventLog target = getEventLogById(targetId);
                if (target.getTreecode().indexOf(node.getTreecode()) >= 0) {
                    throw new RuntimeException("不能够移动到其子节点下!");
                }
            }
            node.setParentid(targetId);
            eventLogDao.update(node);
            // 构造所有树TREECODE
            List<EventLog> list = eventLogDao.findSubNodes(sourceId);
            for (EventLog treenode : list) {
                initTreeCode(treenode.getId());
            }
        }
    }*/

    /**[tree：树形结构使用]
     * 构造treecode字段
     * @param treeNodeId
    private void initTreeCode(String treeNodeId) {
    EventLog node = eventLogDao.findById(treeNodeId);
    if (node.getParentid().equals("NONE")) {
    node.setTreecode(node.getId());
    } else {
    node.setTreecode(eventLogDao.findById(node.getParentid()).getTreecode() + node.getId());
    }
    eventLogDao.update(node);
    }
     */
    /* [tree：树形结构使用]
    @Transactional
    @Override
    public void autoSort(List<String> ids) {
        int sort = 0;
        for (String id : ids) {
            EventLog node =  eventLogDao.findById(id);
            if (sort == 0) {
                sort = node.getSortcode();
            }
            node.setSortcode(sort++);
            eventLogDao.update(node);
        }
    }*/
}
