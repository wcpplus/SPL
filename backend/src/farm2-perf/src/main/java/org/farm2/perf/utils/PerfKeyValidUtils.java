package org.farm2.perf.utils;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 绩效域 key 校验工具（P1 落地，P3 公式引擎复用）
 * <p>
 * R27（2026-10-25）：公式世界内一切标识符统一小写——INDKEY/GRPKEY/UNITKEY/PROKEY 与
 * VALUEKEY 同规则：小写字母开头的小写字母/数字/下划线 2~64 位，且不得撞保留词黑名单
 * （黑名单小写存储、比对 toLowerCase，全份共用）。目标标签 TAGKEY 只校格式不过黑名单。
 *
 * @author farm2-perf
 */
public class PerfKeyValidUtils {

    /**
     * 公式 key 格式：小写字母开头，小写字母/数字/下划线，2~64 位（R27 统一小写）。
     * 注意：R28 的 16 位上限只落 GRPKEY/UNITKEY（见 SHORT_KEY_PATTERN），
     * 本 Pattern 被 PROKEY/INDKEY/VALUEKEY 复用，不可在此收紧；
     * INDKEY/VALUEKEY 手填仍 2~64 位（P2-20 改判），仅自动生成格式随 F4 换代为 i###/v###
     * （i/v+3 位数字天然过本 Pattern，无需新增校验形态）。
     */
    private static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,63}$");
    /** 短码 key 格式（R28）：同小写规则但上限 16 位，仅 GRPKEY/UNITKEY（F3） */
    private static final Pattern SHORT_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,15}$");
    /** 标签 key 格式：同小写规则（标签不进公式，黑名单另说） */
    private static final Pattern LOWER_KEY_PATTERN = KEY_PATTERN;
    /** 选项存值格式：opt_+8 位小写字母/数字（R23 选项型值，稳定锚点） */
    private static final Pattern OPTION_VALUE_PATTERN = Pattern.compile("^opt_[a-z0-9]{8}$");

    /**
     * 保留词黑名单（小写存储，校验时 toLowerCase 比对）：
     * 参数空间前缀(param/sheet)、坐标轴词(grp/unit/item)、
     * 内置量(total/maxscore/initscore/coef/targetval/baseval/stretchval/unit)、
     * 空值约定(none)、聚合与公式函数名（蛇形小写，R27）、AI 指标级占位符(indicator_name/indicator_score)、
     * param 来源枚举词(org/history，防与用户 key 混淆)。
     * 注意 value 不能入黑名单——单值指标默认 VALUEKEY 就是 value。
     */
    private static final Set<String> RESERVED_WORDS = Set.of(
            "param", "sheet", "grp", "unit", "item", "total", "maxscore", "initscore",
            "targetval", "baseval", "stretchval", "coef", "none",
            "sum", "avg", "max", "min", "count", "if", "case_range",
            "trimmean", "median", "count_ratio",
            "indicator_name", "indicator_score", "org", "history");

    private PerfKeyValidUtils() {
    }

    /** 公式 key 格式是否合法（小写规则，R27；不含黑名单） */
    public static boolean isValidKeyFormat(String key) {
        return key != null && KEY_PATTERN.matcher(key).matches();
    }

    /** 是否撞保留词黑名单（不区分大小写） */
    public static boolean isReserved(String key) {
        return key != null && RESERVED_WORDS.contains(key.toLowerCase());
    }

    /** 短码 key 格式是否合法（R28：2~16 位，仅 GRPKEY/UNITKEY；不含黑名单判断） */
    public static boolean isValidShortKeyFormat(String key) {
        return key != null && SHORT_KEY_PATTERN.matcher(key).matches();
    }

    /**
     * 校验公式 key（INDKEY/GRPKEY/UNITKEY/PROKEY 通用）：小写格式 + 黑名单，
     * 不合法直接抛业务异常。
     *
     * @param key     待校验 key
     * @param keyName 中文名（报错提示用，如"指标key"）
     */
    public static void validateFormulaKey(String key, String keyName) {
        if (!isValidKeyFormat(key)) {
            throw new RuntimeException(keyName + "须为小写字母开头的小写字母/数字/下划线(2~64位):" + key);
        }
        if (isReserved(key)) {
            throw new RuntimeException(keyName + "撞保留词，请换一个:" + key);
        }
    }

    /**
     * 校验短码 key（R28，仅 GRPKEY/UNITKEY）：小写格式 2~16 位 + 黑名单。
     * 自动短码 g/u+3 位数字与此同口径；手填语义小写词也走这里。
     */
    public static void validateShortKey(String key, String keyName) {
        if (key == null || !SHORT_KEY_PATTERN.matcher(key).matches()) {
            throw new RuntimeException(keyName + "须为小写字母开头的小写字母/数字/下划线(2~16位):" + key);
        }
        if (isReserved(key)) {
            throw new RuntimeException(keyName + "撞保留词，请换一个:" + key);
        }
    }

    /**
     * 校验标签 key：只校小写格式，不过黑名单（标签不进公式）
     */
    public static void validateTagKey(String key) {
        if (key == null || !LOWER_KEY_PATTERN.matcher(key).matches()) {
            throw new RuntimeException("标签key须为小写字母开头的小写字母/数字/下划线(2~64位):" + key);
        }
    }

    /**
     * 校验指标值 key（R23）：规则同公式 key（R27 后两类完全同构）。
     *
     * @param key     待校验 key
     * @param keyName 中文名（报错提示用，如"值key"）
     */
    public static void validateValueKey(String key, String keyName) {
        validateFormulaKey(key, keyName);
    }

    /** 选项存值格式：opt_+8 位小写/数字（选项 value 自动生成锁定） */
    public static boolean isValidOptionValue(String value) {
        return value != null && OPTION_VALUE_PATTERN.matcher(value).matches();
    }
}
