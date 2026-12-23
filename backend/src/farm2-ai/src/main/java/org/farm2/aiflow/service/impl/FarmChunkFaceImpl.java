package org.farm2.aiflow.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.flow.model.GraphData;
import org.farm2.aiflow.app.flow.model.Node;
import org.farm2.aiflow.app.flow.utils.FlowChunkUtils;
import org.farm2.aiflow.app.flow.utils.FlowGraphUtils;
import org.farm2.aiflow.app.flow.utils.FlowJsonUtils;
import org.farm2.aiflow.app.model.AiAppRunnerContext;
import org.farm2.aiflow.app.model.SkcAppType;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.model.SkcChunkApp;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.aiflow.domain.AiflowChunkFlow;
import org.farm2.aiflow.domain.AiflowChunkInfo;
import org.farm2.aiflow.dto.ChunkTestDto;
import org.farm2.aiflow.dto.ChunkerImpleDto;
import org.farm2.aiflow.service.*;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessTypeEnum;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.base.utils.FarmEmojiUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.search.lucene.doc.enums.DocumentTitleEnum;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

@Service
@Slf4j
public class FarmChunkFaceImpl implements FarmChunkFaceInter, DisposableBean {

    @Autowired
    private AiflowChunkerServiceInter aiflowChunkerServiceImpl;
    @Autowired
    private AiflowChunkInfoServiceInter aiflowChunkInfoServiceImpl;
    @Autowired
    private FarmChunkIndexInter farmChunkIndexImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;
    @Autowired
    private AiflowChunkFlowServiceInter aiflowChunkFlowServiceImpl;

    private final LinkedBlockingQueue<ChunkTask> taskQueue = new LinkedBlockingQueue<>();

    private final ExecutorService executorService = Executors.newFixedThreadPool(
            4,
            r -> {
                Thread t = new Thread(r, "Chunk-Generator-Thread");
                t.setDaemon(true);
                return t;
            }
    );


    private final AtomicBoolean workerStarted = new AtomicBoolean(false);

    /**
     * 分片锁（固定64条条纹，按taskId散列）：同一文档(appid_fileid)的分块任务串行执行。
     * 异步事件连续触发时（如解绑分类后立即重新绑定），同文档会有多个任务同时排队，
     * 若不串行，两个任务的"先删旧分块再插新分块"会交错执行，产生重复分块行。
     */
    private static final int TASK_LOCK_STRIPES = 64;
    private final Object[] taskLocks = new Object[TASK_LOCK_STRIPES];

    {
        for (int i = 0; i < TASK_LOCK_STRIPES; i++) {
            taskLocks[i] = new Object();
        }
    }

    private static class ChunkTask {
        private final String text;
        private final SkcChunkApp app;
        private final String taskId;

        public ChunkTask(String text, SkcChunkApp app) {
            this.text = text;
            this.app = app;
            String appid = app.getAppid() == null ? "" : app.getAppid();
            String fileid = app.getFileid() == null ? "" : app.getFileid();
            this.taskId = appid + "_" + fileid;
        }
    }

    @Override
    public List<SkcChunk> runTest(ChunkTestDto testData, FarmProcessKey processkey) {
        SkcChunkApp app = new SkcChunkApp(F2EObjectT.valueOf(testData.getModel()),
                "testDemo", "testDemo", FarmTimeTool.getTimeDate14()
                , SkcAppType.getTestAppType(testData.getTypeid()), "testDemo", testData.getFileExName());
        return runAndGetChunks(testData.getText(), app, processkey);
    }

    @Override
    public List<SkcChunk> runAndGetChunks(String text, SkcChunkApp appInfo, FarmProcessKey processkey) {
        //先选举流程
        AiflowChunkFlow flow = aiflowChunkFlowServiceImpl.getFlow(appInfo);
        List<SkcChunk> chunks = new ArrayList<>();
        if (flow != null) {
            //执行流程
            chunks = runFlow(text, appInfo, flow);
        }
        for (SkcChunk chunk : chunks) {
            chunk.setFlowid(flow.getId());
        }
        return chunks;
    }

