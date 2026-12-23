package org.farm2.hr.service.impl;

import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.domain.HrEmpProfileValue;
import org.farm2.hr.dto.profile.ProfileMergeResultDto;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.domain.LocalUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 员工档案字段合并写入测试（HR_PROFILE_SAVE 业务动作的核心落库逻辑）。
 * DAO 以内存 List 模拟，验证字段级失效、未映射字段保留、附件注册移动/追加去重与完成度口径。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class HrEmpProfileMergeTest {

    @Mock private FormDefineServiceInter formDefineServiceImpl;
    @Mock private FormVersionServiceInter formVersionServiceImpl;
    @Mock private FormGroupDao formGroupDao;
    @Mock private FormFieldDao formFieldDao;
    @Mock private HrEmpProfileValueDao hrEmpProfileValueDao;
    @Mock private ResourceFileServiceInter resourceFileServiceImpl;
    @Mock private LocalUserDao localUserDao;
    //merge 路径不接触（@InjectMocks 可不注入）
    @Mock private org.farm2.files.dao.ResourceFileRegisteDao resourceFileRegisteDao;
    @Mock private org.farm2.auth.service.DicTypeServiceInter dicTypeServiceImpl;
    @Mock private org.farm2.auth.service.DicEntityServiceInter dicEntityServiceImpl;
    @Mock private org.farm2.luser.service.LocalUserServiceInter localUserServiceImpl;
    //v0.17.0：档案保存末尾对账联系方式；merge 用例不传 contacts，mock 空实现
    @Mock private org.farm2.luser.service.LocalContactsServiceInter localContactsServiceImpl;

    @InjectMocks
    private HrEmpProfileServiceImpl service;

    private static final String USERKEY = "u1";
    private static final String TEMPLATE_ID = "v1";

    /** 内存档案值存储（模拟 hr_emp_profile_value） */
    private final List<HrEmpProfileValue> store = new ArrayList<>();

    private FormField fName;
    private FormField fNote;
    private FormField fContract;

    @BeforeEach
    void setUp() {
        //集成式单测：各用例使用桩的子集（如早抛错路径），统一 lenient 避免多余桩误报
        //员工行锁成功
        lenient().when(localUserDao.lockByLoginname(USERKEY)).thenReturn(new LocalUser());
        //档案模板（HR_EMP_PROFILE 已发布）
        FormDefine define = new FormDefine();
        define.setId("def1");
        lenient().when(formDefineServiceImpl.getByKey("HR_EMP_PROFILE")).thenReturn(define);
        FormVersion template = new FormVersion();
        template.setId(TEMPLATE_ID);
        lenient().when(formVersionServiceImpl.getPublishedRow("def1")).thenReturn(template);
        //普通分组（字段归属）
        FormGroup group = new FormGroup();
        group.setId("g1");
        group.setName("基本信息");
        group.setGtype("1");
        lenient().when(formGroupDao.findByVersionid(TEMPLATE_ID)).thenReturn(List.of(group));
        fName = field("f_name", "姓名", "1", "1");
        fName.setGroupid("g1");
        fNote = field("f_note", "备注", "1", "0");
        fNote.setGroupid("g1");
        fContract = field("f_contract", "合同", "7", "0");
        fContract.setGroupid("g1");
        lenient().when(formFieldDao.findByVersionid(TEMPLATE_ID))
                .thenAnswer(inv -> new ArrayList<>(List.of(fName, fNote, fContract)));

        //内存 DAO 行为
        lenient().when(hrEmpProfileValueDao.findActiveByUserkey(USERKEY))
                .thenAnswer(inv -> store.stream().filter(r -> "1".equals(r.getState())).toList());
        lenient().doAnswer(inv -> {
            store.add(inv.getArgument(0));
            return null;
        }).when(hrEmpProfileValueDao).insert(any());
        lenient().doAnswer(inv -> {
            @SuppressWarnings("unchecked")
            List<String> fieldkeys = inv.getArgument(1);
            store.forEach(r -> {
                if (fieldkeys.contains(r.getFieldkey())) {
                    r.setState("9");
                }
            });
            return null;
        }).when(hrEmpProfileValueDao)
                .invalidateByUserkeyAndFieldkeys(eq(USERKEY), any(), any(), any());
    }

    private static FormField field(String key, String name, String type, String required) {
        FormField f = new FormField();
        f.setFieldkey(key);
        f.setName(name);
        f.setFieldtype(type);
        f.setIsrequired(required);
        return f;
    }

    private static org.farm2.flow.node.FlowDynamicArg arg(String target, Object value, String mode) {
        return new org.farm2.flow.node.FlowDynamicArg(target, value, mode);
    }

    private void seedRow(String fieldkey, String value) {
        HrEmpProfileValue row = new HrEmpProfileValue();
        row.setId("row-" + fieldkey + "-old");
        row.setUserkey(USERKEY);
        row.setTemplateid(TEMPLATE_ID);
        row.setFieldkey(fieldkey);
        row.setValue(value);
        row.setState("1");
        store.add(row);
    }

    @Test
    void mergeWritesOnlyMappedFieldAndPreservesOthers() {
        //未映射的必填姓名行保持有效；仅备注字段被失效重写
        seedRow("f_name", "张三");
        ProfileMergeResultDto result = service.mergeProfileFields(USERKEY,
                List.of(arg("f_note", "hello", "OVERWRITE")), "ins-x");
        //姓名旧行仍 active、备注新行 active
        List<HrEmpProfileValue> active = store.stream()
                .filter(r -> "1".equals(r.getState())).toList();
        assertEquals(2, active.size());
        assertEquals("张三", active.stream()
                .filter(r -> "f_name".equals(r.getFieldkey())
                        && "row-f_name-old".equals(r.getId())).findFirst().orElseThrow()
                .getValue());
        assertEquals("hello", active.stream()
                .filter(r -> "f_note".equals(r.getFieldkey())).findFirst().orElseThrow()
                .getValue());
        //失效仅涉及备注
        verify(hrEmpProfileValueDao).invalidateByUserkeyAndFieldkeys(
                eq(USERKEY), eq(List.of("f_note")), any(), any());
        assertEquals(100, result.getPercent());
        //合同未填：总完成率 2/3
        assertEquals(66, result.getPercentAll());
    }

    @Test
    void mergeUnfilledRequiredYieldsLowPercent() {
        //必填姓名无值，只写备注：必填完成率 0，总完成率 1/3
        ProfileMergeResultDto result = service.mergeProfileFields(USERKEY,
                List.of(arg("f_note", "hello", "OVERWRITE")), "ins-x");
        assertEquals(0, result.getPercent());
        assertEquals(33, result.getPercentAll());
    }

    @Test
    void getCompletionWithoutPublishedTemplateReturnsNull() {
        //档案体系未启用（无 HR_EMP_PROFILE 表单定义）：完成度返回 null（区别于"无必填项=100"）
        when(formDefineServiceImpl.getByKey("HR_EMP_PROFILE")).thenReturn(null);
        assertNull(service.getCompletion(USERKEY));
    }

    @Test
    void getCompletionComputesFromActiveValues() {
        //空档案：必填姓名未填 → 必填口径 0；三个可填项均空 → 全字段口径 0
        ProfileMergeResultDto empty = service.getCompletion(USERKEY);
        assertEquals(0, empty.getPercent());
        assertEquals(0, empty.getPercentAll());
        //补必填姓名后：必填口径 100，全字段口径 1/3（与 merge 返回同源同口径）
        seedRow("f_name", "张三");
        ProfileMergeResultDto filled = service.getCompletion(USERKEY);
        assertEquals(100, filled.getPercent());
        assertEquals(33, filled.getPercentAll());
    }

    @Test
    void mergeFileOverwriteMovesRegistration() {
        //旧合同值行注册全部注销，新值行重新 submit（文件可能相同也按新行重挂）
        seedRow("f_contract", "oldfid");
        stubFileExists("oldfid", "newfid");
        service.mergeProfileFields(USERKEY,
                List.of(arg("f_contract", List.of("newfid"), "OVERWRITE")), "ins-x");
        verify(resourceFileServiceImpl).cancelByApp(
                org.farm2.files.utils.Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE,
                "row-f_contract-old");
        List<HrEmpProfileValue> active = store.stream()
                .filter(r -> "1".equals(r.getState()) && "f_contract".equals(r.getFieldkey()))
                .toList();
        assertEquals(1, active.size());
        verify(resourceFileServiceImpl).submit(eq("newfid"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE),
                eq(active.get(0).getId()));
    }

    @Test
    void mergeFileAppendDedupesAndKeepsHistory() {
        //追加：fid1 已存在不重复，fid2 新增 → 2 条值行
        seedRow("f_contract", "fid1");
        stubFileExists("fid1", "fid2");
        service.mergeProfileFields(USERKEY,
                List.of(arg("f_contract", List.of("fid1", "fid2"), "APPEND")), "ins-x");
        List<HrEmpProfileValue> active = store.stream()
                .filter(r -> "1".equals(r.getState()) && "f_contract".equals(r.getFieldkey()))
                .toList();
        assertEquals(2, active.size());
        assertEquals(List.of("fid1", "fid2"),
                active.stream().map(HrEmpProfileValue::getValue).toList());
        //旧行注册注销，新两行各 submit
        verify(resourceFileServiceImpl).cancelByApp(
                org.farm2.files.utils.Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE,
                "row-f_contract-old");
        verify(resourceFileServiceImpl).submit(eq("fid1"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE),
                eq(active.get(0).getId()));
        verify(resourceFileServiceImpl).submit(eq("fid2"),
                eq(org.farm2.files.utils.Farm2RegisteTypeEnum.HR_EMP_PROFILE_VALUE),
                eq(active.get(1).getId()));
    }

    @Test
    void mergeRejectsUnknownEmployee() {
        when(localUserDao.lockByLoginname("ghost")).thenReturn(null);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.mergeProfileFields("ghost", List.of(), "ins-x"));
        assertEquals("员工不存在:ghost", e.getMessage());
        verify(hrEmpProfileValueDao, never()).insert(any());
    }

    @Test
    void mergeRejectsWhenTemplateMissing() {
        when(formVersionServiceImpl.getPublishedRow("def1")).thenReturn(null);
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.mergeProfileFields(USERKEY, List.of(), "ins-x"));
        assertEquals("尚未发布档案模板，不能写入档案", e.getMessage());
    }

    @Test
    void mergeRejectsUnknownTargetField() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.mergeProfileFields(USERKEY,
                        List.of(arg("f_gone", "x", "OVERWRITE")), "ins-x"));
        assertEquals("目标字段已不存在（档案表单可能已改版）：f_gone", e.getMessage());
    }

    /** 文件存在性校验桩（normalizeAndValidate FILE 分支按 id 查文件） */
    private void stubFileExists(String... ids) {
        when(resourceFileServiceImpl.getResourceFileById(any(), eq(false))).thenAnswer(inv -> {
            String id = inv.getArgument(0);
            if (!List.of(ids).contains(id)) {
                return null;
            }
            ResourceFile file = new ResourceFile();
            file.setId(id);
            file.setState("1");
            return file;
        });
    }
}
