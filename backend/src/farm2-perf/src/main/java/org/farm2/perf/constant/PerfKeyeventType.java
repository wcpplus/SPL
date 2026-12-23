package org.farm2.perf.constant;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 关键事件类型固定枚举（F4，D-89/A6）。
 *
 * <p>码即公式世界 has_event 条件使用的 EVENTTYPE 值，统一大写口径
 * {@code ^[A-Z][A-Z0-9_]{0,31}$}，与 perf_keyevent.EVENTTYPE 列注释、
 * 引擎 {@code CycleRuntimeDataProvider.eventsOf} 透传链路一致；大小写敏感的精确等值匹配
 * 决定了这里不能放开自由输入，新增类型只能发版改枚举。
 *
 * <p>{@link #NONE} 是普通功过哨兵：极性手工选择、不进 has_event 条件，
 * 但同样入字典供管理员登记（前端文案带"不参与事件条件"提示）。
 *
 * @author farm2-perf
 */
public enum PerfKeyeventType {

    /** 普通功过：极性手选，公式侧 has_event 不命中 */
    NONE("NONE", "普通功过", null),
    /** 客户表扬（正向，默认极性 1） */
    PRAISE("PRAISE", "客户表扬", "1"),
    /** 救火立功（正向，默认极性 1） */
    RESCUE("RESCUE", "救火立功", "1"),
    /** 客户投诉（负向，默认极性 2） */
    COMPLAINT("COMPLAINT", "客户投诉", "2"),
    /** 重大失误处罚（负向，默认极性 2） */
    PUNISH("PUNISH", "重大失误处罚", "2");

    /** EVENTTYPE 列口径正则（列宽 varchar(32)，首字母大写、余大写字母/数字/下划线） */
    public static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{0,31}$");

    private final String code;
    private final String label;
    /** 默认极性：1 正向、2 负向；null=登记时手工选择（NONE） */
    private final String defaultPolarity;

    PerfKeyeventType(String code, String label, String defaultPolarity) {
        this.code = code;
        this.label = label;
        this.defaultPolarity = defaultPolarity;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getDefaultPolarity() {
        return defaultPolarity;
    }

    /** 枚举声明顺序即字典/下拉展示顺序（NONE 打底，随后两正两负） */
    public static List<PerfKeyeventType> all() {
        return Arrays.asList(values());
    }

    /** 码是否合法：非空、符合大写正则且在枚举内（正则挡脏字符，枚举挡未发布码） */
    public static boolean isValidCode(String code) {
        return code != null && CODE_PATTERN.matcher(code).matches() && ofOrNull(code) != null;
    }

    /** 按码查枚举，非法码返回 null（服务层据此抛业务异常） */
    public static PerfKeyeventType ofOrNull(String code) {
        if (code == null) {
            return null;
        }
        for (PerfKeyeventType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }
}
