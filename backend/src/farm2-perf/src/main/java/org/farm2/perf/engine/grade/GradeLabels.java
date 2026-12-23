package org.farm2.perf.engine.grade;

import org.farm2.perf.engine.aggr.BigDecimalMath;
import org.farm2.perf.engine.model.grade.GradeBranch;
import org.farm2.perf.engine.model.grade.GradeNode;

import java.math.BigDecimal;
import java.util.List;

/**
 * 分档树路径标签生成器（F4；R02 审查建议 9：v2 规则节点无池名，F6b 时间线/不入档路径
 * 需要确定性、与语言一致的生成式中文标签）。
 *
 * @author farm2-perf
 */
final class GradeLabels {

    private GradeLabels() {
    }

    static String rule(String type) {
        return switch (type) {
            case "score" -> "分数归类";
            case "rank" -> "排序归类";
            default -> "条件归类";
        };
    }

    /** 分支短标签（路径段用）：分数[70,+∞) / 排序名额·比例10% / 条件#2 */
    static String branch(GradeBranch b, int index, GradeNode content) {
        if (b.getSlot() != null) {
            return "排序名额·" + slot(b) + toGrade(content);
        }
        if (b.getExpr() != null) {
            String e = b.getExpr().replaceAll("\\s+", "");
            return "条件#" + index + " " + (e.length() > 24 ? e.substring(0, 24) + "…" : e);
        }
        return "分数" + range(b.getLo()) + "," + rangeHi(b.getHi()) + ")" + toGrade(content);
    }

    private static String slot(GradeBranch b) {
        return switch (b.getSlot().getType()) {
            case "ratio" -> "比例" + percent(b.getSlot().getMaxRatio());
            case "last" -> "末位" + b.getSlot().getN() + "名";
            default -> "兜底";
        } + (b.getQualExpr() != null ? "+资格" : "");
    }

    private static String toGrade(GradeNode content) {
        return content != null && content.isLeaf() ? "→" + content.getGradeKey() : "";
    }

    /** 4 位舍入口径（R42：树内所有分数比较统一界面分） */
    static String range(BigDecimal v) {
        return v == null ? "(-∞" : "[" + plain(v);
    }

    static String rangeHi(BigDecimal v) {
        return v == null ? "+∞" : plain(v);
    }

    private static String plain(BigDecimal v) {
        return BigDecimalMath.boundary(v).stripTrailingZeros().toPlainString();
    }

    static String percent(BigDecimal ratio) {
        return ratio.multiply(BigDecimal.valueOf(100)).stripTrailingZeros().toPlainString() + "%";
    }

    static String join(List<String> path) {
        return String.join(" / ", path);
    }
}
