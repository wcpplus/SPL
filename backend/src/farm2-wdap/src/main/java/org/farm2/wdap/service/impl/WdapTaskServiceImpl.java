package org.farm2.wdap.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.wdap.dao.WdapExtendFileDao;
import org.farm2.wdap.dao.WdapTaskDao;
import org.farm2.wdap.domain.WdapFlow;
import org.farm2.wdap.domain.WdapTask;
import org.farm2.wdap.service.WdapFlowServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.wdap.utils.WdapJsonLogs;
import org.farm2.wdap.utils.WdapTaskStateEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 转换任务
 *
 * @author cbtg自动生成  2025-1-25 9:21:04
 */
@Service
@Slf4j
public class WdapTaskServiceImpl implements WdapTaskServiceInter {
    @Autowired
    private WdapFlowServiceInter wdapFlowServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private WdapTaskDao wdapTaskDao;
    @Autowired
    private WdapExtendFileDao wdapExtendFileDao;
//    @Transactional
//    @Override
//    public WdapTask insertWdapTaskEntity(WdapTask wdapTask) {
//        FarmDbFields.initInsertBean(wdapTask, FarmUserContextLoader.getCurrentUser());
//        //FarmBeanUtils.runFunctionByBlank(wdapTask.getType(), "1", wdapTask::setType);
//        wdapTaskDao.insert(wdapTask);
//       //[tree：树形结构使用]
//       //initTreeCode(actions.getId());
//        return wdapTask;
//    }
//
//    @Transactional
//    @Override
//    public WdapTask editWdapTaskEntity(WdapTask wdapTask) {
//        WdapTask saveWdapTask = getWdapTaskById(wdapTask.getId());
//        FarmExceptionUtils.throwNullEx(saveWdapTask, I18n.msg("转换任务不存在:?", wdapTask.getId()));
//        saveWdapTask.setId(wdapTask.getId());
//        saveWdapTask.setFileid(wdapTask.getFileid());
//        saveWdapTask.setPstate(wdapTask.getPstate());
//        saveWdapTask.setLogjson(wdapTask.getLogjson());
//        saveWdapTask.setEtime(wdapTask.getEtime());
//        saveWdapTask.setCtime(wdapTask.getCtime());
//        saveWdapTask.setNote(wdapTask.getNote());
//        saveWdapTask.setServerid(wdapTask.getServerid());
//
//        FarmDbFields.initUpdateBean(saveWdapTask, FarmUserContextLoader.getCurrentUser());
//        wdapTaskDao.update(saveWdapTask);
//        return saveWdapTask;
//    }

    @Transactional
    @Override
    public WdapTask getWdapTaskById(String id) {
        return wdapTaskDao.findById(id);
    }

    @Override
    public List<WdapTask> getWdapTasks(DataQuery query) {
        return wdapTaskDao.queryData(query.setCount(false)).getData(WdapTask.class);
    }


    @Transactional
    @Override
    public DataResult searchWdapTask(DataQuery query) {
        query.addRule(new DBRule("SERVERID", Farm2ConfigUtils.getServiceId(), "="));
        DataResult result = wdapTaskDao.queryData(query);
        return result;
    }

    @Override
    public int getWdapTaskNum(DataQuery query) {
        return wdapTaskDao.countData(query);
    }


    @Transactional
    @Override
    public void delWdapTask(String wdapTaskId) {
        WdapTask task = wdapTaskDao.findById(wdapTaskId);
        wdapExtendFileDao.delete(DBRuleList.getInstance().add(new DBRule("TASKID", wdapTaskId, "=")).toList());
        wdapTaskDao.deleteById(wdapTaskId);
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(task.getFileid(),false);
        if (rfile != null) {
            File exDirPath = resourceFileServiceImpl.getExDirPath(rfile);
            if (exDirPath.getPath().indexOf("tempdir") > 0) {
                try {
                    Farm2FileUtils.deleteFolderRecursively(exDirPath.toPath());
                } catch (IOException e) {
                    log.error("删除转换任务临时目录失败", e);
                }
            }
        }
    }

    @Override
    @Transactional
    public int getNum(DataQuery query) {
        return wdapTaskDao.countData(query);
    }

