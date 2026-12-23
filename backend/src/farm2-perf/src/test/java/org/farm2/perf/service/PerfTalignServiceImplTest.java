package org.farm2.perf.service;

import org.farm2.perf.dao.PerfTalignDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.domain.PerfTalign;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.service.impl.PerfTalignServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfTalignServiceImpl 规则分支测试（Mockito，无需 DB）：
 * 自对齐/非法类型/目标不存在或禁用、双向重复预检、纵向单行、横向双向写、删除联动、纵横并存（R13）。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTalignServiceImplTest {

    @Mock
    private PerfTalignDao perfTalignDao;
    @Mock
    private PerfTargetDao perfTargetDao;

    @InjectMocks
    private PerfTalignServiceImpl service;

    private PerfTarget aliveTarget(String id) {
        PerfTarget t = new PerfTarget();
        t.setId(id);
        t.setName("目标" + id);
        t.setState("1");
        return t;
    }

    private PerfTalign align(String src, String dst, String type) {
        PerfTalign a = new PerfTalign();
        a.setSrcid(src);
        a.setDstid(dst);
        a.setAligntype(type);
        return a;
    }

    private void stubTwoAlive() {
        when(perfTargetDao.findById("A")).thenReturn(aliveTarget("A"));
        when(perfTargetDao.findById("B")).thenReturn(aliveTarget("B"));
    }

    @Test
    void insertRejectsSelfAlign() {
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "A", "1")));
        verify(perfTalignDao, never()).insert(any());
    }

    @Test
    void insertRejectsInvalidType() {
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "B", "9")));
        verify(perfTalignDao, never()).insert(any());
    }

    @Test
    void insertRejectsMissingTarget() {
        when(perfTargetDao.findById("A")).thenReturn(null);
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "B", "1")));
    }

    @Test
    void insertRejectsDisabledTarget() {
        PerfTarget disabled = aliveTarget("A");
        disabled.setState("0");
        when(perfTargetDao.findById("A")).thenReturn(disabled);
        when(perfTargetDao.findById("B")).thenReturn(aliveTarget("B"));
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "B", "1")));
    }

    @Test
    void insertRejectsDuplicateBothDirections() {
        stubTwoAlive();
        //同向重复
        when(perfTalignDao.findByPair("A", "B", "1")).thenReturn(align("A", "B", "1"));
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "B", "1")));
        //反向重复
        when(perfTalignDao.findByPair("A", "B", "1")).thenReturn(null);
        when(perfTalignDao.findByPair("B", "A", "1")).thenReturn(align("B", "A", "1"));
        assertThrows(RuntimeException.class, () -> service.insertPerfTalignEntity(align("A", "B", "1")));
        verify(perfTalignDao, never()).insert(any());
    }

    @Test
    void insertVerticalWritesSingleRow() {
        stubTwoAlive();
        service.insertPerfTalignEntity(align("A", "B", "1"));
        verify(perfTalignDao, times(1)).insert(any());
    }

    @Test
    void insertHorizontalWritesBothDirections() {
        stubTwoAlive();
        service.insertPerfTalignEntity(align("A", "B", "2"));
        ArgumentCaptor<PerfTalign> captor = ArgumentCaptor.forClass(PerfTalign.class);
        verify(perfTalignDao, times(2)).insert(captor.capture());
        //第二行=反向
        assertEquals("B", captor.getAllValues().get(1).getSrcid());
        assertEquals("A", captor.getAllValues().get(1).getDstid());
    }

    @Test
    void insertAllowsVerticalAndHorizontalCoexist() {
        //R13：同一对目标已有纵向，仍可建横向
        stubTwoAlive();
        when(perfTalignDao.findByPair("A", "B", "1")).thenReturn(align("A", "B", "1"));
        when(perfTalignDao.findByPair("A", "B", "2")).thenReturn(null);
        when(perfTalignDao.findByPair("B", "A", "2")).thenReturn(null);
        service.insertPerfTalignEntity(align("A", "B", "2"));
        verify(perfTalignDao, times(2)).insert(any());
    }

    @Test
    void deleteHorizontalCascadesReverse() {
        PerfTalign row = align("A", "B", "2");
        row.setId("id1");
        when(perfTalignDao.findById("id1")).thenReturn(row);
        PerfTalign reverse = align("B", "A", "2");
        reverse.setId("id2");
        when(perfTalignDao.findByPair("B", "A", "2")).thenReturn(reverse);
        service.delPerfTalign("id1");
        verify(perfTalignDao).deleteById("id2");
        verify(perfTalignDao).deleteById("id1");
    }

    @Test
    void deleteVerticalOnlyItself() {
        PerfTalign row = align("A", "B", "1");
        row.setId("id1");
        when(perfTalignDao.findById("id1")).thenReturn(row);
        service.delPerfTalign("id1");
        verify(perfTalignDao, times(1)).deleteById(anyString());
    }
}
