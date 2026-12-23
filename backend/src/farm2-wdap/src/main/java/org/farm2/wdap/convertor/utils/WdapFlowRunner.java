package org.farm2.wdap.convertor.utils;

import lombok.Synchronized;
import lombok.extern.slf4j.Slf4j;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.tools.files.Farm2ProcessState;
import org.farm2.tools.time.FarmTimeTool;
import org.farm2.wdap.domain.WdapFlow;
import org.farm2.wdap.domain.WdapTask;
import org.farm2.wdap.service.WdapExtendFileServiceInter;
import org.farm2.wdap.service.WdapFlowServiceInter;
import org.farm2.wdap.service.WdapTaskServiceInter;
import org.farm2.wdap.service.impl.WdapFlowServiceImpl;
import org.farm2.wdap.utils.WdapJsonLogs;
import org.farm2.wdap.utils.WdapTaskStateEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用来执行转换流程得类
 */
@Component
@Slf4j
public class WdapFlowRunner {
    @Autowired
    private WdapTaskServiceInter wdapTaskServiceImpl;
    @Autowired
    private WdapFlowServiceInter wdapFlowServiceImpl;
    @Autowired
    private WdapExtendFileServiceInter wdapExtendFileServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    /**
     * 当前是否有任务在转换
     */
    private static volatile boolean isTaskRunner = false;

    /**
     * 当前正在执行的任务ID（runner 空闲时为 null）。
     * volatile 保证管理端线程可见，无需加锁。
     */
    private static volatile String currentTaskId = null;
    private static volatile String currentFileId = null;
    private static volatile String currentFileTitle = null;
    private static volatile String currentTaskEtime = null;

    /**
     * 当前正在执行的节点ID（runner 空闲 / 任务在"找流程"阶段时为 null）。
     * 由 WdapFlowServiceImpl.runFlow 在算完 timeout 后写入；与 currentTaskEtime 同模式。
     */
    private static volatile String currentNodeId = null;

    /**
     * 当前节点实际生效的超时（秒）。
     * 计算逻辑在 WdapFlowServiceImpl.runFlow：node.getTimeout() > 0 用节点值，否则用系统默认。
     * 管理端展示"这一节点最多等多久"，比系统默认更准。
     */
    private static volatile Long currentNodeTimeout = null;

    /**
     * 当前节点开始时间（yyyyMMddHHmmss）——runFlow 进入节点时由 FarmTimeTool.getTimeDate14() 写入。
     * V2.14 起"已用时长"改为按节点算（之前按任务算），所以需要这个字段。
     * 任务空闲 / 流程"找阶段"时为 null。
     */
    private static volatile String currentNodeEtime = null;

    /**
     * 当前节点对应的转换器名称（WdapConvertor.title，如"LibreOffice 命令行转PDF"）——比 nodeId 更直观。
     * 任务空闲 / 流程"找阶段"时为 null。
     */
    private static volatile String currentNodeName = null;

    /**
     * runner 是否正在运行（含线程已启动但尚未取到任务的等待窗口）。
     */
    public boolean isRunning() {
        return isTaskRunner;
    }

    public String getCurrentTaskId() {
        return currentTaskId;
    }

    public String getCurrentFileId() {
        return currentFileId;
    }

    public String getCurrentFileTitle() {
        return currentFileTitle;
    }

    public String getCurrentTaskEtime() {
        return currentTaskEtime;
    }

    public String getCurrentNodeId() {
        return currentNodeId;
    }

    public Long getCurrentNodeTimeout() {
        return currentNodeTimeout;
    }

    public String getCurrentNodeEtime() {
        return currentNodeEtime;
    }

    public String getCurrentNodeName() {
        return currentNodeName;
    }

    /**
     * 由 WdapFlowServiceImpl.runFlow 调用：每进入一个节点就更新一次。
     * 一次写齐 4 个字段（id / timeout / etime / name），让前端看到一致状态。
     */
    public void setCurrentNode(String nodeId, Long timeoutSec, String nodeEtime, String nodeName) {
        currentNodeId = nodeId;
        currentNodeTimeout = timeoutSec;
        currentNodeEtime = nodeEtime;
        currentNodeName = nodeName;
    }

