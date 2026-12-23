package org.farm2.perf.constant;

import org.farm2.perf.domain.PerfSharedScore;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * F7-S4：共评行 perf_shared_score 的槽级来源约定。
 *
 * <p>行级 SRCTYPE 是看板索引（1 人工 / 2 含系统槽），槽级真相存 MODJSON 每个值槽的 mark：
 * 历史 mark 无 source 字段时读取侧一律兜底视同 {@link #MANUAL}（人工保护口径）。
 *
 * @author farm2-perf
 */
public final class PerfSharedSource {

    private PerfSharedSource() {
    }

    /** MODJSON mark 内来源字段名 */
    public static final String MARK_SOURCE = "source";
    /** MODJSON mark 内系统来源池行 ID 集合字段名 */
    public static final String MARK_SRC_IDS = "srcIds";
    /** 人工槽（含历史无 source 标记的槽） */
    public static final String MANUAL = "manual";
    /** 系统提取槽 */
    public static final String SYSTEM = "system";
    /** 系统槽痕迹展示名（MODJSON mark.name） */
    public static final String SYSTEM_MARK_NAME = "系统采集";
    /** 行级来源列：纯人工 */
    public static final String ROW_MANUAL = "1";
    /** 行级来源列：行内含 ≥1 个系统槽（纯系统/人系混合） */
    public static final String ROW_SYSTEM = "2";

    /**
     * 按槽级痕迹全量重算行级来源列（不做增量假设）：任一系统槽→SRCTYPE=2，否则降级 1；
     * SRCIDS=行内全部系统槽池行 ID 并集（1024 截断兜底）。人工保存与系统写入两条路径共用同一把尺。
     *
     * @param mod MODJSON 内存态（fastjson JSONObject 或 LinkedHashMap 均可，value 为槽 mark Map）
     */
    @SuppressWarnings("unchecked")
    public static void recalcRowSource(PerfSharedScore row, Map<String, ?> mod) {
        boolean hasSystem = false;
        Set<String> allSrcIds = new LinkedHashSet<>();
        if (mod != null) {
            for (Object rawMark : mod.values()) {
                if (!(rawMark instanceof Map<?, ?> mark)) {
                    continue;
                }
                if (SYSTEM.equals(mark.get(MARK_SOURCE))) {
                    hasSystem = true;
                    Object ids = mark.get(MARK_SRC_IDS);
                    if (ids instanceof List<?> list) {
                        for (Object id : list) {
                            if (id != null && !id.toString().isBlank()) {
                                allSrcIds.add(id.toString());
                            }
                        }
                    }
                }
            }
        }
        row.setSrctype(hasSystem ? ROW_SYSTEM : ROW_MANUAL);
        row.setSrcids(hasSystem ? joinSrcIds(allSrcIds) : null);
    }

    /**
     * SRCIDS 逗号拼接；超 1024 按整 ID 前缀截断（不产生半 ID）。纯函数，
     * 系统票（perf_score）与共评行（perf_shared_score）共用同一长度口径。
     */
    public static String joinSrcIds(Set<String> srcIds) {
        String joined = String.join(",", srcIds);
        if (joined.length() <= SRCIDS_MAX_LEN) {
            return joined;
        }
        StringBuilder sb = new StringBuilder();
        for (String id : srcIds) {
            int add = id.length() + (sb.length() == 0 ? 0 : 1);
            if (sb.length() + add > SRCIDS_MAX_LEN) {
                break;
            }
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.toString();
    }

    /** SRCIDS 列长度上限（varchar(1024)） */
    public static final int SRCIDS_MAX_LEN = 1024;
}

