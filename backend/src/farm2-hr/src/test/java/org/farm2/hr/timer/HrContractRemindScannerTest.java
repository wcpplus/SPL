package org.farm2.hr.timer;

import org.farm2.hr.dao.HrContractDao;
import org.farm2.hr.service.HrContractRemindServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 合同到期提醒扫描器单测（S3）：档位判定（days∈(30,60] 仅 T60；days∈(0,30] 双档判缺=迟到补发）、
 * 在职集合过滤（离职员工不发）、单行异常隔离。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrContractRemindScannerTest {

    @Mock private HrContractDao hrContractDao;
    @Mock private HrContractRemindServiceInter hrContractRemindService;
    @Mock private HrEmpStatusClassifier hrEmpStatusClassifier;

    private HrContractRemindScanner scanner;

    @BeforeEach
    void setUp() {
        scanner = new HrContractRemindScanner();
        ReflectionTestUtils.setField(scanner, "hrContractDao", hrContractDao);
        ReflectionTestUtils.setField(scanner, "hrContractRemindService", hrContractRemindService);
        ReflectionTestUtils.setField(scanner, "hrEmpStatusClassifier", hrEmpStatusClassifier);
        //在职快照（qa01 试用、qa02 正式、qa03 离职不在集合）
        lenient().when(hrEmpStatusClassifier.load()).thenReturn(snapshot());
        lenient().when(hrContractDao.findExpiringCandidates(anyString(), anyString(), anyInt()))
                .thenReturn(List.of());
    }

    private HrEmpStatusClassifier.Snapshot snapshot() {
        try {
            java.lang.reflect.Constructor<HrEmpStatusClassifier.Snapshot> ctor =
                    HrEmpStatusClassifier.Snapshot.class.getDeclaredConstructor(
                            java.util.Set.class, java.util.Map.class, java.util.Set.class,
                            java.util.Map.class, java.util.Set.class);
            ctor.setAccessible(true);
            java.util.Set<String> universe = new java.util.HashSet<>(List.of("qa01", "qa02", "qa03"));
            java.util.Map<String, String> statuses = new java.util.HashMap<>();
            statuses.put("qa01", "1");
            statuses.put("qa02", "2");
            statuses.put("qa03", "3");
            return ctor.newInstance(universe, statuses, new java.util.HashSet<>(),
                    new java.util.HashMap<>(), java.util.Set.of());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> row(String userkey, long daysToEnd) {
        Map<String, Object> row = new HashMap<>();
        row.put("ID", "contract-" + userkey);
        row.put("USERKEY", userkey);
        row.put("CTNO", "HT-" + userkey);
        row.put("CTEND", LocalDate.now().plusDays(daysToEnd)
                .format(DateTimeFormatter.BASIC_ISO_DATE));
        row.put("EMPNAME", "员工" + userkey);
        return row;
    }

    @Test
    void tier60OnlyWhenDaysAbove30() {
        when(hrContractDao.findExpiringCandidates(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(row("qa01", 45)));
        scanner.scan();
        verify(hrContractRemindService).ensureAndFire(any(), eq("60"));
        verify(hrContractRemindService, never()).ensureAndFire(any(), eq("30"));
    }

    @Test
    void dualTiersWhenDaysWithin30() {
        //剩余 25 天：T60 迟到补发 + T30 双档判缺（中途入库/改期场景）
        when(hrContractDao.findExpiringCandidates(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(row("qa01", 25)));
        scanner.scan();
        verify(hrContractRemindService).ensureAndFire(any(), eq("60"));
        verify(hrContractRemindService).ensureAndFire(any(), eq("30"));
    }

    @Test
    void skipsOffDutyEmployee() {
        //离职员工（qa03 不在职集合）不发
        when(hrContractDao.findExpiringCandidates(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(row("qa03", 40)));
        scanner.scan();
        verify(hrContractRemindService, never()).ensureAndFire(any(), anyString());
    }

    @Test
    void isolatesRowFailure() {
        //首行异常不影响次行处理
        Map<String, Object> bad = row("qa01", 40);
        Map<String, Object> good = row("qa02", 40);
        when(hrContractDao.findExpiringCandidates(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(bad, good));
        doThrow(new RuntimeException("boom")).when(hrContractRemindService)
                .ensureAndFire(eq(bad), eq("60"));
        scanner.scan();
        verify(hrContractRemindService).ensureAndFire(eq(good), eq("60"));
    }
}
