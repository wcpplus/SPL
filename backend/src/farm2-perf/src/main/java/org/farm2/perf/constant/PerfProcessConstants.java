package org.farm2.perf.constant;

import java.math.BigDecimal;
import java.util.Set;

/**
 * F4 过程数据（check-in/keyevent）服务层常量。
 *
 * <p>独立常量类而非放进 domain：SuperDao 反射会把实体静态字段当表列处理
 * （INSERT 报 Unknown column 的既有纪律）。
 *
 * @author farm2-perf
 */
public final class PerfProcessConstants {

    private PerfProcessConstants() {
    }

    /*--------------------------------- 字典自供给（D-89） ---------------------------------*/

    /** 字典实体标识（farm2_auth_dicentity.KEYID），前端下拉按此标识取字典项 */
    public static final String DICT_ENTITY_KEY = "PERF_KEYEVENT_TYPE";
    /** 字典实体名称（首次供给时写入 NAME） */
    public static final String DICT_ENTITY_NAME = "关键事件类型";
    /** 字典实体类型（框架默认值逻辑已注释，必须显式赋值） */
    public static final String DICT_ENTITY_TYPE = "1";

    /** 特殊处理原因字典实体标识（花名册特殊处理取值域；前端 perfcycle.ts 同字符串） */
    public static final String EXEMPT_DICT_ENTITY_KEY = "PERF_EXEMPT_TYPE";
    /** 特殊处理原因字典实体名称（首次供给时写入 NAME，与 v0.0.5-v0.0.6 增量 SQL 种子一致） */
    public static final String EXEMPT_DICT_ENTITY_NAME = "特殊处理原因";

    /*--------------------------------- Runner 合成身份（审查 M2） ---------------------------------*/

    /** 启动期无线程登录人，Runner 自行合成的系统账号登录名（与 F5 扫描器同口径） */
    public static final String SYSTEM_LOGIN = "SYSTEM";
    /** 合成身份显示名 */
    public static final String SYSTEM_NAME = "系统";
    /** 合成身份类型 9=接口/系统触发（FarmUserContext.type） */
    public static final String SYSTEM_TYPE = "9";

    /*--------------------------------- 哨兵与骨架值 ---------------------------------*/

    /** 无关联目标/无外部台账关联时的统一哨兵 */
    public static final String NONE = "NONE";
    /** 骨架状态恒 1 */
    public static final String STATE_ACTIVE = "1";

    /*--------------------------------- 写门禁（审查 M1：双白名单） ---------------------------------*/

    /** 允许写过程数据的周期态：2 确认中、3 执行中、4 评价中（1 待启动/8 已停止拒写） */
    public static final Set<String> WRITABLE_CSTATES = Set.of("2", "3", "4");
    /** 允许写过程数据的考核表态：1~4（5 待校准已定格、9 特殊处理拒写；6/7/8 为 P5 未来态同样不在白名单） */
    public static final Set<String> WRITABLE_SSTATES = Set.of("1", "2", "3", "4");

    /*--------------------------------- 095 我的绩效列表分档 ---------------------------------*/

    /**
     * 默认“绩效记录”档：1~6 未结束周期 + 7 已发布。
     * 已发布是员工查看成绩的主入口，不能再默认藏进历史档；这里只管列表展示，不改变 7 属流程终态的事实。
     */
    public static final Set<String> MINE_NORMAL_CSTATES = Set.of("1", "2", "3", "4", "5", "6", "7");
    /** “已停止”档：仅 8 已停止。 */
    public static final Set<String> MINE_STOPPED_CSTATES = Set.of("8");

    /** 流程终态：7 已发布、8 已停止；申诉等生命周期判断继续使用本常量，不受列表分档影响。 */
    public static final Set<String> FINISHED_CSTATES = Set.of("7", "8");

    /**
     * 本人/上级可见成绩列的周期态（D1 拍板）：仅 6 公示中、7 已发布。
     * 校准期 5 保密；8 已停止按 D2 严格不可读（强停关闭结果入口，只留过程数据）。
     */
    public static final Set<String> SCORE_VISIBLE_CSTATES = Set.of("6", "7");
    /**
     * mineConfirm 在成绩不可见周期必须剥离的五列（P5-R2c S2 修复）：
     * DataResult 行键为大写列名；防列表接口在公示前泄漏总分/等次/排名/系数。
     */
    public static final Set<String> CONFIDENTIAL_SHEET_COLUMNS =
            Set.of("TOTALSCORE", "GRADE", "ORIGRADE", "RANKNO", "COEF");

    /*--------------------------------- check-in 字段边界 ---------------------------------*/

    /** 沟通内容最大长度（perf_checkin.CONTENT varchar(1024)） */
    public static final int CONTENT_MAX_LEN = 1024;
    /** 进度下限 0 */
    public static final BigDecimal PROGRESS_MIN = BigDecimal.ZERO;
    /** 进度上限 100（列 decimal(5,2)） */
    public static final BigDecimal PROGRESS_MAX = new BigDecimal("100");
    /** 风险标记合法值：1 有风险、0 无 */
    public static final Set<String> RISK_FLAGS = Set.of("0", "1");
    public static final String RISK_YES = "1";
    public static final String RISK_NO = "0";

    /*--------------------------------- keyevent 字段边界 ---------------------------------*/

    /** 事件发生日定长 yyyyMMdd（perf_keyevent.EVENTDATE varchar(8)） */
    public static final int EVENTDATE_LEN = 8;
    /** 极性合法值：1 正向（功）、2 负向（过） */
    public static final Set<String> POLARITIES = Set.of("1", "2");
    /** 事件等级下限（默认 1，越大越重） */
    public static final int EVENT_LEVEL_MIN = 1;
    /** 事件等级上限 */
    public static final int EVENT_LEVEL_MAX = 9;
    /** 事件等级默认值（列 DEFAULT 1，入参空白归一） */
    public static final int EVENT_LEVEL_DEFAULT = 1;
}
