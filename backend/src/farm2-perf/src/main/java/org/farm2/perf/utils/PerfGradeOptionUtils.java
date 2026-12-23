package org.farm2.perf.utils;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.farm2.perf.dto.PerfGradeItem;
import org.farm2.perf.dto.cycle.ConfSnapshot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 等次档字典读取与展示名解析（P5-R2c 收口）。
 * 校准结果表、对外公示名单、本人结果三处共用同一口径：不定档项目恒显“不定档”，
 * 信封外异常 key 回落原值不吞数据，坏信封降级为空选项（合法性归项目保存闸）。
 *
 * @author farm2-perf
 */
public final class PerfGradeOptionUtils {

    /** 不定档项目统一展示文案（详设 §6.2） */
    public static final String NO_GRADE_TEXT = "不定档";

    private PerfGradeOptionUtils() {
    }

    /** 从冻结信封取档字典（按 sort 保序）；不定档/坏信封/无信封返回空表 */
    public static List<PerfGradeItem> gradeItems(ConfSnapshot snapshot) {
        ConfSnapshot.Project project = snapshot == null ? null : snapshot.getProject();
        if (project == null || project.isNoGrade()
                || project.getGradeJson() == null || project.getGradeJson().isBlank()) {
            return List.of();
        }
        try {
            JSONObject envelope = JSON.parseObject(project.getGradeJson());
            JSONArray grades = envelope == null ? null : envelope.getJSONArray("grades");
            if (grades == null || grades.isEmpty()) {
                return List.of();
            }
            List<PerfGradeItem> items = new ArrayList<>(grades.toJavaList(PerfGradeItem.class));
            items.sort(Comparator.comparing(PerfGradeItem::getSort,
                    Comparator.nullsLast(Integer::compareTo)));
            return items;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    /** 等次 key → 展示名映射（保序） */
    public static Map<String, String> gradeNameMap(ConfSnapshot snapshot) {
        Map<String, String> names = new LinkedHashMap<>();
        for (PerfGradeItem item : gradeItems(snapshot)) {
            names.put(item.getKey(), item.getName());
        }
        return names;
    }

    /**
     * 等次展示值：不定档项目固定“不定档”；空等次返回 null（前端显“—”）；
     * 信封查不到的 key 回落原值。
     */
    public static String displayName(boolean noGrade, String grade, Map<String, String> gradeNames) {
        if (noGrade) {
            return NO_GRADE_TEXT;
        }
        if (grade == null || grade.isBlank()) {
            return null;
        }
        return gradeNames.getOrDefault(grade, grade);
    }
}
