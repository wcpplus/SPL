package org.farm2.hr.timer;

import org.farm2.hr.service.AttendanceSyncServiceInter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 考勤同步定时任务（farm2-hr 承担调度，openplatform 只做取数 SPI）
 * <p>
 * 每日 02:00 触发，执行体已下沉到 {@link AttendanceSyncServiceInter}，与页面「同步考勤」
 * 「同步人员」两个按钮共用同一套逻辑（同一把并发锁、同一份状态摘要），区别是本任务范围为
 * {@code ALL}（机构+人员+打卡），按钮分别只跑其中一段：
 * <ol>
 *     <li>{@code listOrgs}：先刷机构（本地 CODE = "渠道_第三方部门ID"）；</li>
 *     <li>{@code listUsers}：再刷人员绑定关系，保证打卡落库时能反查到本地登录名；</li>
 *     <li>{@code listCheckins}：拉最近 N 个完整自然日的打卡流水，由 {@code HrOpenApiDataHandle}
 *     按 (人,日) 聚合为天级记录幂等入库。</li>
 * </ol>
 * 窗口取「今日 00:00 往前 N 天 ~ 今日 00:00」，即只含完整自然日（当天半天的数据留待次日再拉）。
 * <p>
 * 参数：{@code farm2.config.hr.attendance.syncEnable}（开关，默认 false）、
 * {@code farm2.config.hr.attendance.windowDays}（回溯天数，默认 31）。
 * cron 硬编码：farm2config.xml 不进 Spring Environment，故不写成占位符。
 * <p>
 * 扫描线程无请求上下文，统一建立 SYSTEM 合成身份供留痕/审计；渠道之间 try/catch 隔离，
 * 单渠道失败不影响另一渠道。
 *
 * @author farm2-hr
 */
@Component
public class AttendanceSyncScanner {

    @Autowired
    private AttendanceSyncServiceInter attendanceSyncService;

    /**
     * 每日凌晨 2 点同步考勤（开关关闭或上一轮未结束时跳过）
     */
    @Scheduled(cron = "0 0 2 * * ?")
    public void scan() {
        attendanceSyncService.triggerAuto();
    }
}
