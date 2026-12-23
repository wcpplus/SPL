package org.farm2.perf.constant;

import java.util.Set;

/**
 * 申诉工单域常量（P5-R3，详设 §20.1~20.4 拍板口径）。
 *
 * <p>独立常量类而非放进 domain：SuperDao 反射会把实体静态字段当表列处理
 * （INSERT 报 Unknown column 的既有纪律，与 PerfProcessConstants 同）。
 *
 * @author farm2-perf
 */
public final class PerfAppealConstants {

    private PerfAppealConstants() {
    }

    /*--------------------------------- 哨兵与骨架值 ---------------------------------*/

    /** 无处理人/无版本等统一哨兵 */
    public static final String NONE = "NONE";
    /** 骨架状态恒 1（工单终止走 ASTATE=5，不做逻辑删除） */
    public static final String STATE_ACTIVE = "1";
    /** 修改通道守卫占位值：2/3 态为 1，其余 NULL */
    public static final String WORKGUARD_ON = "1";

    /*--------------------------------- 工单状态 ASTATE（五码，§20.2 语义修订） ---------------------------------*/

    /** 1 待受理（本人撤回仅允许此态且 SOURCE=1） */
    public static final String ASTATE_PENDING = "1";
    /** 2 待处理（已分派，尚无草稿） */
    public static final String ASTATE_ASSIGNED = "2";
    /** 3 处理中（已保存过草稿） */
    public static final String ASTATE_HANDLING = "3";
    /** 4 已办结 */
    public static final String ASTATE_FINISHED = "4";
    /** 5 已终止（SELF 撤回/DESK 作废/STOP 强停三渠道，靠 CANCELSOURCE 区分） */
    public static final String ASTATE_TERMINATED = "5";

    /**
     * 未办结单点谓词：发布闸、处理菜单、强停扫描、删除测试统一引用，
     * 禁止各处自行枚举终态（§20.2 第 1 条纪律）。
     */
    public static final Set<String> OPEN_ASTATES = Set.of("1", "2", "3");
    /** 处理写口合法态（写口四步硬校第四步） */
    public static final Set<String> WRITABLE_ASTATES = Set.of("2", "3");

    /*--------------------------------- 终止来源 CANCELSOURCE ---------------------------------*/

    /** 本人撤回 */
    public static final String CANCEL_SOURCE_SELF = "SELF";
    /** 受理台作废 */
    public static final String CANCEL_SOURCE_DESK = "DESK";
    /** 周期强停 */
    public static final String CANCEL_SOURCE_STOP = "STOP";

    /*--------------------------------- 来源 SOURCE ---------------------------------*/

    /** 1 本人提交 */
    public static final String SOURCE_SELF = "1";
    /** 2 受理台代登记 */
    public static final String SOURCE_PROXY = "2";

    /*--------------------------------- 代登记联系渠道 CONTACTWAY ---------------------------------*/

    public static final String CONTACT_SELF = "SELF";
    public static final String CONTACT_PHONE = "PHONE";
    public static final String CONTACT_OFFLINE = "OFFLINE";
    public static final String CONTACT_EMAIL = "EMAIL";
    public static final String CONTACT_OTHER = "OTHER";

    /** 代登记合法渠道白名单（SOURCE=2 时入参必须命中） */
    public static final Set<String> PROXY_CONTACT_WAYS =
            Set.of(CONTACT_PHONE, CONTACT_OFFLINE, CONTACT_EMAIL, CONTACT_OTHER);

    /*--------------------------------- 日志动作 ACTION（十值，§20.2 第 2 条） ---------------------------------*/

    public static final String LOG_CREATE = "CREATE";
    public static final String LOG_ASSIGN = "ASSIGN";
    public static final String LOG_REASSIGN = "REASSIGN";
    public static final String LOG_SAVE_DRAFT = "SAVE_DRAFT";
    public static final String LOG_RESTORE = "RESTORE";
    public static final String LOG_RETURN = "RETURN";
    public static final String LOG_FINISH = "FINISH";
    /** 强停取消（R3d） */
    public static final String LOG_CANCEL = "CANCEL";
    /** 本人撤回（R3a） */
    public static final String LOG_WITHDRAW = "WITHDRAW";
    /** 受理台作废（R3b） */
    public static final String LOG_VOID = "VOID";

    /*--------------------------------- 文本长度（§20.3） ---------------------------------*/

