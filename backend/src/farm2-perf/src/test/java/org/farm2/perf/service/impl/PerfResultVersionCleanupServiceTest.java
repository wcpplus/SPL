package org.farm2.perf.service.impl;

import org.farm2.perf.dao.PerfRsnapshotChunkDao;
import org.farm2.perf.dao.PerfRversionDao;
import org.farm2.perf.dao.PerfRversionItemDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R3d 刀2：结果版本清理的 VERSION 属主快照块零残留断言（详设 §9.10 第 1/3 条）。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfResultVersionCleanupServiceTest {

    @Mock PerfRversionDao versionDao;
    @Mock PerfRversionItemDao itemDao;
    @Mock PerfRsnapshotChunkDao chunkDao;

    private PerfResultVersionCleanupService service() {
        return new PerfResultVersionCleanupService(versionDao, itemDao, chunkDao);
    }

    @Test
    void deletesVersionChunksThenItemsThenVersionsAndAssertsNoLeftover() {
        when(versionDao.listIdsByCycle("c1")).thenReturn(List.of("v1", "v2"));
        when(chunkDao.findOwnerIdsByKindsAndOwners(any(), any())).thenReturn(List.of());

        service().deleteAllByCycle("c1");

        //逐版本删块→明细→版本，断言在版本删除之后执行
        InOrder order = inOrder(chunkDao, itemDao, versionDao);
        order.verify(chunkDao).deleteByOwner("VERSION", "v1");
        order.verify(chunkDao).deleteByOwner("VERSION", "v2");
        order.verify(itemDao).deleteByCycle("c1");
        order.verify(versionDao).deleteByCycle("c1");
        verify(chunkDao).findOwnerIdsByKindsAndOwners(eq(java.util.Set.of("VERSION")),
                eq(List.of("v1", "v2")));
    }

    @Test
    void emptyCycle_zeroOpAndNoAssertion() {
        when(versionDao.listIdsByCycle("c-empty")).thenReturn(List.of());

        service().deleteAllByCycle("c-empty");

        verify(chunkDao, never()).deleteByOwner(any(), any());
        verify(chunkDao, never()).findOwnerIdsByKindsAndOwners(any(), any());
        verify(itemDao).deleteByCycle("c-empty");
        verify(versionDao).deleteByCycle("c-empty");
    }

    @Test
    void chunkLeftover_throwsToRollbackWholeTransaction() {
        when(versionDao.listIdsByCycle("c1")).thenReturn(List.of("v1"));
        when(chunkDao.findOwnerIdsByKindsAndOwners(any(), any())).thenReturn(List.of("v1"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service().deleteAllByCycle("c1"));
        assertTrue(ex.getMessage().contains("快照块残留"));
    }
}
