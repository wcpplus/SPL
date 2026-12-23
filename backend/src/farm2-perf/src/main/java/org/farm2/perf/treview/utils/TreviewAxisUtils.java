package org.farm2.perf.treview.utils;

import com.alibaba.fastjson2.JSON;
import org.farm2.perf.treview.constant.PerfTreviewConstants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 轴配置解析与校验（TR-3/5/6/34）。落库形态为 JSON 字符串，本类承担形状校验、
 * 绑定唯一性校验、等次→轴档映射。无状态静态工具。
 *
 * @author farm2-perf
 */
public final class TreviewAxisUtils {

    /** 轴档数下限/上限（宫格上限 6×6=36） */
    public static final int MIN_BINS = 2;
    public static final int MAX_BINS = 6;

    private TreviewAxisUtils() {
    }

    /** 反序列化轴配置（非法 JSON 抛中文异常） */
    public static AxisConfig parse(String json) {
        if (json == null || json.isBlank()) {
            throw new RuntimeException("轴配置为空");
        }
        try {
            AxisConfig config = JSON.parseObject(json.trim(), AxisConfig.class);
            if (config == null || config.getBins() == null) {
                throw new RuntimeException("轴配置结构不完整");
            }
            return config;
        } catch (RuntimeException e) {
            throw new RuntimeException("轴配置不是合法 JSON：" + e.getMessage());
        }
    }

    /** 序列化为落库字符串 */
    public static String stringify(AxisConfig config) {
        return JSON.toJSONString(config);
    }

    /** 生成轴档身份 binId（复制项目时重新生成，杜绝跨项目引用混淆） */
    public static String newBinId() {
        return "b" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    /**
     * 保存前校验轴配置，返回归一化后的配置（补默认配额类型）。
     * 校验：档数 2~6、档名非空同轴不重名、同等次同轴最多绑一个轴档（TR-6 唯一绑定拒保存）。
     */
    public static AxisConfig validate(AxisConfig c) {
        List<AxisConfig.AxisBin> bins = c.getBins();
        if (bins == null || bins.size() < MIN_BINS || bins.size() > MAX_BINS) {
            throw new RuntimeException("轴档数量必须在 " + MIN_BINS + "~" + MAX_BINS + " 个之间，当前 "
                    + (bins == null ? 0 : bins.size()) + " 个");
        }
        Set<String> nameSeen = new HashSet<>();
        Set<String> gradeSeen = new HashSet<>();
        int sort = 1;
        for (AxisConfig.AxisBin bin : bins) {
            if (bin.getBinName() == null || bin.getBinName().isBlank()) {
                throw new RuntimeException("存在未命名的轴档");
            }
            if (!nameSeen.add(bin.getBinName().trim())) {
                throw new RuntimeException("同轴轴档名称重复：" + bin.getBinName());
            }
            bin.setBinName(bin.getBinName().trim());
            if (bin.getBinId() == null || bin.getBinId().isBlank()) {
                bin.setBinId(newBinId());
            }
            bin.setSortCode(sort++);
            if (bin.getQuotaType() == null || bin.getQuotaType().isBlank()) {
                bin.setQuotaType(PerfTreviewConstants.QUOTA_NONE);
            }
            if (bin.getBindGrades() != null) {
                for (String grade : bin.getBindGrades()) {
                    if (!gradeSeen.add(grade)) {
                        throw new RuntimeException("等次 " + grade + " 在同一根轴上绑定了多个轴档，"
                                + "同一等次最多绑一个轴档，否则一人会算出两个坐标");
                    }
                }
            } else {
                bin.setBindGrades(new ArrayList<>());
            }
        }
        // 绑周期轴必须有周期 ID；纯命名轴归一 NONE
        if (c.isBindCycle()) {
            if (c.getCycleId() == null || c.getCycleId().isBlank()
                    || PerfTreviewConstants.NONE.equals(c.getCycleId())) {
                throw new RuntimeException("绑定周期的轴必须选择具体周期");
            }
        } else {
            c.setCycleId(PerfTreviewConstants.NONE);
            c.setGradePool(new ArrayList<>());
        }
        return c;
    }

    /** 等次 key → 轴档 binId 映射（未绑定的等次不在 Map 中，调用方据此判漏绑/待归置） */
    public static Map<String, String> gradeToBinMap(AxisConfig c) {
        Map<String, String> map = new HashMap<>();
        for (AxisConfig.AxisBin bin : c.getBins()) {
            for (String grade : bin.getBindGrades()) {
                map.put(grade, bin.getBinId());
            }
        }
        return map;
    }

    /** 按等次定位轴档；无绑定返回 NONE */
    public static String locateBin(AxisConfig c, String gradeKey) {
        if (gradeKey == null || PerfTreviewConstants.NONE.equals(gradeKey)) {
            return PerfTreviewConstants.NONE;
        }
        return gradeToBinMap(c).getOrDefault(gradeKey, PerfTreviewConstants.NONE);
    }

    /** 漏绑等次：gradePool 里存在但没有任何轴档绑定的等次 key（TR-6 漏绑告警） */
    public static List<String> unboundGrades(AxisConfig c) {
        Set<String> bound = new HashSet<>(gradeToBinMap(c).keySet());
        List<String> out = new ArrayList<>();
        for (AxisConfig.GradeOption g : c.getGradePool()) {
            if (!bound.contains(g.getGradeKey())) {
                out.add(g.getGradeKey());
            }
        }
        return out;
    }

    /** binId → 轴档对象快速索引 */
    public static Map<String, AxisConfig.AxisBin> binIndex(AxisConfig c) {
        Map<String, AxisConfig.AxisBin> map = new LinkedHashMap<>();
        for (AxisConfig.AxisBin bin : c.getBins()) {
            map.put(bin.getBinId(), bin);
        }
        return map;
    }
}