    /**
     * 执行一个策略
     *
     * @param text    原始文件
     * @param appInfo 知识应用信息
     * @param flow    流程
     * @return
     */
    @Override
    public List<SkcChunk> runFlow(String text, SkcChunkApp appInfo, AiflowChunkFlow flow) {
        GraphData graph = FlowJsonUtils.getGraphData(flow.getFlowjson());
        List<SkcChunk> skcChunks = new ArrayList<>();
        Node node = FlowGraphUtils.getStartNode(graph);
        int n = 0;
        while (node != null) {
            n++;
            try {
                node = FlowGraphUtils.getNextNode(node, graph, new AiAppRunnerContext());
                Node finalNode = node;
                ChunkerImpleDto matchedImpl = FlowChunkUtils.getChunkerImpls().stream()
                        .filter(config -> config.getModelKey().equals(finalNode.getData().getType()))
                        .findFirst()
                        .orElse(null);
                List<JsonParamFieldModel> fields = aiflowChunkerServiceImpl.getParams(node.getData().getAppId());
                Map<String, Object> params = fields.stream()
                        .collect(Collectors.toMap(
                                JsonParamFieldModel::getKey,
                                JsonParamFieldModel::getDefaultValue
                        ));
                skcChunks = matchedImpl.getImpl().run(text, params, skcChunks, new FarmProcessKey(node.getData().getAppId(), FarmProcessTypeEnum.NONE));
            } catch (Exception e) {
                throw new RuntimeException(node.getData().getTitle() + node.getData().getType() + "流程执行异常：" + e.getMessage(), e);
            } finally {
                if (node == null || n > 10) {
                    break;
                }
            }
        }
        return skcChunks;
    }

    @Override
    public void deleteAll(F2EObjectT f2EObjectT) {
        aiflowChunkInfoServiceImpl.deleteAllByModel(f2EObjectT);
    }

    @Override
    public void deleteChunkByAppId(String appId) {
        farmChunkIndexImpl.deleteAppIndex(appId);
        aiflowChunkInfoServiceImpl.deletes(appId);
    }

    @Override
    public void deleteChunkByFileId(String appId, String fileid) {
        farmChunkIndexImpl.deleteAppIndex(appId, fileid);
        aiflowChunkInfoServiceImpl.deletes(appId, fileid);
    }


    @Override
    public int getQueueSize() {
        return taskQueue.size();
    }

    @Override
    public void genateChunk(String text, SkcChunkApp app) {
        if (text == null || text.trim().isEmpty() || app == null
                || app.getAppid() == null || app.getAppid().trim().isEmpty()
                || app.getFileid() == null || app.getFileid().trim().isEmpty()) {
            log.warn("参数无效，跳过切片");
            return;
        }
        /**
         *   入队： private void processQueue()方法中处理任务
         */
        boolean success = taskQueue.offer(new ChunkTask(text, app));
        if (success) {
            log.info("任务已入队：{}_{}, 当前队列长度: {}", app.getAppid(), app.getFileid(), taskQueue.size());
            startWorkerIfNeeded();
        } else {
            // 理论上无界队列不会失败，除非 OOM
            log.error("任务入队失败（可能内存溢出）：{}_{}", app.getAppid(), app.getFileid());
        }
    }

    /**
     * 开始从队列中取出任务进行处理( 一次处理任务)
     */
    private void processQueue() {
        // 推荐写法：配合 InterruptedException 处理，比轮询 isInterrupted() 更标准
        while (!Thread.currentThread().isInterrupted()) {
            try {
                ChunkTask task = taskQueue.take();
                if (task == null || task.app == null || task.text == null || task.text.trim().isEmpty()) {
                    log.error("遇到非法任务，跳过");
                    continue;
                }
                String taskKey = task.taskId;
                // 可以在这里加一个 debug 日志，生产环境高频时可注释掉
                // log.debug("开始处理：{}", taskKey);

                try {
                    //同一文档的任务串行执行（见 taskLocks 注释），不同文档之间仍然并行
                    Object taskLock = taskLocks[(task.taskId.hashCode() & 0x7fffffff) % TASK_LOCK_STRIPES];
                    synchronized (taskLock) {
                        FarmProcessKey processKey = new FarmProcessKey(task.taskId, FarmProcessTypeEnum.NONE);
                        /*
                         * 开始处理任务
                         */
                        List<SkcChunk> chunks = runAndGetChunks(task.text, task.app, processKey);
                        if (chunks != null && !chunks.isEmpty()) {
                            saveChunks(task, chunks);
                            creatIndex(task);
                            // 低频任务可以保留完成日志
                            log.info("任务完成：{}, 共 {} 条", taskKey, chunks.size());
                        } else {
                            log.debug("任务无切片数据：{}", taskKey);
                        }
                    }
                } catch (Exception e) {
                    log.error("处理业务逻辑失败：{}", taskKey, e);
                    // 单个任务失败不影响线程继续运行
                }
            } catch (InterruptedException e) {
                // 收到中断信号，恢复中断状态并退出循环
                Thread.currentThread().interrupt();
                log.info("线程收到中断信号，停止消费队列 (剩余未取任务将丢失)");
                break;
            } catch (Throwable e) {
                // 捕获 Error 等严重异常，防止线程意外死亡
                log.error("线程发生严重异常，即将退出！", e);
                break;
            }
        }
    }

