package org.farm2.hr.timer;

import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.service.HrEmpBirthdayRemindServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 生日提醒扫描器单测：模板字段门控（未配置零处理）、T-7/T-1 双档、在职集合过滤、
 * 窗口外/当天/非法生日串跳过、每员工首行去重。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrEmpBirthdayRemindScannerTest {

    @Mock private HrEmpProfileValueDao profileValueDao;
    @Mock private HrEmpBirthdayRemindServiceInter remindService;
    @Mock private HrEmpStatusClassifier hrEmpStatusClassifier;
    @Mock private LocalUserServiceInter localUserService;
    @Mock private FormDefineServiceInter formDefineService;
    @Mock private FormVersionServiceInter formVersionService;
    @Mock private FormFieldDao formFieldDao;
    @Mock private FormGroupDao formGroupDao;

    private HrEmpBirthdayRemindScanner scanner;

    @BeforeEach
    void setUp() {
        // M2 起生日源解析提取为共享件 HrEmpBirthdaySource：form 四依赖装在真实共享件上注入 scanner，
        // 用例断言不变（解析逻辑经 scan() 路径照常覆盖）
        org.farm2.hr.service.impl.HrEmpBirthdaySource birthdaySource =
                new org.farm2.hr.service.impl.HrEmpBirthdaySource();
        ReflectionTestUtils.setField(birthdaySource, "formDefineService", formDefineService);
        ReflectionTestUtils.setField(birthdaySource, "formVersionService", formVersionService);
        ReflectionTestUtils.setField(birthdaySource, "formFieldDao", formFieldDao);
        ReflectionTestUtils.setField(birthdaySource, "formGroupDao", formGroupDao);
        scanner = new HrEmpBirthdayRemindScanner();
        ReflectionTestUtils.setField(scanner, "profileValueDao", profileValueDao);
        ReflectionTestUtils.setField(scanner, "remindService", remindService);
        ReflectionTestUtils.setField(scanner, "hrEmpStatusClassifier", hrEmpStatusClassifier);
        ReflectionTestUtils.setField(scanner, "localUserService", localUserService);
        ReflectionTestUtils.setField(scanner, "birthdaySource", birthdaySource);
        //默认：模板只有普通分组（全部字段为标量；明细组场景由用例自行重桩）
        FormGroup normal = new FormGroup();
        normal.setId("g1");
        normal.setGtype("1");
        lenient().when(formGroupDao.findByVersionid("v1")).thenReturn(List.of(normal));
        lenient().when(hrEmpStatusClassifier.load()).thenReturn(snapshot());
        lenient().when(localUserService.getLocalUserByLoginName(anyString(), eq(true)))
                .thenAnswer(inv -> {
                    LocalUser u = new LocalUser();
                    u.setLoginname(inv.getArgument(0));
                    u.setName("员工" + inv.getArgument(0));
                    return u;
                });
        //默认：模板含生日类型（20）字段（锚定按类型不按标识，fieldkey 任意）
        FormDefine define = new FormDefine();
        define.setId("def1");
        lenient().when(formDefineService.getByKey("HR_EMP_PROFILE")).thenReturn(define);
        FormVersion published = new FormVersion();
        published.setId("v1");
        lenient().when(formVersionService.getPublishedRow("def1")).thenReturn(published);
        FormField birthdayField = new FormField();
        birthdayField.setFieldkey("bd");
        birthdayField.setFieldtype("20");
        lenient().when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(birthdayField));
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

    /** 构造生日值：今年 MMdd=今天+days（跨年场景 MMdd 取明年同日，扫描器按 MMdd 匹配不受影响） */
    private Map<String, Object> row(String userkey, long daysAhead) {
        LocalDate date = LocalDate.now().plusDays(daysAhead);
        //年份取 1990：值是出生日期，MMdd 对齐目标日即可
        return Map.of("USERKEY", userkey, "VALUE",
                "1990" + date.format(DateTimeFormatter.ofPattern("MMdd")));
    }

    @Test
    void templateWithoutBirthdayFieldSleeps() {
        //模板删除生日字段：功能休眠，值行都不查
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of());
        scanner.scan();
        verify(profileValueDao, never()).findActiveValuesByFieldkey(anyString());
        verify(remindService, never()).ensureAndFire(anyString(), anyString(), anyString(),
                anyInt(), anyInt(), anyString());
    }

    @Test
    void tier7OnlyWhenDaysBetween2And7() {
        when(profileValueDao.findActiveValuesByFieldkey("bd"))
                .thenReturn(List.of(row("qa01", 5)));
        scanner.scan();
        //year 期望按 row() 同一公式动态计算：年末（now+5 跨年）时生日档归明年，断言随动不翻车
        verify(remindService).ensureAndFire(eq("qa01"), anyString(), anyString(),
                eq(LocalDate.now().plusDays(5).getYear()), eq(5), eq("7"));
        verify(remindService, never()).ensureAndFire(anyString(), anyString(), anyString(),
                anyInt(), anyInt(), eq("1"));
    }

    @Test
    void dualTiersWhenDaysIs1() {
        //剩 1 天：T-7 迟到补发 + T-1 双档判缺（中途录入生日场景）
        when(profileValueDao.findActiveValuesByFieldkey("bd"))
                .thenReturn(List.of(row("qa01", 1)));
        scanner.scan();
        verify(remindService).ensureAndFire(anyString(), anyString(), anyString(),
                anyInt(), anyInt(), eq("7"));
        verify(remindService).ensureAndFire(anyString(), anyString(), anyString(),
                anyInt(), anyInt(), eq("1"));
    }

    @Test
    void skipsOffDutyTodayAndOutOfWindow() {
        when(profileValueDao.findActiveValuesByFieldkey("bd")).thenReturn(List.of(
                row("qa03", 3),   //离职（不在职集合）
                row("qa01", 0),   //当天生日不补发
                row("qa02", 8))); //窗口外
        scanner.scan();
        verify(remindService, never()).ensureAndFire(anyString(), anyString(), anyString(),
                anyInt(), anyInt(), anyString());
    }

    @Test
    void skipsInvalidBirthdayAndDedupsRows() {
        when(profileValueDao.findActiveValuesByFieldkey("bd")).thenReturn(List.of(
                Map.of("USERKEY", "qa01", "VALUE", "19901301"),//非法：13 月
                row("qa01", 5), row("qa01", 6)));//同员工多行只取首行
        scanner.scan();
        verify(remindService).ensureAndFire(eq("qa01"), anyString(), anyString(),
                anyInt(), eq(5), eq("7"));
    }

    /** 构造身份证号行：生日嵌在第 7~14 位（扫描器只截取不验校验位，校验由保存期 FormIdCardRule 兜底） */
    private Map<String, Object> idCardRow(String userkey, long daysAhead) {
        LocalDate date = LocalDate.now().plusDays(daysAhead);
        return Map.of("USERKEY", userkey, "VALUE",
                "1101011990" + date.format(DateTimeFormatter.ofPattern("MMdd")) + "001X");
    }

    @Test
    void fallsBackToIdCardWhenNoBirthdayField() {
        //模板只有身份证（17）字段：回退从证件号第 7~14 位派生生日
        FormField idCardField = new FormField();
        idCardField.setFieldkey("f_idcard");
        idCardField.setFieldtype("17");
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(idCardField));
        when(profileValueDao.findActiveValuesByFieldkey("f_idcard"))
                .thenReturn(List.of(idCardRow("qa01", 5)));
        scanner.scan();
        verify(remindService).ensureAndFire(eq("qa01"), anyString(), anyString(),
                eq(LocalDate.now().plusDays(5).getYear()), eq(5), eq("7"));
    }

    @Test
    void detailGroupBirthdayColumnSkippedAndFallsBackToIdCard() {
        //生日（20）被误配进明细组：锚定跳过明细列（其值按 GROUPKEY 整组存储查不到），回退标量身份证
        FormGroup detail = new FormGroup();
        detail.setId("g2");
        detail.setGtype("2");
        when(formGroupDao.findByVersionid("v1")).thenReturn(List.of(detail));
        FormField detailBirthday = new FormField();
        detailBirthday.setFieldkey("bd_row");
        detailBirthday.setFieldtype("20");
        detailBirthday.setGroupid("g2");
        FormField idCardField = new FormField();
        idCardField.setFieldkey("f_idcard");
        idCardField.setFieldtype("17");
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(detailBirthday, idCardField));
        when(profileValueDao.findActiveValuesByFieldkey("f_idcard"))
                .thenReturn(List.of(idCardRow("qa01", 5)));
        scanner.scan();
        verify(profileValueDao, never()).findActiveValuesByFieldkey("bd_row");
        verify(remindService).ensureAndFire(eq("qa01"), anyString(), anyString(),
                anyInt(), eq(5), eq("7"));
    }

    @Test
    void birthdayFieldWinsOverIdCard() {
        //生日（20）与身份证（17）同存：只查生日字段值行，不回退
        FormField birthdayField = new FormField();
        birthdayField.setFieldkey("bd");
        birthdayField.setFieldtype("20");
        FormField idCardField = new FormField();
        idCardField.setFieldkey("f_idcard");
        idCardField.setFieldtype("17");
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(idCardField, birthdayField));
        when(profileValueDao.findActiveValuesByFieldkey("bd"))
                .thenReturn(List.of(row("qa01", 5)));
        scanner.scan();
        verify(profileValueDao, never()).findActiveValuesByFieldkey("f_idcard");
        verify(remindService).ensureAndFire(eq("qa01"), anyString(), anyString(),
                anyInt(), eq(5), eq("7"));
    }
}
