package org.farm2.perf.treview.service.impl;

import org.farm2.auth.face.ActionPermissionFace;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.QueryRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerfTreviewAccessServiceTest {

    @Mock private PerfTreviewDao treviewDao;
    @Mock private ActionPermissionFace actionPermission;

    private PerfTreviewAccessService service;

    @BeforeEach
    void setUp() {
        service = new PerfTreviewAccessService();
        ReflectionTestUtils.setField(service, "treviewDao", treviewDao);
        ReflectionTestUtils.setField(service, "actionPermission", actionPermission);
    }

    @Test
    void ownerWithoutManagePermission_canReadOwnActiveProject() {
        PerfTreview project = project("owner", "1");
        when(treviewDao.findById("t1")).thenReturn(project);
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(false);

        assertSame(project, service.requireReadable("t1", "owner"));
    }

    @Test
    void nonOwnerWithoutManagePermission_rejected() {
        when(treviewDao.findById("t1")).thenReturn(project("owner", "1"));
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(false);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.requireReadable("t1", "other"));
        assertTrue(error.getMessage().contains("本人创建"));
    }

    @Test
    void manager_canReadAnotherOwnersProject() {
        PerfTreview project = project("owner", "1");
        when(treviewDao.findById("t1")).thenReturn(project);
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(true);

        assertSame(project, service.requireReadable("t1", "manager"));
    }

    @Test
    void ownerWithoutManagePermission_cannotReadVoidProject() {
        when(treviewDao.findById("t1")).thenReturn(project("owner", "9"));
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(false);

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.requireReadable("t1", "owner"));
        assertTrue(error.getMessage().contains("作废项目"));
    }

    @Test
    void nonManagerQuery_forcesOwnerAndExcludesVoid() {
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(false);
        DataQuery query = DataQuery.getInstance();

        service.restrictQuery(query, " owner ");

        assertEquals(2, query.getRules().size());
        DBRule owner = rule(query.getRules().get(0));
        assertEquals("CUSERKEY", owner.getKey());
        assertEquals("owner", owner.getValue());
        assertEquals("=", owner.getCompara());
        DBRule voidRule = rule(query.getRules().get(1));
        assertEquals("TSTATE", voidRule.getKey());
        assertEquals("9", voidRule.getValue());
        assertEquals("!=", voidRule.getCompara());
    }

    @Test
    void managerQuery_doesNotAddHiddenRules() {
        when(actionPermission.has(PerfTreviewConstants.Perm.EDIT)).thenReturn(true);
        DataQuery query = DataQuery.getInstance();

        service.restrictQuery(query, "manager");

        assertTrue(query.getRules().isEmpty());
    }

    @Test
    void blankLogin_rejectedBeforeProjectRead() {
        assertThrows(RuntimeException.class, () -> service.requireReadable("t1", " "));
    }

    private static DBRule rule(QueryRule rule) {
        return (DBRule) rule;
    }

    private static PerfTreview project(String owner, String state) {
        PerfTreview project = new PerfTreview();
        project.setId("t1");
        project.setState("1");
        project.setTstate(state);
        project.setCuserkey(owner);
        return project;
    }
}
