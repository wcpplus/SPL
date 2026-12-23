package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfCycle;
import org.farm2.perf.dto.cycle.ConfSnapshot;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * F3-1 M2a：周期快照→Scheme 薄装配器单测（P4-详设 §20.8-1）。
 * 黄金值对照的"快照装配 Scheme vs loader 装配 Scheme 字段相等"一例由 PerfGoldenFixture 承接，
 * 本类锁装配器自身行为。
 */
class CycleSchemeAssemblerTest {

    private final ConfSnapshotParser parser = mock(ConfSnapshotParser.class);
    private final CycleSchemeAssembler assembler = new CycleSchemeAssembler(parser);

    @Test
    void assemble_fullSnapshot_projectAndSectionsAndIndexes() {
        ConfSnapshot snapshot = sampleSnapshot();

        Scheme scheme = assembler.assemble(snapshot, Set.of());

        //项目段四字段搬运
        assertEquals("proj-1", scheme.getProjectId());
        assertEquals("prokey-1", scheme.getProkey());
        assertTrue(scheme.isNoGrade());
        assertEquals("grade-json", scheme.getGradeJson());
        //五段直接引用（薄适配，不做字段重映射）
        assertSame(snapshot.getGroups(), scheme.getGroups());
        assertSame(snapshot.getUnits(), scheme.getUnits());
        assertSame(snapshot.getGitems(), scheme.getGitems());
        assertSame(snapshot.getRefs(), scheme.getRefs());
        assertSame(snapshot.getParamDefs(), scheme.getParamDefs());
        //便捷索引建好
        assertNotNull(scheme.groupById);
        assertNotNull(scheme.unitsByGroup);
        assertNotNull(scheme.gitemsByGroup);
        assertNotNull(scheme.gitemById);
        assertSame(scheme.getGroups().get(0), scheme.groupById.get("g1"));
        assertEquals(2, scheme.unitsByGroup.get("g1").size());
        assertEquals(1, scheme.gitemsByGroup.get("g1").size());
        assertSame(scheme.getGitems().get(0), scheme.gitemById.get("gi1"));
        //无 skipped 入参时单元恒 false
        assertFalse(scheme.getUnits().get(0).isSkipped());
        assertFalse(scheme.getUnits().get(1).isSkipped());
    }

    @Test
    void assemble_skippedUnitIds_materializedOntoUnits() {
        ConfSnapshot snapshot = sampleSnapshot();

        Scheme scheme = assembler.assemble(snapshot, Set.of("u2"));

        assertFalse(scheme.getUnits().get(0).isSkipped());
        assertTrue(scheme.getUnits().get(1).isSkipped());
    }

    @Test
    void assemble_nullSkipped_treatedAsEmpty() {
        Scheme scheme = assembler.assemble(sampleSnapshot(), null);
        assertFalse(scheme.getUnits().get(0).isSkipped());
    }

    @Test
    void assemble_nullSnapshot_throws() {
        assertThrows(RuntimeException.class, () -> assembler.assemble((ConfSnapshot) null, Set.of()));
    }

    @Test
    void assemble_missingProjectSection_v2Shape_tolerated() {
        //v2 快照无项目段/缺段模拟：fastjson 缺字段自然 null，装配不炸
        ConfSnapshot snapshot = new ConfSnapshot();
        snapshot.setUnits(List.of(unit("u1", "g1")));

        Scheme scheme = assembler.assemble(snapshot, Set.of());

        assertNull(scheme.getProjectId());
        assertNotNull(scheme.groupById);
        assertEquals(1, scheme.getUnits().size());
    }

    @Test
    void assemble_fromCycle_delegatesToParser() {
        PerfCycle cycle = new PerfCycle();
        ConfSnapshot snapshot = sampleSnapshot();
        when(parser.parse(cycle)).thenReturn(snapshot);

        Scheme scheme = assembler.assemble(cycle, Set.of("u1"));

        assertEquals("proj-1", scheme.getProjectId());
        assertTrue(scheme.getUnits().get(0).isSkipped());
    }

    /*--------------------------------- fixtures ---------------------------------*/

    private ConfSnapshot sampleSnapshot() {
        ConfSnapshot snapshot = new ConfSnapshot();
        ConfSnapshot.Project project = new ConfSnapshot.Project();
        project.setId("proj-1");
        project.setProkey("prokey-1");
        project.setNoGrade(true);
        project.setGradeJson("grade-json");
        snapshot.setProject(project);

        Scheme.Group group = new Scheme.Group();
        group.setId("g1");
        snapshot.setGroups(List.of(group));

        snapshot.setUnits(List.of(unit("u1", "g1"), unit("u2", "g1")));

        Scheme.Gitem gitem = new Scheme.Gitem();
        gitem.setId("gi1");
        gitem.setGroupId("g1");
        snapshot.setGitems(List.of(gitem));

        snapshot.setRefs(List.of());
        snapshot.setParamDefs(List.of());
        return snapshot;
    }

    private Scheme.Unit unit(String id, String groupId) {
        Scheme.Unit u = new Scheme.Unit();
        u.setId(id);
        u.setGroupId(groupId);
        return u;
    }
}