    @Synchronized
    public void startRunTasks() {
        if (isTaskRunner == false) {
            isTaskRunner = true;
            new Thread(() -> {
                try {
                    while (true) {
                        Farm2ProcessState.sleep(3000);
                        List<WdapTask> tasks = wdapTaskServiceImpl.getWaitTask(1000);
                        if (tasks.size() <= 0) {
                            //没有可执行任务就退出
                            break;
                        }
                        for (WdapTask taskNode : tasks) {
                            // 在 run 之前先发布"正在处理哪条任务"，管理端据此展示。
                            // 标题读不到就退化为 fileid，避免阻塞转换主流程。
                            currentTaskId = taskNode.getId();
                            currentFileId = taskNode.getFileid();
                            currentTaskEtime = FarmTimeTool.getTimeDate14();
                            currentFileTitle = resolveFileTitle(taskNode.getFileid());
                            try {
                                String taskId = taskNode.getId();
                                WdapTask task = wdapTaskServiceImpl.getWdapTaskById(taskId);
                                List<WdapFlow> flows = wdapTaskServiceImpl.findTaskFlowsAndUpdateState(taskId);
                                ResourceFile rfile = wdapTaskServiceImpl.getResourceFileIdByTaskId(taskId);
                                run(flows, rfile, task);
                            } catch (Exception e) {
                                // 关键补丁：过去这里只把 e.getMessage() 写进 WdapTask.logjson，
                                // 从未走 SLF4J logger——导致"前台报错可见、后端日志空白"的排查黑洞。
                                // 现在同时打堆栈到 logback，业务字段仍保留兼容展示。
                                log.error("wdap 任务执行失败, taskId={}", taskNode.getId(), e);
                                taskNode.setPstate(WdapTaskStateEnum.ERROR.code);
                                wdapTaskServiceImpl.updateState(WdapJsonLogs.addLog(taskNode, WdapJsonLogs.LogType.ERROR, e.getMessage(), e));
                            } finally {
                                //结束进度
                                FarmProcessUtils.setProcessEnd(taskNode.getFileid(), FarmProcessTypeEnum.CONVERT_EXFILE, "完成");
                            }
                            {
                                //兜底,无论如何不能让取出来的任务再变为等待状态
                                WdapTask finaltask = wdapTaskServiceImpl.getWdapTaskById(taskNode.getId());
                                if (finaltask.getPstate().equals("0")) {
                                    finaltask.setPstate(WdapTaskStateEnum.ERROR.code);
                                    wdapTaskServiceImpl.updateState(finaltask);
                                }
                            }
                        }
                    }
                } finally {
                    isTaskRunner = false;
                    currentTaskId = null;
                    currentFileId = null;
                    currentFileTitle = null;
                    currentTaskEtime = null;
                    currentNodeId = null;
                    currentNodeTimeout = null;
                    currentNodeEtime = null;
                    currentNodeName = null;
                }
            }).start();
        }
    }

    /**
     * 读取附件标题用于管理端展示；任意异常都吞掉并回退到 fileid，
     * 绝不让展示逻辑影响转换主流程。
     */
    private String resolveFileTitle(String fileid) {
        if (fileid == null) {
            return null;
        }
        try {
            ResourceFile rfile = resourceFileServiceImpl.getResourceFileById(fileid, false);
            if (rfile != null) {
                return rfile.getTitle() != null ? rfile.getTitle() : rfile.getFilename();
            }
        } catch (Exception e) {
            log.warn("resolve current task file title failed, fileid={}", fileid, e);
        }
        return fileid;
    }

    /**
     * 同步执行[指定的]转换流程
     *
     * @param flows
     * @param rfile
     * @param task
     */
    private void run(List<WdapFlow> flows, ResourceFile rfile, WdapTask task) {
        try {
            //清理任务对应的所有扩展文件
            wdapExtendFileServiceImpl.clearExtendFileByTask(task.getId());
            task.setLogjson(WdapJsonLogs.getInstance().toJson());
            task.setPstate("1");
            for (WdapFlow flow : flows) {
                wdapTaskServiceImpl.updateState(WdapJsonLogs.addLog(task, WdapJsonLogs.LogType.INFO, "开始流程-" + flow.getName()));
                //监控当前流程中节点执行数量，超量时抛出异常：避免死循环
                int runNodeNum = 0;
                //通过START节点启动流程
                String nodeId = WdapFlowServiceImpl.START_NODE_ID;
                Map<String, Object> context = new HashMap<>();
                while (!nodeId.equals("END")) {
                    //查找流程下一个任务，并执行
                    runNodeNum++;
                    if (runNodeNum > 10) {
                        throw new RuntimeException("流程执行超长：" + runNodeNum);
                    }
                    nodeId = wdapFlowServiceImpl.runFlow(flow.getId(), task, nodeId, rfile, context);
                }
                wdapTaskServiceImpl.updateState(WdapJsonLogs.addLog(task, WdapJsonLogs.LogType.INFO, "完成流程-" + flow.getName()));
            }
            task.setPstate(WdapTaskStateEnum.COMPLETE.code);
            wdapTaskServiceImpl.updateState(WdapJsonLogs.addLog(task, WdapJsonLogs.LogType.INFO, "全部转换完成"));
            Farm2Events.builder(F2EObjectT.FILE, task.getFileid(), F2EActionT.EXTEND_FILE).emit();
        } catch (Exception e) {
            // 同步执行流程的异常兜底：过去仅入 logjson，无 logger 输出——补一次 log.error 让堆栈落盘。
            log.error("wdap 流程执行失败, taskId={}, fileId={}", task.getId(), task.getFileid(), e);
            task.setPstate(WdapTaskStateEnum.ERROR.code);
            wdapTaskServiceImpl.updateState(WdapJsonLogs.addLog(task, WdapJsonLogs.LogType.ERROR, e.getMessage(), e));
        }
    }
}
