package org.farm2.perf.constant;

/**
 * P5-R4 正式发布·结果规则·点评面谈域常量。
 *
 * <p>独立常量类而非放进 domain：SuperDao 反射会把实体静态字段当表列处理
 * （INSERT 报 Unknown column 的既有纪律，与 {@link PerfAppealConstants} 同）。
 *
 * @author farm2-perf
 */
public final class PerfR4Constants {

    private PerfR4Constants() {
    }

    /*--------------------------------- 权限动作键（点码 125/134~138，注解统一引用常量不靠手抄） ---------------------------------*/

    /** 125 正式发布（028 子按钮；种为具体点码后 028 的 perfCycle* 通配对它收口，须显式授权） */
    public static final String ACTION_PUBLISH = "perfCycle.publish";
    /** 138 强制发布：只越过双期限，未办结申诉与结果完整性仍硬拦截；独立授权且原因必填。 */
    public static final String ACTION_FORCE_PUBLISH = "perfCycle.forcePublish";
    /** 134 结果规则执行记录查询（028 下独立菜单 /system/perfrrun，不授 ROLE-EMP） */
    public static final String ACTION_RUN_QUERY = "perfRrule.runQuery";
    /** 135 结果事件手工重试（134 子按钮，仅待人工记录） */
    public static final String ACTION_RUN_RETRY = "perfRrule.runRetry";
    /** 136 点评面谈统一父菜单（P6-8：点评人办理入口，不提供管理员全量视角） */
    public static final String ACTION_INTERVIEW_MANAGE = "perfInterview.manage";
    /** 137 参与权限（136 子权限，默认授 ROLE-EMP；P6-8 起被点评人仅只读查看，仍须满足记录身份） */
    public static final String ACTION_INTERVIEW_MINE = "perfInterview.mine";

    /*--------------------------------- 周期态 CSTATE（发布 6→7） ---------------------------------*/

    /** 公示中（发布唯一合法来源态） */
    public static final String CSTATE_PUBLICITY = "6";
    /** 已发布（终态，结果定格） */
    public static final String CSTATE_PUBLISHED = "7";
    /** 已停止（终态，不可发布） */
    public static final String CSTATE_STOPPED = "8";

    /*--------------------------------- 考核表态 SSTATE（普通表 6→7，特殊处理 9 不动） ---------------------------------*/

    /** 公示中 */
    public static final String SSTATE_PUBLICITY = "6";
    /** 已发布（正常表发布后落此态；点评面谈完成后正常表再 7→8） */
    public static final String SSTATE_PUBLISHED = "7";
    /** 特殊处理（EXEMPTTYPE≠0）恒态，发布与点评面谈完成都不抹身份 */
    public static final String SSTATE_EXEMPT = "9";
    /** 正常考核表点评面谈完成后态（R4d） */
    public static final String SSTATE_FINISHED = "8";

    /*--------------------------------- 点评面谈确认与审计动作 ---------------------------------*/

    /** 正式发布（CYCLE 对象，6→7） */
    public static final String AUDIT_PUBLISH = "PUBLISH";
    /** 强制发布（仅越过双期限；审计 reason 存强制原因） */
    public static final String AUDIT_FORCE_PUBLISH = "FORCE_PUBLISH";
    /** P6-8：点评人单方确认提交 */
    public static final String AUDIT_SIGN_RATER = "SIGN_RATER";
    public static final String AUDIT_INTERVIEW_COMPLETE = "COMPLETE";
    public static final String AUDIT_INTERVIEW_REOPEN = "REOPEN";
    /** P7-2：智能点评素材拉取（SHEET 对象；after 只记 appKey 与篇幅，不记素材正文） */
    public static final String AUDIT_INTERVIEW_AI_DRAFT = "INTERVIEW_AI_DRAFT";

    /*--------------------------------- perf_rrun 执行记录（R4b/R4c） ---------------------------------*/

    /** RSTATE 0 待发射（发布同事务生成的初始态） */
    public static final String RSTATE_PENDING = "0";
    /** RSTATE 1 发射中（已认领） */
    public static final String RSTATE_CLAIMED = "1";
    /** RSTATE 2 已发射（事件总线回执接受） */
    public static final String RSTATE_EMITTED = "2";
    /** RSTATE 3 待人工核对（队列满/构建失败/巡检超时转人工） */
    public static final String RSTATE_MANUAL = "3";

    /** EXECKEY 拼装分隔符（RULEID:CYCLEID:SHEETID，最长 98 字符，varchar128 够用） */
    public static final String EXECKEY_SEP = ":";

    /*--------------------------------- 自动发布扫描器 ---------------------------------*/

    /** 单轮候选上限（与 F5 扫描器批 50 同口径，单行异常隔离，本行下轮再捞） */
    public static final int PUBLISH_SCAN_BATCH = 50;
}
