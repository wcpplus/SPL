package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CONFJSON 解析单点测试（F1b M1）：重点锁死两确认开关的老快照兜底——
 * v3 老 CONFJSON 没有 needConfirm/needMgrConfirm 键，反序列化得 null，
 * 必须在 parser 单点归一（false/true），消费处直接拆箱不判空。
 */
class ConfSnapshotParserTest {

    private final ConfSnapshotParser parser = new ConfSnapshotParser();

    private PerfCycle cycleWith(String confjson) {
        PerfCycle cycle = new PerfCycle();
        cycle.setId("c1");
        cycle.setConfjson(confjson);
        return cycle;
    }

    @Test
    void oldSnapshot_missingConfirmFlags_getsLegacyDefaults() {
        //模拟 v3 老快照：project 段只有 F1b 之前的四字段
        String oldJson = "{\"version\":3,\"frozenAt\":\"20261101000000\","
                + "\"project\":{\"id\":\"p1\",\"prokey\":\"demo\",\"name\":\"老方案\",\"noGrade\":true,"
                + "\"gradeJson\":\"g\"},\"groups\":[],\"units\":[],\"gitems\":[]}";

        ConfSnapshot snapshot = parser.parse(cycleWith(oldJson));

        assertNotNull(snapshot.getProject());
        assertFalse(snapshot.getProject().getNeedConfirm(), "老快照缺省=未开目标确认");
        assertTrue(snapshot.getProject().getNeedMgrConfirm(), "老快照缺省=双签老语义（需要上级复核）");
    }

    @Test
    void explicitFlags_arePreserved() {
        String json = "{\"version\":3,\"project\":{\"id\":\"p1\",\"needConfirm\":true,"
                + "\"needMgrConfirm\":false},\"groups\":[],\"units\":[],\"gitems\":[]}";

        ConfSnapshot snapshot = parser.parse(cycleWith(json));

        assertTrue(snapshot.getProject().getNeedConfirm());
        assertFalse(snapshot.getProject().getNeedMgrConfirm(), "仅本人模式显式 false 不得被兜底翻 true");
    }

    @Test
    void projectSegmentNull_doesNotNpe() {
        String json = "{\"version\":3,\"groups\":[],\"units\":[],\"gitems\":[]}";

        ConfSnapshot snapshot = parser.parse(cycleWith(json));

        //project 段整体缺失时跳过归一，不抛 NPE
        assertEquals(null, snapshot.getProject());
    }

    @Test
    void blankOrBrokenConfjson_throwsStructuredMessage() {
        RuntimeException blank = assertThrows(RuntimeException.class,
                () -> parser.parse(cycleWith("  ")));
        assertTrue(blank.getMessage().contains("CONFJSON"));

        RuntimeException broken = assertThrows(RuntimeException.class,
                () -> parser.parse(cycleWith("{not-json")));
        assertTrue(broken.getMessage().contains("解析失败"));
    }
}
