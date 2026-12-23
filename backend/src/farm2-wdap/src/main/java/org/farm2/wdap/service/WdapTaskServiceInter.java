package org.farm2.wdap.service;

import org.farm2.files.domain.ResourceFile;
import org.farm2.tools.web.dto.IdDto;
import org.farm2.wdap.domain.WdapFlow;
import org.farm2.wdap.domain.WdapTask;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.wdap.utils.WdapJsonLogs;

import java.util.List;
import java.util.Map;

/**
 * 转换任务
 *
 * @author cbtg自动生成  2025-1-25 9:21:04
 */
public interface WdapTaskServiceInter {

    public void delWdapTask(String id);

    public WdapTask getWdapTaskById(String id);

    public List<WdapTask> getWdapTasks(DataQuery query);

    public DataResult searchWdapTask(DataQuery query);

    public int getWdapTaskNum(DataQuery query);

    public int getNum(DataQuery query);

    /**
     * 添加转换任务
     *
     * @param fileid
     */
    public WdapTask addTask(String fileid);

    /**
     * 删除转换任务
     *
     * @param fileid
     */
    public void delTaskByFileid(String fileid);

    /**
     * 查找转换任务(并设置任务状态为 等待或执行中)
     *
     * @param taskid
     */
    public List<WdapFlow> findTaskFlowsAndUpdateState(String taskid);

    /**
     * 获得资源附件id
     *
     * @param taskid
     * @return
     */
    public ResourceFile getResourceFileIdByTaskId(String taskid);


    /**
     * 更新任务状态和日志
     *
     * @param task
     */
    public void updateState(WdapTask task);

    /**
     * 初始化任务为等待状态
     *
     * @param taskid
     */
    public void initStateToWait(String taskid);

    /**
     * 获得等待中的任务
     *
     * @param num
     * @return
     */
    public List<WdapTask> getWaitTask(int num);

    /**
     * 获得附件的转换任务
     *
     * @param fileid
     * @return
     */
    public WdapTask getWdapTaskByFileId(String fileid);

    /**
     * 获得附件的转换任务
     *
     * @param fileid
     * @return
     */
    public List<WdapTask> getWdapTasksByFileId(String fileid);

    /**
     * 按状态统计全集群任务数量（V2.11 起移除 SERVERID 过滤，多节点统一看板）。
     * 返回 key 为 {@link org.farm2.wdap.utils.WdapTaskStateEnum#code}（0/1/2/3/9），value 为数量。
     *
     * @param recentHours 0 或 null 表示全量；&gt;0 表示只统计最近 N 小时内 CTIME 的任务
     */
    public Map<String, Integer> getStateCount(Integer recentHours);

    /**
     * 最近执行完（成功 PSTATE=2 或失败 PSTATE=9）的任务，按 ETIME 倒序，含 TITLE 字段（由 LEFT JOIN FARM2_RESOURCE_FILE 注入）。
     * 返回原始 Map 列表（key 大写下划线），与 /api/wdaptask/query 同构，便于前端直接绑定 prop。
     *
     * @param limit 返回条数上限
     */
    public List<Map<String, Object>> getRecentlyCompleted(int limit);
}