    @Override
    @Transactional
    public WdapTask addTask(String fileid) {
        if (wdapTaskDao.countData(DBRuleList.getInstance()
                .add(new DBRule("FILEID", fileid, "=")).toList()) <= 0) {
            WdapTask wdapTask = new WdapTask();
            wdapTask.setFileid(fileid);
            wdapTask.setPstate("0");
            wdapTask.setLogjson(WdapJsonLogs.getInstance().add(WdapJsonLogs.LogType.INFO, "创建任务").toJson());
            wdapTask.setServerid(Farm2ConfigUtils.getServiceId());
            FarmDbFields.initInsertBean(wdapTask, FarmUserContextLoader.getCurrentUser());
            wdapTaskDao.insert(wdapTask);
            return wdapTask;
        }
        return null;
    }

    @Override
    public void delTaskByFileid(String fileid) {
        List<WdapTask> tasks = wdapTaskDao.find(DBRuleList.getInstance().add(new DBRule("FILEID", fileid, "=")).toList());
        for (WdapTask task : tasks) {
            delWdapTask(task.getId());
        }
    }

    @Override
    @Transactional
    public List<WdapFlow> findTaskFlowsAndUpdateState(String taskid) {
        WdapTask wdapTask = getWdapTaskById(taskid);
        //在转换流程中找到可用流程
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(wdapTask.getFileid(),false);
        List<WdapFlow> flows = wdapFlowServiceImpl.getFlows(rfile);
        if (flows.size() > 0) {
            WdapTask task = wdapTaskDao.findById(taskid);
            task.setEtime(FarmTimeTool.getTimeDate14());
            //0等待，1转换中，2完成，3无需转换，9失败
            task.setPstate(WdapTaskStateEnum.RUNNING.code);
            task.setLogjson(WdapJsonLogs.getInstance(task.getLogjson()).toJson());
            wdapTaskDao.update(task);
            FarmProcessUtils.setProcess(wdapTask.getFileid(), FarmProcessTypeEnum.CONVERT_EXFILE, WdapTaskStateEnum.getDic().get(task.getPstate()));
            //执行转换
        } else {
            WdapTask task = wdapTaskDao.findById(taskid);
            task.setEtime(FarmTimeTool.getTimeDate14());
            //0等待，1转换中，2完成，3无需转换，9失败
            task.setPstate(WdapTaskStateEnum.DISABLE.code);
            task.setLogjson(WdapJsonLogs.getInstance(task.getLogjson()).add(WdapJsonLogs.LogType.INFO, "无可用转换流程").toJson());
            wdapTaskDao.update(task);
            FarmProcessUtils.setProcess(wdapTask.getFileid(), FarmProcessTypeEnum.CONVERT_EXFILE, WdapTaskStateEnum.getDic().get(task.getPstate()));
        }
        return flows;
    }

    @Override
    public ResourceFile getResourceFileIdByTaskId(String taskid) {
        WdapTask task = wdapTaskDao.findById(taskid);
        ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(task.getFileid(),false);
        return rfile;
    }


    @Override
    @Transactional
    public void updateState(WdapTask task) {
        WdapTask uptask = wdapTaskDao.findById(task.getId());
        uptask.setEtime(FarmTimeTool.getTimeDate14());
        uptask.setPstate(task.getPstate());
        uptask.setLogjson(task.getLogjson());
        FarmProcessUtils.setProcess(task.getFileid(), FarmProcessTypeEnum.CONVERT_EXFILE, WdapTaskStateEnum.getDic().get(task.getPstate()));
        wdapTaskDao.update(uptask);
    }

    @Override
    @Transactional
    public void initStateToWait(String taskid) {
        WdapTask task = getWdapTaskById(taskid);
        if (!task.getPstate().equals("1")) {
            task.setPstate("0");
            task.setLogjson(WdapJsonLogs.getInstance().add(WdapJsonLogs.LogType.INFO, "创建任务").toJson());
            updateState(task);
        }
    }

    @Override
    @Transactional
    public List<WdapTask> getWaitTask(int num) {
        DataQuery query = new DataQuery();
        query.setCount(false);
        query.setPageSize(num);
        query.addRule(new DBRule("PSTATE", "0", "="));
        query.addSort(new DBSort("CTIME", DBSort.SORT_TYPE.ASC));
        DataResult result = wdapTaskDao.queryData(query);
        return result.getData(WdapTask.class);
    }

    @Override
    @Transactional
    public WdapTask getWdapTaskByFileId(String fileid) {
        List<WdapTask> tasks = wdapTaskDao.find(DBRuleList.getInstance().add(new DBRule("FILEID", fileid, "=")).toList());
        if (tasks.size() > 0) {
            return tasks.get(0);
        }
        return null;
    }

