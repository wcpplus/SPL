package org.farm2.hr.service.impl;

import org.farm2.hr.dao.HrEmpBirthdayRemindDao;
import org.farm2.hr.domain.HrEmpBirthdayRemind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 生日提醒执行单元单测（仿合同到期提醒 S3）：锚占位幂等跳过、判缺插行+条件认领、认领失败不发事件。
 * 事件走静态总线不在此断言——builder 参数类型由 EventDefinitionRegistry 规格校验兜底
 * （错型=build() 抛异常=用例即失败）。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrEmpBirthdayRemindServiceImplTest {

    @Mock private HrEmpBirthdayRemindDao remindDao;

    private HrEmpBirthdayRemindServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new HrEmpBirthdayRemindServiceImpl(remindDao);
    }

    private String birthdayIn(long days) {
        return LocalDate.now().plusDays(days)
                .format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    @Test
    void skipsWhenAnchorRowExists() {
        //锚占位：任何状态都算已处理，不插行不认领
        when(remindDao.findByUserYearTier("qa01", "2026", "7")).thenReturn(new HrEmpBirthdayRemind());
        service.ensureAndFire("qa01", "张三", birthdayIn(5), 2026, 5, "7");
        verify(remindDao, never()).insert(any(HrEmpBirthdayRemind.class));
        verify(remindDao, never()).claim(any());
    }

    @Test
    void insertsAndClaimsWhenMissing() {
        when(remindDao.findByUserYearTier("qa01", "2026", "7")).thenReturn(null);
        when(remindDao.claim(any())).thenReturn(1);
        service.ensureAndFire("qa01", "张三", birthdayIn(5), 2026, 5, "7");
        ArgumentCaptor<HrEmpBirthdayRemind> captor = ArgumentCaptor.forClass(HrEmpBirthdayRemind.class);
        verify(remindDao).insert(captor.capture());
        assertEquals("0", captor.getValue().getState());
        assertEquals("qa01", captor.getValue().getUserkey());
        assertEquals("2026", captor.getValue().getYear());
        assertEquals("7", captor.getValue().getTier());
        verify(remindDao).claim(captor.getValue().getId());
    }

    @Test
    void skipsEmitWhenClaimLost() {
        //认领 0 行=他人已认领（多服务器），不再发事件链
        when(remindDao.findByUserYearTier("qa01", "2026", "1")).thenReturn(null);
        when(remindDao.claim(any())).thenReturn(0);
        service.ensureAndFire("qa01", "张三", birthdayIn(1), 2026, 1, "1");
        //insert 与 claim 都发生但无异常即通过（事件链在 claim 成功后才会走到）
        verify(remindDao).insert(any(HrEmpBirthdayRemind.class));
        verify(remindDao).claim(any());
    }
}
