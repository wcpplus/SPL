package org.farm2.perf.service;

import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.domain.PerfGroup;
import org.farm2.perf.domain.PerfGroupRefproject;
import org.farm2.perf.domain.PerfProject;
import org.farm2.perf.dto.PerfRefprojectSaveDto;
import org.farm2.perf.service.impl.PerfRefprojectServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfRefprojectServiceImpl 规则分支测试（Mockito，无需 DB）：
 * 引用组类型/被引项目存在性/不可引自己/同组查重/项目间防环（BFS）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfRefprojectServiceImplTest {

    @Mock
    private PerfGroupRefprojectDao refDao;
    @Mock
    private PerfGroupDao perfGroupDao;
    @Mock
    private PerfProjectDao perfProjectDao;
    @Mock
    private PerfProjectPubstateServiceInter pubstateService;

    @InjectMocks
    private PerfRefprojectServiceImpl service;

    private PerfGroup refGroup;

    @BeforeEach
    void setUp() {
        refGroup = group("grp_ref", "p1", "3");
        when(perfGroupDao.findById("grp_ref")).thenReturn(refGroup);
        when(perfProjectDao.findById("p2")).thenReturn(project("p2"));
        when(perfProjectDao.findById("p3")).thenReturn(project("p3"));
    }

    private PerfGroup group(String id, String projectId, String grouptype) {
        PerfGroup g = new PerfGroup();
        g.setId(id);
        g.setProjectid(projectId);
        g.setGrouptype(grouptype);
        g.setState("1");
        return g;
    }

    private PerfProject project(String id) {
        PerfProject p = new PerfProject();
        p.setId(id);
        p.setState("1");
        //PUB-4：夹具默认已发布，未发布拦截走 addRejectsUnpublishedProject 专测
        p.setPubstate("1");
        return p;
    }

    private PerfRefprojectSaveDto dto(String refProjectId) {
        PerfRefprojectSaveDto d = new PerfRefprojectSaveDto();
        d.setGroupid("grp_ref");
        d.setRefprojectid(refProjectId);
        d.setInstaggr("avg");
        d.setMissingpolicy("skip");
        return d;
    }

    @Test
    void addSucceedsForValidRef() {
        doAnswer(inv -> {
            PerfGroupRefproject r = inv.getArgument(0);
            r.setId("new1");
            return null;
        }).when(refDao).insert(any());
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(0);
        PerfGroupRefproject row = service.addRow(dto("p2"));
        assertEquals("p2", row.getRefprojectid());
        assertEquals("p1", row.getProjectid());
        assertEquals("avg", row.getInstaggr());
    }

    @Test
    void addRejectsNonRefGroup() {
        when(perfGroupDao.findById("g_eval")).thenReturn(group("g_eval", "p1", "2"));
        PerfRefprojectSaveDto d = dto("p2");
        d.setGroupid("g_eval");
        assertThrows(RuntimeException.class, () -> service.addRow(d));
    }

    @Test
    void addRejectsSelfReference() {
        when(perfProjectDao.findById("p1")).thenReturn(project("p1"));
        assertThrows(RuntimeException.class, () -> service.addRow(dto("p1")));
    }

    @Test
    void addRejectsDuplicate() {
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(1);
        assertThrows(RuntimeException.class, () -> service.addRow(dto("p2")));
        verify(refDao, never()).insert(any());
    }

    @Test
    void addRejectsUnpublishedProject() {
        //PUB-4：草稿（未发布）项目不能被引用组引用
        PerfProject draft = project("p4");
        draft.setPubstate("0");
        draft.setName("草稿项目");
        when(perfProjectDao.findById("p4")).thenReturn(draft);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.addRow(dto("p4")));
        assertTrue(ex.getMessage().contains("尚未发布"));
        verify(refDao, never()).insert(any());
    }

    @Test
    void addTouchesProjectToDraft() {
        //PUB-2：引用行新增成功后宿主项目自动回草稿
        doAnswer(inv -> {
            PerfGroupRefproject r = inv.getArgument(0);
            r.setId("new2");
            return null;
        }).when(refDao).insert(any());
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(0);
        service.addRow(dto("p2"));
        verify(pubstateService).touchToDraft("p1");
    }

    @Test
    void addRejectsCycleReference() {
        //p2 引用了 p1（p2 的某个引用组引用了 p1）→ 当前项目 p1 引用 p2 构成环
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(0);
        when(refDao.findRefTargets("p2")).thenReturn(List.of("p1"));
        assertThrows(RuntimeException.class, () -> service.addRow(dto("p2")));
    }

    @Test
    void addAllowsLongChainWithoutCycle() {
        //p2→p3→p4 不构成回环到 p1
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(0);
        when(refDao.findRefTargets("p2")).thenReturn(List.of("p3"));
        when(refDao.findRefTargets("p3")).thenReturn(List.of("p4"));
        when(refDao.findRefTargets("p4")).thenReturn(List.of());
        doAnswer(inv -> null).when(refDao).insert(any());
        service.addRow(dto("p2"));
        verify(refDao).insert(any());
    }

    @Test
    void editClearsWeightViaSetNull() {
        //通用 update 跳过 null 列：已有权重→编辑清空须走专用 SET NULL（否则权重残留）
        PerfGroupRefproject exist = new PerfGroupRefproject();
        exist.setId("r1");
        exist.setGroupid("grp_ref");
        exist.setState("1");
        exist.setWeight(new BigDecimal("60"));
        when(refDao.findById("r1")).thenReturn(exist);
        PerfRefprojectSaveDto d = dto("p2");
        d.setWeight(null);
        service.editRow("r1", d);
        verify(refDao).clearWeight("r1");
    }

    @Test
    void addRejectsInvalidEnumAndWeightScale() {
        when(refDao.countDuplicate("grp_ref", "p2")).thenReturn(0);
        PerfRefprojectSaveDto bad = dto("p2");
        bad.setInstaggr("median");
        assertThrows(RuntimeException.class, () -> service.addRow(bad));

        PerfRefprojectSaveDto badW = dto("p2");
        badW.setWeight(new BigDecimal("33.333"));
        assertThrows(RuntimeException.class, () -> service.addRow(badW));

        //max/min 为合法枚举（2026-10-26 追加），不抛即过
        PerfRefprojectSaveDto okMax = dto("p2");
        okMax.setInstaggr("max");
        service.addRow(okMax);
        PerfRefprojectSaveDto okMin = dto("p2");
        okMin.setInstaggr("min");
        service.addRow(okMin);
    }

    @Test
    void deleteBlockedWhenReferencedByGroupFormula() {
        //F5：被本组「引用汇总公式」引用（{grp.<被引prokey>.）的引用行拒删
        PerfProject p2 = project("p2");
        p2.setProkey("pro_931");
        when(perfProjectDao.findById("p2")).thenReturn(p2);
        PerfGroupRefproject row = new PerfGroupRefproject();
        row.setId("r1");
        row.setGroupid("grp_ref");
        row.setRefprojectid("p2");
        when(refDao.findById("r1")).thenReturn(row);
        refGroup.setFormula("{grp.pro_931.total} * 0.7");
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.deleteRow("r1"));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("引用汇总公式"));
        org.mockito.Mockito.verify(refDao, org.mockito.Mockito.never())
                .deleteById(org.mockito.ArgumentMatchers.anyString());
        //公式不引用该 prokey 时放行
        refGroup.setFormula("{grp.other.total}");
        service.deleteRow("r1");
        org.mockito.Mockito.verify(refDao).deleteById("r1");
    }
}