    /** REASON/RESULT 服务端封顶 4000 字（前端同尺计数） */
    public static final int REASON_MAX_LEN = 4000;
    public static final int RESULT_MAX_LEN = 4000;
    /** 结果版本表 perf_rversion.REASON 列长度（varchar512）：办结意见全文存工单 RESULT，版本副本截此长度 */
    public static final int VERSION_REASON_MAX_LEN = 512;
    /** PROXYREASON/CANCELREASON/退回原因 512 字 */
    public static final int SHORT_REASON_MAX_LEN = 512;

    /**
     * 强停终止工单的线下救济固定提示（D9：强停取消原因带线下救济渠道）。
     * 拼在强停原因之后写入 CANCELREASON，员工"我的申诉"可见；超长时截断原因正文保本提示尾巴。
     */
    public static final String STOP_RELIEF_SUFFIX = "；如有异议请联系人事部门通过线下渠道处理";

    /*--------------------------------- 线下告知 NOTIFYJSON（R3b） ---------------------------------*/

    /** 单工单线下告知记录条数上限 */
    public static final int NOTIFY_RECORDS_MAX = 10;
    /** 告知方式文本长度 */
    public static final int NOTIFY_WAY_MAX_LEN = 32;
    /** 经办人姓名长度 */
    public static final int NOTIFY_OPERATOR_MAX_LEN = 64;

    /*--------------------------------- 快照块属主类型（perf_rsnapshot_chunk.OWNERKIND） ---------------------------------*/

    /** 申诉草稿块（R3b 改派/作废归档与物理删除已使用；R3c 草稿保存继续沿用） */
    public static final String SNAPSHOT_OWNER_KIND_APPEAL = "APPEAL";
    /** 申诉日志承载的大草稿块（取消/退回时块属主转移目标） */
    public static final String SNAPSHOT_OWNER_KIND_LOG = "LOG";

    /** DRAFTMETAJSON 结构版本（§20.3：旧形状读取显式报错重建，不静默容忍） */
    public static final int DRAFT_META_SCHEMA_VERSION = 1;

    /** 草稿快照在 DRAFTMETAJSON 中的逻辑键（全文单键，分块存 perf_rsnapshot_chunk） */
    public static final String DRAFT_SNAPSHOT_KEY = "DRAFT";

    /** DRAFTMETAJSON 根上的结构版本键，与快照逻辑键平级，遍历快照时必须显式跳过 */
    public static final String DRAFT_META_VERSION_KEY = "schemaVersion";

    /*--------------------------------- 处理任务（端点 11 tasks，R3c） ---------------------------------*/

    /** 任务列表 scope：待处理（2/3 态） */
    public static final String TASK_SCOPE_TODO = "todo";
    /** 任务列表 scope：已处理（4 已办结＋5 已终止同档展示，靠状态列标签区分） */
    public static final String TASK_SCOPE_DONE = "done";

    /** 公示申诉期周期态：申诉写动作唯一合法 CSTATE（读口放宽到 6/7/8） */
    public static final String CSTATE_PUBLICITY = "6";

    /**
     * scope 入参翻译为工单状态集合（服务层单点，非法值抛异常不静默回落）。
     * 1 态待受理无处理人，任何档位都不进处理人任务列表。
     * 仅两档：todo=2/3 待处理，done=4 已办结＋5 已终止合并展示（2026-11-24 拍板，
     * 原 all/cancelled 预留档前端零调用，随 includeCancelled 参数一并拆除）。
     */
    public static Set<String> taskScopeAstates(String scope) {
        String normalized = scope == null ? TASK_SCOPE_TODO : scope.trim().toLowerCase();
        return switch (normalized) {
            case TASK_SCOPE_TODO -> WRITABLE_ASTATES;
            case TASK_SCOPE_DONE -> Set.of(ASTATE_FINISHED, ASTATE_TERMINATED);
            default -> throw new IllegalArgumentException("非法的任务范围参数：" + scope);
        };
    }

    /*--------------------------------- 权限动作键（点码 128~132，注解统一引用常量不靠手抄） ---------------------------------*/

    public static final String ACTION_MINE = "perfAppeal.mine";
    public static final String ACTION_RECEIVE = "perfAppeal.receive";
    public static final String ACTION_ASSIGN = "perfAppeal.assign";
    public static final String ACTION_HANDLE = "perfAppeal.handle";
    public static final String ACTION_VOID = "perfAppeal.void";
    /** R3b 补充：受理台物理删除（仅 1/5 态，超管入口，点码 133） */
    public static final String ACTION_PURGE = "perfAppeal.purge";

    /** 物理删除合法态：1 待受理（误建清理）/5 已终止（作废后清理）；2/3/4 拒绝 */
    public static final Set<String> PURGE_ALLOWED_ASTATES = Set.of(ASTATE_PENDING, ASTATE_TERMINATED);
}
