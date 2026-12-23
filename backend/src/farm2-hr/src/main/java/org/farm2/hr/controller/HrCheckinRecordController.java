package org.farm2.hr.controller;

import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.hr.domain.HrCheckinRecord;
import org.farm2.hr.service.AttendanceSyncServiceInter;
import org.farm2.hr.service.HrCheckinRecordServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataQueryDto;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.enums.FarmDbLikeModel;
import org.farm2.tools.i18n.I18n;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 考勤查询（天级：一人一天一条）
 * <p>
 * 只读接口：数据来自开放平台接入层取数 + farm2-hr 每日定时同步，手工维护会与幂等 upsert 冲突。
 *
 * @author farm2-hr
 */
@RestController
@RequestMapping("/api/hrcheckinrecord")
public class HrCheckinRecordController {
    @Autowired
    private HrCheckinRecordServiceInter hrCheckinRecordServiceImpl;
    @Autowired
    private AttendanceSyncServiceInter attendanceSyncService;

    /**
     * 考勤查询（join 员工/机构；按员工、部门、归属日期区间、渠道、当日状态筛选）
     *
     * @param query 查询条件
     * @return 分页结果
     */
    @PreAuthorize("@farmAction.has('hrCheckinRecord.query')")
    @PostMapping("/query")
    public FarmResponseResult queryAll(@RequestBody DataQueryDto query) {
        DataQuery dataQuery = DataQuery.getInstance(query);
        dataQuery.setRuleAsSql("default", HrCheckinRecordServiceInter.KEYWORD_FILTER_SQL, FarmDbLikeModel.ALL);
        DataResult result = hrCheckinRecordServiceImpl.searchCheckin(dataQuery);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, result);
    }

    /**
     * 考勤详情（含当日打卡时间串与第三方原始报文快照）
     *
     * @param id 考勤记录ID
     * @return 详情
     */
    @PreAuthorize("@farmAction.has('hrCheckinRecord.info')")
    @GetMapping("/{id}")
    public FarmResponseResult info(@PathVariable String id) {
        HrCheckinRecord entity = hrCheckinRecordServiceImpl.getCheckinById(id);
        FarmExceptionUtils.throwNullEx(entity, I18n.msg("打卡流水不存在:?", id));
        Map<String, Object> detail = new HashMap<>();
        detail.put("ID", entity.getId());
        detail.put("SOURCE", entity.getSource());
        detail.put("EXUSERID", entity.getExuserid());
        detail.put("EXRECORDID", entity.getExrecordid());
        detail.put("USERKEY", entity.getUserkey());
        detail.put("WORKDATE", entity.getWorkdate());
        detail.put("CHECKINTIME", entity.getCheckintime());
        detail.put("DAYSTATUS", entity.getDaystatus());
        detail.put("PUNCHTIMES", entity.getPunchtimes());
        detail.put("PUNCHCOUNT", entity.getPunchcount());
        detail.put("CHECKINTYPE", entity.getCheckintype());
        detail.put("EXCEPTIONTYPE", entity.getExceptiontype());
        detail.put("LOCATION", entity.getLocation());
        detail.put("DEVICENAME", entity.getDevicename());
        detail.put("RECEIVETIME", entity.getReceivetime());
        detail.put("RAWDATA", entity.getRawdata());
        detail.put("CTIME", entity.getCtime());
        return new FarmResponseResult(FarmResponseCode.SUCESS, detail);
    }

    /**
     * 同步考勤（人工触发，后台异步执行）
     * <p>
     * 只拉打卡时间窗，不动机构与人员；不受参数 syncEnable 限制（点击即视为显式要求拉取）；
     * 同一时刻只允许一轮同步，重复触发抛业务异常（前端提示稍后再试）。
     * 返回当前同步状态快照，前端轮询 {@code /sync/state} 获取完成结果。
     *
     * @return FarmResponseResult，data=同步状态
     */
    @PreAuthorize("@farmAction.has('hrCheckinRecord.sync')")
    @PostMapping("/sync")
    public FarmResponseResult sync() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String loginname = user == null ? null : user.getLoginname();
        String username = user == null ? null : user.getName();
        if (!attendanceSyncService.triggerManual(loginname, username)) {
            throw new RuntimeException(I18n.msg("考勤同步正在执行中,请稍后再试"));
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, attendanceSyncService.getState());
    }

    /**
     * 同步机构与人员（人工触发，后台异步执行）
     * <p>
     * 全量比对后写 LOCAL_ORG / LOCAL_OUTER（远端已无的会软删），不拉打卡；
     * 与「同步考勤」共用同一把并发锁，故两者不能同时跑。
     *
     * @return FarmResponseResult，data=同步状态
     */
    @PreAuthorize("@farmAction.has('hrCheckinRecord.sync')")
    @PostMapping("/sync/orguser")
    public FarmResponseResult syncOrgsUsers() {
        FarmUserContext user = FarmUserContextLoader.getCurrentUser();
        String loginname = user == null ? null : user.getLoginname();
        String username = user == null ? null : user.getName();
        if (!attendanceSyncService.triggerManualOrgsUsers(loginname, username)) {
            throw new RuntimeException(I18n.msg("考勤同步正在执行中,请稍后再试"));
        }
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, attendanceSyncService.getState());
    }

    /**
     * 考勤同步状态（前端按钮轮询：RUNNING=false 时读取各渠道摘要）
     *
     * @return FarmResponseResult，data=同步状态
     */
    @PreAuthorize("@farmAction.has('hrCheckinRecord.sync')")
    @GetMapping("/sync/state")
    public FarmResponseResult syncState() {
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, attendanceSyncService.getState());
    }
}
