package org.farm2.service.scheduled.task;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.service.EventLogServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.enums.F2EActionT;
import org.farm2.base.event.enums.F2EObjectT;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.utils.FarmWucEventUtils;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.service.inter.FarmUserServiceInter;
import org.farm2.skc.service.SkcKnowServiceInter;
import org.farm2.tools.base.FarmStringUtils;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.SqlRule;
import org.farm2.tools.db.commons.WhereInRule;
import org.farm2.tools.time.FarmTimeTool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * 0 0 0 * * ? 表示每天凌晨 0 点触发。
 * 如果需要其他时间，可以调整 cron 表达式。例如：
 * 每晚 10 点：0 0 22 * * ?
 * 每晚 11:30：0 30 23 * * ?
 */
@Slf4j
@Component
public class ScheduledTasks {
    @Autowired
    private FarmParameterInter farmParameter;
    @Autowired
    private EventLogServiceInter eventLogServiceImpl;
    @Autowired
    private FarmUserServiceInter farmUserService;
    @Autowired
    private SkcKnowServiceInter skcKnowServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    /**
     * 每批分片删除行数
     */
    private static final int DELETE_BATCH_SIZE = 5000;

    // 每天 03:30 执行：一个任务、一个分片删除器、两条保留期参数（主体长期/元数据短期）
    //                 秒 分 时 日 月周
    @Scheduled(cron = "0 30 03 * * ?")
    public void clearLog() {
        try {
            int metaDays = farmParameter.getIntParameter("farm2.config.data.log.meta.size");
            int mainDays = farmParameter.getIntParameter("farm2.config.data.log.event.size");
            //先清理到期的元数据（30天），再清理到期的事件主体（180天）
            int metaRows = eventLogServiceImpl.clearLogsSharded("FARM2_AUTH_EVENTLOG_META",
                    FarmTimeTool.getTimeDateForDay(-metaDays, new Date()), DELETE_BATCH_SIZE);
            int mainRows = eventLogServiceImpl.clearLogsSharded("FARM2_AUTH_EVENTLOG",
                    FarmTimeTool.getTimeDateForDay(-mainDays, new Date()), DELETE_BATCH_SIZE);
            log.info("事件日志清理完成：元数据删除{}行，事件主体删除{}行", metaRows, mainRows);
            Farm2Events.builder(F2EObjectT.SCHEDULED_TASK, "CLEAR_LOG_BY_DATE", F2EActionT.RUN).emit();
        } catch (Exception e) {
            //任务自身失败不能依赖可能被丢弃的事件，直接日志告警
            log.error("事件日志清理任务执行失败", e);
        }
    }


    // 每天晚上 0 点执行任务
    //                 秒 分 时 日 月周
    @Scheduled(cron = "0 30 02 * * ?")
    public void regitsInfo() {
        //注册当前服务到wuc服务器
        FarmWucEventUtils.bit(farmParameter.getStringParameter("farm2.config.sys.title.head"),//
                farmParameter.getStringParameter("farm2.config.sys.title.foot"),
                farmUserService.getUserAllNum(),//用户数
                skcKnowServiceImpl.getknowAllNum(), //知识数
                0,//课程数量（学习模块已移除）
                0,//任务数量（项目模块已移除）
                0,//用户答题卡数量（考试模块已移除）
                Farm2ConfigUtils.getInstance(Farm2ConfigEnum.INFO_PROPERTIES).getData("farm2.conf.server.version"));
    }


    // 每天晚上 2 点 40 执行任务 - 清理临时附件
    //                 秒 分 时 日 月周
    @Scheduled(cron = "0 40 02 * * ?")
    public void clearFiles() {
        if (farmParameter.getBooleanParameter("farm2.config.data.file.clear.auto")) {
            log.info("开始清理临时附件...");
            resourceFileServiceImpl.clearAllFiles();
        }
    }
}
