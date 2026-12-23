package org.farm2.perf.treview.utils;

import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dto.TreviewGapView;
import org.farm2.perf.treview.dto.TreviewMatrixView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TreviewGapUtilsTest {

    @Test
    void mixedGaps_countsPeopleAndKeepsReadableIssues() {
        TreviewMatrixView matrix = matrix();
        matrix.getMembers().add(member("a", "NONE", "NONE", "NONE", "NONE", "2", "2", "NONE", "NONE"));
        matrix.getMembers().add(member("b", "bx", "by", "S", "B", "0", "0", "NONE", "by"));
        matrix.getMembers().add(member("c", "bx", "by", "A", "B", "0", "0", "bx", "by"));
        matrix.setTotal(3);

        TreviewGapView gaps = TreviewGapUtils.build(matrix);

        assertEquals(3, gaps.getTotal());
        assertEquals(2, gaps.getGapCount());
        assertEquals(1, gaps.getUnplacedCount());
        assertEquals(1, gaps.getNoDataCount());
        assertEquals(1, gaps.getUnboundCount());
        assertEquals(0, gaps.getExemptCount());
        assertTrue(gaps.getRows().get(0).getIssues().contains("未归置：停在统一待选区"));
        assertTrue(gaps.getRows().get(0).getIssues().contains("横轴无考核数据"));
        assertTrue(gaps.getRows().get(1).getIssues().stream().anyMatch(s -> s.contains("未绑定轴档")));
        assertEquals(1, gaps.getConfigWarnings().size(), "S 未进任何轴档，应产生配置级提醒");
    }

    @Test
    void exemptAndPureManualAxis_areDistinguished() {
        TreviewMatrixView matrix = matrix();
        matrix.getAxisY().setBindCycle(false);
        matrix.getMembers().add(member("a", "NONE", "NONE", "A", "NONE", "0", "0", "bx", "NONE"));
        matrix.getMembers().add(member("b", "NONE", "NONE", "A", "NONE", "1", "0", "NONE", "NONE"));
        matrix.setTotal(2);

        TreviewGapView gaps = TreviewGapUtils.build(matrix);

        assertEquals(1, gaps.getExemptCount());
        assertEquals(0, gaps.getNoDataCount());
        assertEquals(0, gaps.getUnboundCount(), "纯手工轴 ORIG=NONE 是正常形态，不算漏绑");
        assertTrue(gaps.getRows().get(1).getIssues().contains("横轴依法不定档"));
    }

    @Test
    void missingCell_doesNotThrowAndReportsOnePlacementIssue() {
        TreviewMatrixView matrix = matrix();
        TreviewMatrixView.MemberRow member = member("a", null, null, null, null,
                null, null, null, null);
        matrix.getMembers().add(member);
        matrix.setTotal(1);

        TreviewGapView gaps = TreviewGapUtils.build(matrix);

        assertEquals(1, gaps.getGapCount());
        assertEquals(1, gaps.getUnplacedCount());
        assertEquals(2, gaps.getRows().get(0).getIssues().size());
        assertEquals(1, gaps.getRows().get(0).getIssues().stream()
                .filter("未生成格位，请先重新落格"::equals).count());
    }

    private static TreviewMatrixView matrix() {
        TreviewMatrixView matrix = new TreviewMatrixView();
        matrix.setAxisX(axis("A", "B", "S"));
        matrix.setAxisY(axis("B"));
        return matrix;
    }

    private static AxisConfig axis(String... poolKeys) {
        AxisConfig axis = new AxisConfig();
        axis.setBindCycle(true);
        for (String key : poolKeys) {
            AxisConfig.GradeOption grade = new AxisConfig.GradeOption();
            grade.setGradeKey(key);
            grade.setGradeName("等次" + key);
            axis.getGradePool().add(grade);
        }
        AxisConfig.AxisBin bin = new AxisConfig.AxisBin();
        bin.setBinId(poolKeys.length == 1 ? "by" : "bx");
        bin.setBinName("档");
        bin.setBindGrades(new java.util.ArrayList<>(List.of("A", "B")));
        axis.getBins().add(bin);
        return axis;
    }

    private static TreviewMatrixView.MemberRow member(String key, String curx, String cury,
                                                       String gradex, String gradey, String missx, String missy,
                                                       String origx, String origy) {
        TreviewMatrixView.MemberRow row = new TreviewMatrixView.MemberRow();
        row.setMemberkey(key);
        row.setName("人员" + key);
        row.setCurx(curx);
        row.setCury(cury);
        row.setGradex(gradex);
        row.setGradey(gradey);
        row.setMissx(missx);
        row.setMissy(missy);
        row.setOrigx(origx);
        row.setOrigy(origy);
        return row;
    }
}
