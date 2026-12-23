package org.farm2.perf.treview.constant;

/**
 * 人才盘点常量（P6-1）。业务常量集中于此，domain 实体保持纯字段（SuperDao 反射会把静态字段当表列）。
 *
 * @author farm2-perf
 */
public final class PerfTreviewConstants {

    private PerfTreviewConstants() {
    }

    /** 无关联哨兵（规范：无关联值统一 'NONE'，不用 NULL） */
    public static final String NONE = "NONE";

    /** 人才标签字典实体（Runner 启动供给，管理员可继续增删改字典项） */
    public static final String TALENT_TAG_DICT = "PERF_TALENT_TAG";

    /** 盘点项目业务态 TSTATE：0草稿、1盘点中、2已定稿、9作废（通用 STATE 列恒 1） */
    public static final String TSTATE_DRAFT = "0";
    public static final String TSTATE_RUNNING = "1";
    public static final String TSTATE_FINALIZED = "2";
    public static final String TSTATE_VOID = "9";

    /** 缺数态 MISS：0有等次、1依法不定档、2无考核数据 */
    public static final String MISS_NORMAL = "0";
    public static final String MISS_EXEMPT = "1";
    public static final String MISS_NO_DATA = "2";

    /** 格位来源类型 SOURCETYPE：1自动落格、2被拖动过、3纯人工安置 */
    public static final String SOURCE_AUTO = "1";
    public static final String SOURCE_MOVED = "2";
    public static final String SOURCE_MANUAL = "3";

    /** 配额类型 QUOTATYPE：0不限、1按人数、2按比例 */
    public static final String QUOTA_NONE = "0";
    public static final String QUOTA_HEADCOUNT = "1";
    public static final String QUOTA_RATIO = "2";

    /** 成员入册方式 JOINSOURCE */
    public static final String JOIN_ORG = "org";
    public static final String JOIN_POST = "post";
    public static final String JOIN_MANAGER = "manager";
    public static final String JOIN_MANUAL = "manual";
    public static final String JOIN_IMPORT = "import";

    /**
     * 留痕动作词汇表（L3，前后端共用，勿随意增删；从格/到格用 BEFOREVAL/AFTERVAL 同构承载）。
     */
    public static final class Action {
        /** 拖动挪格 */
        public static final String MOVE = "MOVE";
        /** 手动安置 */
        public static final String PLACE = "PLACE";
        /** 一键恢复 */
        public static final String RESTORE = "RESTORE";
        /** 全部重算 */
        public static final String RECALC = "RECALC";
        /** 贴/撤标签 */
        public static final String TAG = "TAG";
        /** 移出名单 */
        public static final String REMOVE = "REMOVE";
        /** 定稿 */
        public static final String FINALIZE = "FINALIZE";
        /** 定稿退回 */
        public static final String REOPEN = "REOPEN";
        /** 作废 */
        public static final String VOID = "VOID";
        /** 名单修订 */
        public static final String MEMBER_REVISE = "MEMBER_REVISE";

        private Action() {
        }
    }

    /** 权限点 key（与 farm2_auth_actions.ACTIONS 播种一致） */
    public static final class Perm {
        public static final String QUERY = "perftreview.query";
        public static final String EDIT = "perftreview.edit";
        public static final String MEMBER = "perftreview.member";
        public static final String CALIBRATE = "perftreview.calibrate";
        public static final String FINALIZE = "perftreview.finalize";
        public static final String DRILL = "perftreview.drill";

        private Perm() {
        }
    }
}
