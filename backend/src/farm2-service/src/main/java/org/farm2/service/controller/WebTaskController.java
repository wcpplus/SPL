package org.farm2.service.controller;

import lombok.extern.slf4j.Slf4j;
import org.farm2.service.scheduled.task.ScheduledTasks;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 通过web调用定时任务
 *
 * @author cbtg自动生成  2025-2-4 12:13:51
 */
@RestController
@RequestMapping("/api/wsystask")
@Slf4j
public class WebTaskController {
    @Autowired
    private ScheduledTasks scheduledTasks;


    /**
     * 执行清理日志任务
     *
     * @return
     */
    @PreAuthorize("@farmAction.has('wtask.clearLog')")
    @PostMapping("/clearLog")
    public FarmResponseResult clearLog() {
        scheduledTasks.clearLog();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS);
    }


}
