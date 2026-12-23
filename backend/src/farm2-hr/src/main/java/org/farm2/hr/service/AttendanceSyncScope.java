package org.farm2.hr.service;

/**
 * 考勤同步范围
 * <p>
 * 页面两个按钮与定时任务分别使用不同范围：机构/人员是「全量比对」，远端缺失项会被软删、
 * 管理员手工调整的部门与账号绑定会被覆盖，因此不与「同步考勤」合并执行。
 *
 * @author farm2-hr
 */
public enum AttendanceSyncScope {

    /**
     * 仅考勤：拉打卡时间窗（页面「同步考勤」）
     */
    CHECKINS("仅考勤"),

    /**
     * 机构与人员：全量比对后落 LOCAL_ORG / LOCAL_OUTER（页面「同步人员」）
     */
    ORGS_USERS("机构与人员"),

    /**
     * 机构、人员与考勤：每日定时任务使用
     */
    ALL("机构、人员与考勤");

    /**
     * 中文名（日志与摘要展示用）
     */
    private final String title;

    AttendanceSyncScope(String title) {
        this.title = title;
    }

    /**
     * 取值范围的中文名
     *
     * @return 中文名
     */
    public String getTitle() {
        return title;
    }
}
