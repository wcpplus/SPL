package org.farm2.hr.service;

import java.util.Map;

/**
 * 考勤同步服务（定时 + 人工两个按钮共用一套执行体，范围不同）
 * <p>
 * 执行链路按 {@link AttendanceSyncScope} 裁剪：
 * <ul>
 *     <li>定时（{@link #triggerAuto()}，{@link AttendanceSyncScope#ALL}）：
 *     {@code listOrgs → listUsers → listCheckins}；</li>
 *     <li>人工「同步考勤」（{@link #triggerManual(String, String)}，{@link AttendanceSyncScope#CHECKINS}）：
 *     只调 {@code listCheckins}，不动机构与人员；</li>
 *     <li>人工「同步人员」（{@link #triggerManualOrgsUsers(String, String)}，
 *     {@link AttendanceSyncScope#ORGS_USERS}）：只调 {@code listOrgs → listUsers}，不拉打卡。</li>
 * </ul>
 * 拆开的原因：机构与人员是全量比对，远端缺失项会被软删、管理员手工调整的部门与绑定会被覆盖，
 * 不该被一次“刷新考勤”顺手执行。
 * <p>
 * 打卡流水由 {@code HrOpenApiDataHandle} 按 (人, 日) 聚合为天级记录幂等入库。
 * <p>
 * 并发控制：同一时刻只允许一轮同步在跑（两个按钮与定时共用同一把锁），重复触发直接拒绝。
 *
 * @author farm2-hr
 */
public interface AttendanceSyncServiceInter {

    /**
     * 定时触发（受参数 {@code farm2.config.hr.attendance.syncEnable} 控制，关闭时直接跳过）
     *
     * @return true=已受理；false=开关关闭或上一轮未结束
     */
    boolean triggerAuto();

    /**
     * 人工触发同步考勤（页面「同步考勤」按钮）
     * <p>
     * 只拉打卡时间窗，不动机构与人员，因此不会覆盖管理员手工调整的部门树与账号绑定。
     *
     * @param operatorKey  操作者登录名（留痕）
     * @param operatorName 操作者姓名（留痕）
     * @return true=已受理；false=上一轮未结束
     */
    boolean triggerManual(String operatorKey, String operatorName);

    /**
     * 人工触发同步机构与人员（页面「同步人员」按钮）
     * <p>
     * 全量比对后写 LOCAL_ORG / LOCAL_OUTER：远端已无的机构与账号会被软删，
     * 已绑定账号的 LOGINNAME 不受影响；不拉打卡。
     *
     * @param operatorKey  操作者登录名（留痕）
     * @param operatorName 操作者姓名（留痕）
     * @return true=已受理；false=上一轮未结束
     */
    boolean triggerManualOrgsUsers(String operatorKey, String operatorName);

    /**
     * 当前同步状态（大写键，供前端轮询展示）
     * <p>
     * 结构：RUNNING / TRIGGER / OPERATOR / STARTEDAT / FINISHEDAT / WINDOWDAYS /
     * SWITCHENABLED / SCOPE（{@link AttendanceSyncScope} 名称）/
     * CHANNELS（每个渠道含 SOURCE、SOURCENAME、ENABLED；机构/人员范围含 ORGS、USERS，
     * 考勤范围含 CHECKINS，失败含 ERROR，未启用含 SKIPPED）。
     *
     * @return 状态快照
     */
    Map<String, Object> getState();

    /**
     * 是否有同步正在执行
     *
     * @return true=执行中
     */
    boolean isRunning();
}
