package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrEmpManagerDao;
import org.farm2.hr.dto.UpChainView;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * F2a-1 汇报链走查器黄金例：三级链到顶/无上级两形态/环（含自环）/断裂/空白入参/深度上限。
 * 走查只依赖 HrEmpManagerDao（getCurrentManager 同口径有效线查询），其余注入字段留空不参与。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpManagerUpChainTest {

    @Mock
    private HrEmpManagerDao hrEmpManagerDao;
    @InjectMocks
    private HrEmpManagerServiceImpl service;

    /** 模拟一条有效汇报线：当前游标的上级是 manager */
    private DataResult line(String manager) {
        return new DataResult(List.of(Map.of("MANAGERKEY", manager)), 1);
    }

    /** 模拟游标无有效汇报线 */
    private DataResult noLine() {
        return new DataResult(List.of(), 0);
    }

    @Test
    void chainThreeLevels_toTop() {
        // A→B→C→NONE：chain 不含本人、自直属上级起有序
        when(hrEmpManagerDao.queryData(any(DataQuery.class)))
                .thenReturn(line("B"), line("C"), line("NONE"));

        UpChainView view = service.findFirstUpChain("A");

        assertEquals(List.of("B", "C"), view.getChain());
        assertEquals(UpChainView.REASON_TOP, view.getReason());
        verify(hrEmpManagerDao, org.mockito.Mockito.times(3)).queryData(any(DataQuery.class));
    }

    @Test
    void noLineAtStart_noManager() {
        when(hrEmpManagerDao.queryData(any(DataQuery.class))).thenReturn(noLine());

        UpChainView view = service.findFirstUpChain("A");

        assertTrue(view.getChain().isEmpty());
        assertEquals(UpChainView.REASON_NO_MANAGER, view.getReason());
    }

    @Test
    void noneSentinelAtStart_noManager() {
        // 有效线存在但上级为 NONE 哨兵（推导落空形态），与无有效线同语义
        when(hrEmpManagerDao.queryData(any(DataQuery.class))).thenReturn(line("NONE"));

        UpChainView view = service.findFirstUpChain("A");

        assertTrue(view.getChain().isEmpty());
        assertEquals(UpChainView.REASON_NO_MANAGER, view.getReason());
    }

    @Test
    void ringMidChain_detectedWithoutInfiniteLoop() {
        // A→B→C→B：走到已出现的 B 即判环，chain 截断在环前
        when(hrEmpManagerDao.queryData(any(DataQuery.class)))
                .thenReturn(line("B"), line("C"), line("B"));

        UpChainView view = service.findFirstUpChain("A");

        assertEquals(List.of("B", "C"), view.getChain());
        assertEquals(UpChainView.REASON_RING, view.getReason());
    }

    @Test
    void selfRing_detected() {
        // A→A：本人预占 seen，第一跳即环
        when(hrEmpManagerDao.queryData(any(DataQuery.class))).thenReturn(line("A"));

        UpChainView view = service.findFirstUpChain("A");

        assertTrue(view.getChain().isEmpty());
        assertEquals(UpChainView.REASON_RING, view.getReason());
    }

    @Test
    void brokenMidChain() {
        // A→B→C，C 无有效汇报线：链非空时缺线=断裂（区别于起点无上级）
        when(hrEmpManagerDao.queryData(any(DataQuery.class)))
                .thenReturn(line("B"), line("C"), noLine());

        UpChainView view = service.findFirstUpChain("A");

        assertEquals(List.of("B", "C"), view.getChain());
        assertEquals(UpChainView.REASON_BROKEN, view.getReason());
    }

    @Test
    void blankUser_shortCircuitWithoutQuery() {
        UpChainView view = service.findFirstUpChain("  ");

        assertTrue(view.getChain().isEmpty());
        assertEquals(UpChainView.REASON_NO_MANAGER, view.getReason());
        verify(hrEmpManagerDao, never()).queryData(any());
    }

    @Test
    void infiniteChain_cappedAtMaxDepth() {
        // 无限长链（脏数据）：每次返回一个全新上级，50 跳截断不栈溢出
        AtomicInteger seq = new AtomicInteger();
        when(hrEmpManagerDao.queryData(any(DataQuery.class)))
                .thenAnswer(inv -> line("u" + seq.incrementAndGet()));

        UpChainView view = service.findFirstUpChain("u0");

        assertEquals(50, view.getChain().size());
        assertEquals("u1", view.getChain().get(0));
        assertEquals("u50", view.getChain().get(49));
        assertEquals(UpChainView.REASON_MAX_DEPTH, view.getReason());
    }
}