    @Override
    public List<WdapTask> getWdapTasksByFileId(String fileid) {
        List<WdapTask> tasks = wdapTaskDao.find(DBRuleList.getInstance().add(new DBRule("FILEID", fileid, "=")).toList());
        return tasks;
    }

    @Override
    public Map<String, Integer> getStateCount(Integer recentHours) {
        // 用 LinkedHashMap 固定返回顺序，前端按 key 取值时也稳定。
        // 注意（V2.11）：移除 SERVERID 过滤，KPI 改为多节点统一看板。
        // 历史问题：addTask 写 SERVERID=Farm2ConfigUtils.getServiceId()（默认 farm2-01），
        // 但生产多节点部署或 serviceId 漂移时，老任务 SERVERID 与当前节点对不上，
        // 导致 KPI 看到 0 但 DB 实际有积压——多节点用户已踩过这个坑。
        // 改后：KPI 展示全集群 PSTATE 分布；单节点任务管理（wdaptask_page / getRecentlyCompleted）
        // 仍按 SERVERID 过滤（不同语义，不动）。
        //
        // 注意（V2.12）：24h 过滤从"按 CTIME（创建时间）"改为"ETIME OR (ETIME IS NULL AND CTIME)"。
        // 原因：用户对历史等待任务执行"立即转换"时，initStateToWait → updateState 只更新 ETIME
        // （重置为当前时间），不更新 CTIME；纯 CTIME 过滤会让"被重试过的历史任务"在 24h 视图中
        // 永远看不到——但这些任务确实"现在在等待被处理"。改后：
        //   - "重新转换"过的任务：ETIME=当前 → 匹配（用户诉求）
        //   - "新 addTask 任务"：ETIME=NULL, CTIME=当前 → 匹配（避免回归）
        //   - "历史未动任务"：ETIME 老 + CTIME 老 → 不匹配（24h 过滤的初衷）
        // 不改 initStateToWait：避免破坏"CTIME = 创建时间"的数据完整性语义。
        Map<String, Integer> result = new LinkedHashMap<>();
        for (WdapTaskStateEnum state : WdapTaskStateEnum.values()) {
            DataQuery query = new DataQuery();
            query.setCount(true);
            query.addRule(new DBRule("PSTATE", state.code, "="));
            if (recentHours != null && recentHours > 0) {
                // CTIME / ETIME 都是 yyyyMMddHHmmss 字符串，字典序即时间序，可用 >= 比较。
                String since = FarmTimeTool.getTimeDate14ForDay(0,
                        new Date(System.currentTimeMillis() - recentHours * 3600_000L));
                // 用 SqlRule 拼 OR：DBRule 不支持 OR；裸 ? 走 mybatis 预编译保留 SQL 注入防护
                // （参考 V2.10 getRecentlyCompleted 同款踩坑经验）。
                query.addRule(new SqlRule(
                        "AND (ETIME >= ? OR (ETIME IS NULL AND CTIME >= ?))",
                        Arrays.asList(since, since)
                ));
            }
            result.put(state.code, wdapTaskDao.countData(query));
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> getRecentlyCompleted(int limit) {
        DataQuery query = new DataQuery();
        query.setCount(false);
        query.setPageSize(limit);
        query.addRule(new DBRule("SERVERID", Farm2ConfigUtils.getServiceId(), "="));
        // 扩展：管理页要同时看到"成功"和"失败"两类最近任务，便于运维快速定位失败。
        // 状态码与 WdapTaskStateEnum 一致：2=完成(成功) / 9=失败。
        // 注：DBRule 不支持 "in" 操作符（wipeVirus_compara 白名单会拒绝并抛 SQL 注入防护异常），
        // 改用 SqlRule + ? 参数化实现 OR 拼接。坑点：? 不能放在单引号里（如 '?'），
        // 否则 SqlRule 替换为 #{...} 后会被 mybatis 当成 SQL 字符串字面量而不识别为参数；
        // 项目里现成范式都是裸 ?。
        query.addRule(new SqlRule(
                "AND (PSTATE = ? OR PSTATE = ?)",
                Arrays.asList(
                        WdapTaskStateEnum.COMPLETE.code,
                        WdapTaskStateEnum.ERROR.code
                )
        ));
        query.addSort(new DBSort("ETIME", DBSort.SORT_TYPE.DESC));
        // 注意：保持原始 Map（大写 key），不要转 WdapTask.class，
        // 否则 Jackson 序列化为小写，前端 prop="TITLE"/"ETIME" 会取不到值。
        return wdapTaskDao.queryData(query).getData();
    }
}