    private void startWorkerIfNeeded() {
        if (workerStarted.compareAndSet(false, true)) {
            for (int i = 0; i < 4; i++) {
                executorService.submit(this::processQueue);
            }
            log.info("Chunk 处理线程已启动 (模式：低频/允许丢失)");
        }
    }


    /**
     * @param task
     */
    private void creatIndex(ChunkTask task) {
        farmChunkIndexImpl.addIndex(task.app.getAppid(), task.app.getFileid());
    }

    /**
     * 保存逻辑
     * 注意：如果 insertAiflowChunkInfoEntity 内部没有事务，这里每条数据是独立提交的。
     * 如果某条失败，前面的已提交，后面的不执行。符合“允许部分丢失”的预期。
     */
    // 建议移除这里的 @Transactional，除非你需要确保这一个任务的几十个分片要么全成功要么全失败
    // 如果移除，依赖 Service 层自己的事务控制；如果保留，注意嵌套事务配置
    // @Transactional(rollbackFor = Exception.class)
    private void saveChunks(ChunkTask task, List<SkcChunk> chunks) {
        aiflowChunkInfoServiceImpl.deletes(task.app.getAppid(), task.app.getFileid());
        for (int i = 0; i < chunks.size(); i++) {
            SkcChunk chunk = chunks.get(i);
            AiflowChunkInfo info = new AiflowChunkInfo();
            info.setAppmodel(task.app.getAppmodel());
            info.setAppid(task.app.getAppid());
            info.setFileid(task.app.getFileid());
            info.setApptitle(task.app.getApptitle());
            info.setApputime(task.app.getApputime());
            info.setPartno(i + 1);
            info.setPartall(chunks.size());
            info.setChunktext(FarmEmojiUtils.removeEmoji(chunk.getContent()));
            info.setIndexstate("0");
            info.setEmbmodel(chunk.getEmbModel());
            info.setEmbsize(chunk.getEmbedding() != null ? chunk.getEmbedding().length : 0);
            info.setEmbedding(chunk.getEmbedding());
            info.setState("1");
            info.setFlowid(chunk.getFlowid());
            aiflowChunkInfoServiceImpl.insertAiflowChunkInfoEntity(info);
        }
    }

    /**
     * 销毁逻辑：修正版
     * 策略：快速退出，允许丢失。
     * 不再等待 30 秒，仅给极短时间（如 1 秒）让线程响应中断，然后强制结束。
     */
    @Override
    public void destroy() {
        log.info("开始关闭 Chunk 服务，当前队列等待数: {}", taskQueue.size());

        // 1. 尝试平滑关闭（实际上是为了触发中断）
        executorService.shutdown();

        try {
            // 2. 只等待 1 秒。如果线程正在跑 DB 操作，1 秒通常不够，但这正是我们想要的：
            // 如果没跑完，说明任务耗时，我们选择直接丢弃（符合允许丢失策略），而不是傻等 30 秒。
            if (!executorService.awaitTermination(1, TimeUnit.SECONDS)) {
                log.warn("1秒内未自然停止，执行强制中断 (shutdownNow)。正在处理的任务将被打断，数据可能不一致/丢失。");

                // 3. 强制中断
                List<Runnable> droppedTasks = executorService.shutdownNow();

                // 4. 准确计算丢失任务数：
                // droppedTasks = 队列里还没来得及拿走的任务
                // 正在运行的任务 = 无法精确统计，只能知道它们被中断了
                log.warn("强制关闭完成。明确未执行的任务数: {}. 正在执行中的任务已被强行中断。", droppedTasks.size());
            } else {
                log.info("服务正常关闭，所有线程已退出。");
            }
        } catch (InterruptedException e) {
            log.error("关闭过程被外部中断", e);
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }

        log.info("Chunk 服务关闭流程结束");
    }
}