package org.farm2.perf.treview.utils;

import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewGapView;
import org.farm2.perf.treview.dto.TreviewMatrixView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 缺口/缺数清单纯计算：统一“未归置、无数据、依法不定档、有等次未绑档”四类口径。
 * 不访问数据库，便于用边界数据做单元测试。
 *
 * @author farm2-perf
 */
public final class TreviewGapUtils {

    private TreviewGapUtils() {
    }

    public static TreviewGapView build(TreviewMatrixView matrix) {
        TreviewGapView out = new TreviewGapView();
        out.setTotal(matrix.getTotal());
        out.getConfigWarnings().addAll(configWarnings(matrix));
        Set<String> noDataPeople = new HashSet<>();
        Set<String> exemptPeople = new HashSet<>();
        Set<String> unboundPeople = new HashSet<>();
        int unplaced = 0;

        for (TreviewMatrixView.MemberRow member : matrix.getMembers()) {
            TreviewGapView.GapRow row = new TreviewGapView.GapRow();
            row.setMemberkey(member.getMemberkey());
            row.setName(member.getName());
            row.setOrgname(member.getOrgname());
            row.setPostname(member.getPostname());
            row.setCurx(noneIfNull(member.getCurx()));
            row.setCury(noneIfNull(member.getCury()));

            if (!isPlaced(member.getCurx(), member.getCury())) {
                unplaced++;
                row.getIssues().add(placementIssue(member.getCurx(), member.getCury()));
            }
            appendAxisIssue(matrix.getAxisX(), "横轴", member.getGradex(),
                    member.getMissx(), member.getOrigx(), row.getIssues());
            appendAxisIssue(matrix.getAxisY(), "纵轴", member.getGradey(),
                    member.getMissy(), member.getOrigy(), row.getIssues());
            if (PerfTreviewConstants.MISS_NO_DATA.equals(member.getMissx())
                    || PerfTreviewConstants.MISS_NO_DATA.equals(member.getMissy())) {
                noDataPeople.add(member.getMemberkey());
            }
            if (PerfTreviewConstants.MISS_EXEMPT.equals(member.getMissx())
                    || PerfTreviewConstants.MISS_EXEMPT.equals(member.getMissy())) {
                exemptPeople.add(member.getMemberkey());
            }
            if (hasUnbound(matrix.getAxisX(), member.getGradex(), member.getMissx(), member.getOrigx())
                    || hasUnbound(matrix.getAxisY(), member.getGradey(), member.getMissy(), member.getOrigy())) {
                unboundPeople.add(member.getMemberkey());
            }
            if (!row.getIssues().isEmpty()) {
                out.getRows().add(row);
            }
        }
        out.setUnplacedCount(unplaced);
        out.setNoDataCount(noDataPeople.size());
        out.setExemptCount(exemptPeople.size());
        out.setUnboundCount(unboundPeople.size());
        out.setGapCount(out.getRows().size());
        return out;
    }

    private static void appendAxisIssue(AxisConfig axis, String axisName, String grade, String miss,
                                        String orig, List<String> issues) {
        if (miss == null) {
            if (!issues.contains("未生成格位，请先重新落格")) {
                issues.add("未生成格位，请先重新落格");
            }
            return;
        }
        if (!axis.isBindCycle()) {
            return;
        }
        if (PerfTreviewConstants.MISS_EXEMPT.equals(miss)) {
            issues.add(axisName + "依法不定档");
        } else if (PerfTreviewConstants.MISS_NO_DATA.equals(miss)) {
            issues.add(axisName + "无考核数据");
        } else if (hasUnbound(axis, grade, miss, orig)) {
            issues.add(axisName + "等次「" + gradeName(axis, grade) + "」未绑定轴档");
        }
    }

    private static boolean hasUnbound(AxisConfig axis, String grade, String miss, String orig) {
        return axis.isBindCycle() && PerfTreviewConstants.MISS_NORMAL.equals(miss)
                && grade != null && !PerfTreviewConstants.NONE.equals(grade)
                && (orig == null || PerfTreviewConstants.NONE.equals(orig));
    }

    private static List<String> configWarnings(TreviewMatrixView matrix) {
        List<String> warnings = new java.util.ArrayList<>();
        appendConfigWarnings(matrix.getAxisX(), "横轴", warnings);
        appendConfigWarnings(matrix.getAxisY(), "纵轴", warnings);
        return warnings;
    }

    private static void appendConfigWarnings(AxisConfig axis, String axisName, List<String> warnings) {
        if (!axis.isBindCycle()) {
            return;
        }
        Set<String> bound = new HashSet<>();
        for (AxisConfig.AxisBin bin : axis.getBins()) {
            bound.addAll(bin.getBindGrades());
        }
        for (AxisConfig.GradeOption grade : axis.getGradePool()) {
            if (!bound.contains(grade.getGradeKey())) {
                warnings.add(axisName + "等次「" + grade.getGradeName() + "（" + grade.getGradeKey() + "）」未绑定任何轴档");
            }
        }
    }

    private static String gradeName(AxisConfig axis, String gradeKey) {
        for (AxisConfig.GradeOption grade : axis.getGradePool()) {
            if (grade.getGradeKey().equals(gradeKey)) {
                return grade.getGradeName() + "（" + gradeKey + "）";
            }
        }
        return gradeKey;
    }

    private static String placementIssue(String curx, String cury) {
        boolean hasX = curx != null && !PerfTreviewConstants.NONE.equals(curx);
        boolean hasY = cury != null && !PerfTreviewConstants.NONE.equals(cury);
        if (hasX) {
            return "未归置：停在待选行";
        }
        if (hasY) {
            return "未归置：停在待选列";
        }
        return "未归置：停在统一待选区";
    }

    private static boolean isPlaced(String curx, String cury) {
        return curx != null && cury != null
                && !PerfTreviewConstants.NONE.equals(curx) && !PerfTreviewConstants.NONE.equals(cury);
    }

    private static String noneIfNull(String value) {
        return value == null ? PerfTreviewConstants.NONE : value;
    }
}
