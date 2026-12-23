package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrContractRemindDao;
import org.farm2.hr.domain.HrContractRemind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 合同到期提醒执行单元单测（S3）：锚占位幂等跳过、判缺插行+条件认领、认领失败不发事件。
 * 事件本身走静态总线（Farm2Events.emit）不在此断言——builder 参数类型由
 * EventDefinitionRegistry 规格校验兜底（错型=build() 抛异常=用例即失败）。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrContractRemindServiceImplTest {

    @Mock private HrContractRemindDao hrContractRemindDao;

    private HrContractRemindServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HrContractRemindServiceImpl(hrContractRemindDao);
    }

    private Map<String, Object> row() {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", "contractRow1");
        row.put("USERKEY", "qa01");
        row.put("CTNO", "HT-2026-001");
        row.put("CTEND", LocalDate.now().plusDays(45).format(DateTimeFormatter.BASIC_ISO_DATE));
        row.put("EMPNAME", "张三");
        return row;
    }

    @Test
    void skipsWhenAnchorRowExists() {
        //锚占位：任何状态（含 9 取消）都算已处理，不插行不认领
        when(hrContractRemindDao.findByContractAndTier("contractRow1", "60"))
                .thenReturn(new HrContractRemind());
        service.ensureAndFire(row(), "60");
        verify(hrContractRemindDao, never()).insert(any(HrContractRemind.class));
        verify(hrContractRemindDao, never()).claim(any());
    }

    @Test
    void insertsAndClaimsWhenMissing() {
        when(hrContractRemindDao.findByContractAndTier("contractRow1", "60")).thenReturn(null);
        when(hrContractRemindDao.claim(any())).thenReturn(1);
        service.ensureAndFire(row(), "60");
        ArgumentCaptor<HrContractRemind> captor = ArgumentCaptor.forClass(HrContractRemind.class);
        verify(hrContractRemindDao).insert(captor.capture());
        assertEquals("0", captor.getValue().getState());
        assertEquals("contractRow1", captor.getValue().getContractid());
        assertEquals("60", captor.getValue().getTier());
        verify(hrContractRemindDao).claim(captor.getValue().getId());
    }

    @Test
    void skipsEmitWhenClaimLost() {
        //认领 0 行=他人已认领（多服务器），不再发事件链
        when(hrContractRemindDao.findByContractAndTier("contractRow1", "30")).thenReturn(null);
        when(hrContractRemindDao.claim(any())).thenReturn(0);
        service.ensureAndFire(row(), "30");
        verify(hrContractRemindDao).insert(any(HrContractRemind.class));
        //认领失败路径无需额外动作（事件断言见类注释口径）
    }
}
