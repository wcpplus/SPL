package org.farm2.perf.service;

import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.domain.PerfRrule;
import org.farm2.perf.dto.PerfRruleSaveDto;
import org.farm2.perf.service.impl.PerfRruleServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * PerfRruleServiceImpl 规则分支测试（Mockito，无需 DB；P2-F7）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRruleServiceImplTest {

    @Mock
    private PerfRruleDao rruleDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfRruleServiceImpl service;

    /** 合法两档信封 A/D */
    private static final String GRADE_AD = "{\"grades\":["
            + "{\"key\":\"A\",\"name\":\"优\",\"sort\":1,\"minScore\":80,\"maxScore\":null},"
            + "{\"key\":\"D\",\"name\":\"差\",\"sort\":2,\"minScore\":null,\"maxScore\":80}"
            + "],\"distScope\":\"1\"}";

    private PerfProject project;

    @BeforeEach
    void setUp() {
        project = new PerfProject();
        project.setId("p1");
        project.setState("1");
        project.setNograde("0");
        project.setGradejson(GRADE_AD);
        when(perfProjectDao.findById("p1")).thenReturn(project);
        when(rruleDao.findByProject("p1")).thenReturn(List.of());
        when(rruleDao.countDuplicate(anyString(), anyString(), anyString(),
                any(), anyString(), any())).thenReturn(0);
    }

    private PerfRruleSaveDto dto(String grade, String triggerType, Integer trigNum, String action) {
        PerfRruleSaveDto d = new PerfRruleSaveDto();
        d.setProjectid("p1");
        d.setGrade(grade);
        d.setTriggertype(triggerType);
        d.setTrignum(trigNum);
        d.setActiontype(action);
        return d;
    }

    @Test
    void addSucceeds_type1ZeroParamEvent() {
        doAnswer(inv -> {
            inv.<PerfRrule>getArgument(0).setId("r1");
            return null;
        }).when(rruleDao).insert(any());

        PerfRrule row = service.addRow(dto("D", "1", null, "SYSTEM.NOTIFY"));

        assertEquals("p1", row.getProjectid());
        assertEquals("D", row.getGrade());
        assertEquals("1", row.getTriggertype());
        assertNull(row.getTrignum(), "当次型次数归一 NULL");
        assertEquals("SYSTEM.NOTIFY", row.getActiontype());
        assertNull(row.getParasjson(), "零参数事件 PARASJSON 为 NULL");
        assertEquals(1, row.getSortcode(), "首条落末位 1");
        verify(rruleDao).insert(any());
    }

    @Test
    void addSucceeds_type2WithParams() {
        //KNOW.EVALU 的 point 为 INT 参数
        PerfRruleSaveDto d = dto("D", "2", 2, "KNOW.EVALU");
        d.setParasjson("{\"point\":5}");
        PerfRrule row = service.addRow(d);
        assertEquals(2, row.getTrignum());
        assertEquals("{\"point\":\"5\"}", row.getParasjson());
    }

    @Test
    void addRejects_nogradeProject() {
        project.setNograde("1");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.addRow(dto("D", "1", null, "SYSTEM.NOTIFY")));
        assertTrue(ex.getMessage().contains("不定档"));
        verify(rruleDao, never()).insert(any());
    }

    @Test
    void addRejects_gradeNotInEnvelope() {
        assertThrows(RuntimeException.class,
                () -> service.addRow(dto("B", "1", null, "SYSTEM.NOTIFY")));
        verify(rruleDao, never()).insert(any());
    }

    @Test
    void addAccepts_exemptGrade() {
        doAnswer(inv -> {
            inv.<PerfRrule>getArgument(0).setId("r2");
            return null;
        }).when(rruleDao).insert(any());
        PerfRrule row = service.addRow(dto("EXEMPT", "2", 2, "SYSTEM.NOTIFY"));
        assertEquals("EXEMPT", row.getGrade());
    }

    @Test
    void addRejects_type2WithoutNum() {
        assertThrows(RuntimeException.class,
                () -> service.addRow(dto("D", "2", null, "SYSTEM.NOTIFY")));
        verify(rruleDao, never()).insert(any());
    }

    @Test
    void addRejects_unknownEvent() {
        assertThrows(RuntimeException.class,
                () -> service.addRow(dto("D", "1", null, "USER.NO_SUCH_ACTION")));
        verify(rruleDao, never()).insert(any());
    }

    @Test
    void addRejects_duplicate() {
        when(rruleDao.countDuplicate(anyString(), anyString(), anyString(),
                any(), anyString(), any())).thenReturn(1);
        assertThrows(RuntimeException.class,
                () -> service.addRow(dto("D", "1", null, "SYSTEM.NOTIFY")));
        verify(rruleDao, never()).insert(any());
    }

    @Test
    void editClearsTrignumAndParasWhenSwitchingToType1ZeroParamEvent() {
        PerfRrule existing = new PerfRrule();
        existing.setId("r1");
        existing.setProjectid("p1");
        existing.setGrade("D");
        existing.setTriggertype("2");
        existing.setTrignum(2);
        existing.setActiontype("KNOW.EVALU");
        existing.setParasjson("{\"point\":5}");
        existing.setSortcode(1);
        when(rruleDao.findById("r1")).thenReturn(existing);

        service.editRow("r1", dto("D", "1", null, "SYSTEM.NOTIFY"));

        verify(rruleDao).update(any());
        verify(rruleDao).clearTrignum("r1");
        verify(rruleDao).clearParasjson("r1");
    }

    @Test
    void editLocksProjectid() {
        PerfRrule existing = new PerfRrule();
        existing.setId("r1");
        existing.setProjectid("p1");
        existing.setGrade("D");
        existing.setTriggertype("1");
        existing.setActiontype("SYSTEM.NOTIFY");
        existing.setSortcode(1);
        when(rruleDao.findById("r1")).thenReturn(existing);

        PerfRruleSaveDto d = dto("A", "1", null, "SYSTEM.NOTIFY");
        d.setProjectid("p_other");//必须被忽略
        service.editRow("r1", d);
        assertEquals("p1", existing.getProjectid());
        assertEquals("A", existing.getGrade());
    }

    @Test
    void deleteRemovesAndRenumbers() {
        PerfRrule existing = new PerfRrule();
        existing.setId("r1");
        existing.setProjectid("p1");
        existing.setSortcode(1);
        when(rruleDao.findById("r1")).thenReturn(existing);

        service.deleteRow("r1");
        verify(rruleDao).deleteById("r1");
        verify(rruleDao).findByProject("p1");//删除后同项目收编位次
    }

    @Test
    void listByProjectReturnsRows() {
        when(rruleDao.findByProject("p1")).thenReturn(List.of(new PerfRrule()));
        assertEquals(1, service.listByProject("p1").size());
    }

    @Test
    void listByProjectRejectsMissingProject() {
        when(perfProjectDao.findById("nope")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.listByProject("nope"));
    }
}
