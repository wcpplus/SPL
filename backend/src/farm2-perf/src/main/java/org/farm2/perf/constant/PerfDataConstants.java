package org.farm2.perf.constant;

import org.farm2.tools.caches.FarmCaches;

import java.util.Set;

/**
 * F6 数据注册与数据池服务层常量。
 *
 * <p>独立常量类而非放进 domain：SuperDao 反射会把实体静态字段当表列处理
 * （INSERT 报 Unknown column 的既有纪律，与 {@link PerfProcessConstants} 同口径）。
 *
 * @author farm2-perf
 */
public final class PerfDataConstants {

    private PerfDataConstants() {
    }

    /*--------------------------------- 哨兵与状态 ---------------------------------*/

    /** 无关联统一哨兵（公司级主体键亦用此值） */
    public static final String NONE = "NONE";
    /** 公司级主体的 SUBJECTKEY 恒为 NONE */
    public static final String COMPANY_SUBJECTKEY = NONE;

    /** 注册行状态：1 启用 */
    public static final String REG_STATE_ACTIVE = "1";
    /** 注册行状态：0 停用 */
    public static final String REG_STATE_DISABLED = "0";
    /** 注册行状态：9 删除（软删留痕；其池行由保留期清理兼扫） */
    public static final String REG_STATE_DELETED = "9";
    /** 注册行可编辑状态白名单（删除态只能查不能改） */
    public static final Set<String> REG_EDITABLE_STATES = Set.of(REG_STATE_ACTIVE, REG_STATE_DISABLED);

    /** 池行状态：1 有效 */
    public static final String POOL_STATE_ACTIVE = "1";
    /** 池行状态：9 作废（软删留痕，查询只认 1，物理删只认保留期清理） */
    public static final String POOL_STATE_CANCELLED = "9";

    /*--------------------------------- 注册准入 ---------------------------------*/

    /** 允许注册的指标值类型：3 数字、11 选项单选（其余类型不予注册） */
    public static final Set<String> REGISTERABLE_VALUE_TYPES = Set.of("3", "11");
    /** 数字型 */
    public static final String VALUE_TYPE_NUMBER = "3";
    /** 选项单选型 */
    public static final String VALUE_TYPE_OPTION = "11";

    /** 保留天数默认值（列 DEFAULT 365，服务端入参空白同样归一） */
    public static final int RETAIN_DAYS_DEFAULT = 365;

    /*--------------------------------- 接收批次（F6-2） ---------------------------------*/

    /** 单批行数上限（请求体校验，不依赖频控器总开关） */
    public static final int PUSH_MAX_LINES = 500;
    /** 批次号长度上限（与 perf_data_batch.BATCHID varchar(64) 对齐，入口显式拦截给干净文案） */
    public static final int BATCH_ID_MAX_LENGTH = 64;
    /** 批次态：1 全成 */
    public static final String BATCH_LSTATE_ALL_SUCCESS = "1";
    /** 批次态：2 部分成功（零行入库的全败也落此态，表无第三态） */
    public static final String BATCH_LSTATE_PARTIAL = "2";
    /** Excel 入口批次号前缀（拼毫秒+短 UUID 防同秒双击） */
    public static final String BATCH_PREFIX_EXCEL = "EXCEL-";
    /** 手工录入入口批次号前缀（拼毫秒+短 UUID 防同秒双击；每次提交独立批次，不撞幂等闸） */
    public static final String BATCH_PREFIX_MANUAL = "MANUAL-";
    //事件入口批次号无此前缀常量：REGKEY 重构后定为 "EVT-" + sha256 前 16 位（见 PerfDataInjectHandle#buildEventBatchId）

    /** 入池成功后的出站事件标记：Handle 见此不消费，防“入池→发事件→再入池”自激 */
    public static final String EVENT_PARAM_POOL_EMITTED = "pool_emitted";

    /*--------------------------------- 事件主体内置身份哨兵（SUBJECTPARAM 列存储值，F6-3） ---------------------------------*/

    /** 事件触发者（操作人登录名，取 F2Event#getActionUserKey） */
    public static final String SUBJECT_SRC_ACTION_USER = "__ACTION_USER__";
    /** 事件对象作者（对象所属人登录名，取 F2Event#getObjUserKey） */
    public static final String SUBJECT_SRC_OBJECT_USER = "__OBJECT_USER__";
    /** 事件对象 ID（取 F2Event.obj.id；与 SUBJECTPARAM 留空等效的显式选项） */
    public static final String SUBJECT_SRC_OBJECT_ID = "__OBJECT_ID__";
    /** 匿名操作人键（farm2-base F2EUser#getAnonymous 固定值，遇此视为内置身份缺席） */
    public static final String ANONYMOUS_USER_KEY = "0:ANONYMOUS";
    /** 业务发生日格式（yyyyMMdd，8 位） */
    public static final int OCCUR_DATE_LEN = 8;

    /*--------------------------------- 僵尸对账（列表红标，不阻断历史行保存） ---------------------------------*/

    /** 僵尸原因：指标值已删除/停用（注册坐标在 perf_ivalue 无 STATE=1 匹配） */
    public static final String ZOMBIE_IVALUE_LOST = "IVALUE_LOST";

    /*--------------------------------- 审计（perf_audit） ---------------------------------*/

    /** 审计对象类型：数据注册 */
    public static final String AUDIT_OBJTYPE = "REGDATA";
    public static final String ACT_REG_CREATE = "REGDATA_CREATE";
    public static final String ACT_REG_EDIT = "REGDATA_EDIT";
    public static final String ACT_REG_DELETE = "REGDATA_DELETE";
    public static final String ACT_VALUE_CANCEL = "REGDATA_VALUE_CANCEL";

    /*--------------------------------- 字段长度边界（与 DDL 对齐） ---------------------------------*/

    public static final int REGNAME_MAX_LEN = 128;
    public static final int EVENTKEY_MAX_LEN = 64;
    public static final int PARAM_MAX_LEN = 64;
    public static final int ALLOWEDUSERS_MAX_LEN = 1024;
    public static final int NOTE_MAX_LEN = 512;

    /*--------------------------------- 短缓存 key 拼装（四写路径精准单撕用） ---------------------------------*/

    /**
     * 事件身份查询缓存 key（F6-3 事件入口按 EVENTKEY 查启用注册行的穿透缓存）。
     */
    public static String eventCacheKey(String eventkey) {
        return FarmCaches.getKey("PDR", "EVENT", eventkey);
    }

    /**
     * 注册 key 查询缓存 key（F6-2 起 HTTP/Excel 统一按 REGKEY 定位注册行的穿透缓存）。
     */
    public static String regKeyCacheKey(String regKey) {
        return FarmCaches.getKey("PDR", "REGKEY", regKey);
    }
}
