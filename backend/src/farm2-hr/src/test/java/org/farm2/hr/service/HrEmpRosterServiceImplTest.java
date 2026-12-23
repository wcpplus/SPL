package org.farm2.hr.service;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.domain.FormDefine;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.farm2.hr.dao.HrEmpPositionDao;
import org.farm2.hr.dao.HrEmpProfileValueDao;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.service.impl.HrEmpRosterServiceImpl;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.service.LocalUserListQuerySupport;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBSort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 员工管理查询服务单测：规则白名单、默认状态、维度交集、排序白名单、本页富化、
 * PF_ 动态档案条件（v0.14.1）与动态列富化翻译。
 * 分类器用真实 Snapshot（其查询方法为纯内存逻辑），共享装配器 mock（ORGID/STATE 装配与本服务无关）。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpRosterServiceImplTest {

    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private LocalUserListQuerySupport querySupport;
    @Mock
    private HrEmpPositionDao hrEmpPositionDao;
    @Mock
    private HrEmpPositionServiceInter hrEmpPositionService;
    @Mock
    private HrEmpProfileValueDao hrEmpProfileValueDao;
    @Mock
    private FormDefineServiceInter formDefineService;
    @Mock
    private FormVersionServiceInter formVersionService;
    @Mock
    private FormGroupDao formGroupDao;
    @Mock
    private FormFieldDao formFieldDao;
    @Mock
    private DicEntityServiceInter dicEntityService;
    @Mock
    private DicTypeServiceInter dicTypeService;
    @Mock
    private LocalOrgDao localOrgDao;

    private HrEmpRosterServiceImpl service;
    private HrEmpStatusClassifier.Snapshot snapshot;

    /** u1 试用、u2 正式(有主岗)、u3 离职、u5 正式推定、u6 未入职；u2 入职日 20260101 */
    @BeforeEach
    void setUp() {
        Map<String, String> codes = new HashMap<>();
        codes.put("u1", "1");
        codes.put("u2", "2");
        codes.put("u3", "3");
        codes.put("u5", "2");
        snapshot = new HrEmpStatusClassifier.Snapshot(
                Set.of("u1", "u2", "u3", "u5", "u6"),
                codes, Set.of("u5"), Map.of("u2", "20260101"), Set.of());

        HrEmpStatusClassifier classifier = mock(HrEmpStatusClassifier.class);
        //未知 key 用例在分类前抛异常，用 lenient 避免严格模式报 UnnecessaryStubbing
        lenient().when(classifier.load()).thenReturn(snapshot);

        service = new HrEmpRosterServiceImpl(localUserService, querySupport,
                classifier, hrEmpPositionDao, hrEmpPositionService, hrEmpProfileValueDao,
                formDefineService, formVersionService, formGroupDao, formFieldDao,
                dicEntityService, dicTypeService, localOrgDao);
    }

    private DataResult mockOneRow(String loginname) {
        Map<String, Object> row = new HashMap<>();
        row.put("LOGINNAME", loginname);
        row.put("NAME", "员工" + loginname);
        DataResult result = new DataResult(List.of(row), 1, new DataQuery());
        when(localUserService.searchLocalUser(any())).thenReturn(result);
        return result;
    }

    /** 发布模板桩：普通组 g1 + 明细组 g2；列 f_phone(文本,g1)/f_grad(日期,g1)/f_deg(字典5,g1,dicX)/f_edu_row(文本,g2 明细列) */
    private void mockTemplate() {
        FormDefine define = new FormDefine();
        define.setId("def1");
        when(formDefineService.getByKey("HR_EMP_PROFILE")).thenReturn(define);
        FormVersion template = new FormVersion();
        template.setId("v1");
        template.setVersion(3);
        when(formVersionService.getPublishedRow("def1")).thenReturn(template);
        FormGroup normal = new FormGroup();
        normal.setId("g1");
        normal.setGtype("1");
        FormGroup detail = new FormGroup();
        detail.setId("g2");
        detail.setGtype("2");
        detail.setGroupkey("edu_history");
        when(formGroupDao.findByVersionid("v1")).thenReturn(List.of(normal, detail));
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(
                field("f_phone", "电话", "1", "g1", null, null),
                field("f_grad", "毕业日期", "4", "g1", null, null),
                field("f_deg", "学历", "5", "g1", "dicX", null),
                field("f_gender", "性别", "18", "g1", null, null),
                field("f_edu19", "学历(标准)", "19", "g1", null, null),
                field("f_idcard", "身份证号", "17", "g1", null, null),
                field("f_bd", "生日", "20", "g1", null, null),
                field("f_edu_row", "学校(明细列)", "1", "g2", null, null)));
    }

    private FormField field(String key, String name, String type, String groupid,
                            String dicid, String options) {
        FormField f = new FormField();
        f.setId(key);
        f.setFieldkey(key);
        f.setName(name);
        f.setFieldtype(type);
        f.setGroupid(groupid);
        f.setDicid(dicid);
        f.setOptions(options);
        return f;
    }

    @Test
    void 未知规则key直接拒绝() {
        DataQuery q = new DataQuery().addRule(new DBRule("PASSWORD", "x", "="));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.searchRoster(q, null));
        assertTrue(ex.getMessage().contains("PASSWORD"));
        verify(localUserService, never()).searchLocalUser(any());
    }

    @Test
    void 默认状态为未入职加试用加正式_并翻译为LOGINNAME集合() {
        mockOneRow("u1");
        service.searchRoster(new DataQuery(), null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        //集合参数为 0/1/2 四类：u1 试用、u2 正式、u5 推定、u6 未入职
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        assertEquals(Set.of("u1", "u2", "u5", "u6"), new java.util.HashSet<>(vals.values()));
        verify(querySupport).configure(any(DataQuery.class), eq(true));
    }

    @Test
    void 未入职筛选排除管理员账号() {
        //回归：驾驶舱"未入职"弹窗曾出现 sysadmin——管理员 admin 无事件无主岗天然落未入职差集，
        //但在快照 adminKeys 中，HR_STATUS=0 翻译出的登录名集合必须把它单点排除（u6 为同条件普通账号）
        Map<String, String> codes = new HashMap<>();
        codes.put("u1", "1");
        HrEmpStatusClassifier.Snapshot withAdmin = new HrEmpStatusClassifier.Snapshot(
                Set.of("u1", "u6", "admin"), codes, Set.of(), Map.of(), Set.of("admin"));
        HrEmpStatusClassifier classifier = mock(HrEmpStatusClassifier.class);
        when(classifier.load()).thenReturn(withAdmin);
        HrEmpRosterServiceImpl svc = new HrEmpRosterServiceImpl(localUserService, querySupport,
                classifier, hrEmpPositionDao, hrEmpPositionService, hrEmpProfileValueDao,
                formDefineService, formVersionService, formGroupDao, formFieldDao,
                dicEntityService, dicTypeService, localOrgDao);
        mockOneRow("u6");

        svc.searchRoster(new DataQuery().addRule(new DBRule("HR_STATUS", "0", "=")), null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        assertEquals(Set.of("u6"), new java.util.HashSet<>(vals.values()),
                "未入职集合只含普通账号 u6，管理员 admin 被排除");
    }

    @Test
    void 门户内部集合与状态维度取交集() {
        //④b leaveMonth 预置：HR_STATUS=3,4 集合（u3）∩ 服务端内部集合（u3,外人x）= u3
        mockOneRow("u3");

        DataQuery q = new DataQuery().addRule(new DBRule("HR_STATUS", "3,4", "="));
        service.searchRoster(q, null, java.util.List.of("u3", "x"));

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        assertEquals(Set.of("u3"), new java.util.HashSet<>(vals.values()));
    }

    @Test
    void 门户空内部集合收敛为零行() {
        //null=不收敛；非null空集合=交集后零行（本月零事件时弹窗零行/徽章零）
        mockOneRow("u3");
        service.searchRoster(new DataQuery().addRule(new DBRule("HR_STATUS", "3,4", "=")),
                null, java.util.List.of());

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        //空集合 retainAll 后 WhereInRule 应兜底为 NONE（零行）
        assertTrue(vals.containsValue("NONE") || vals.isEmpty());
    }

    @Test
    void 岗位维度与状态取交集_空维度零结果靠NONE兜底() {
        when(hrEmpPositionDao.findUserKeysByPositionId("p1")).thenReturn(List.of("u2", "u5"));
        mockOneRow("u2");

        DataQuery q = new DataQuery().addRule(new DBRule("POSITIONID", "p1", "="));
        service.searchRoster(q, null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        //状态默认 0/1/2（u1,u2,u5,u6）∩ 岗位 p1（u2,u5）= u2,u5
        assertEquals(Set.of("u2", "u5"), new java.util.HashSet<>(vals.values()));
    }

    @Test
    void 富化列一次补齐_推定标记与入职日来自快照() {
        DataResult result = mockOneRow("u2");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of(Map.of(
                "USERKEY", "u2", "POSITIONID", "p1", "POSITIONNAME", "工程师",
                "SERIESNAME", "研发", "LEVELNAME", "P5", "DUTYNAME", "开发")));

        service.searchRoster(new DataQuery(), null);

        Map<String, Object> row = result.getData().get(0);
        assertEquals("p1", row.get("POSITIONID"));
        assertEquals("工程师", row.get("POSITIONNAME"));
        assertEquals("研发", row.get("SERIESNAME"));
        assertEquals("2", row.get("STATUSCODE"));
        assertEquals(Boolean.FALSE, row.get("STATUSINFERRED"));
        assertEquals("20260101", row.get("ENTRYDATE"));
    }

    @Test
    void 无主岗员工岗位名占位_推定员工打标() {
        DataResult result = mockOneRow("u5");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());

        service.searchRoster(new DataQuery(), null);

        Map<String, Object> row = result.getData().get(0);
        assertEquals("—", row.get("POSITIONNAME"));
        assertEquals("2", row.get("STATUSCODE"));
        assertEquals(Boolean.TRUE, row.get("STATUSINFERRED"));
    }

    @Test
    void 非SQL列的排序请求被丢弃_透传列保留() {
        mockOneRow("u1");
        DataQuery q = new DataQuery();
        q.addSort(new DBSort("POSITIONNAME", DBSort.SORT_TYPE.ASC));
        q.addSort(new DBSort("NAME", DBSort.SORT_TYPE.DESC));

        service.searchRoster(q, null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        List<DBSort> sorts = captor.getValue().getSorts();
        assertEquals(1, sorts.size());
        assertEquals("NAME", sorts.get(0).getField());
    }

    @Test
    void 主表别名排序保留_其他别名丢弃() {
        mockOneRow("u1");
        DataQuery q = new DataQuery();
        q.addSort(new DBSort("A.CTIME", DBSort.SORT_TYPE.DESC));
        q.addSort(new DBSort("B.CTIME", DBSort.SORT_TYPE.DESC));

        service.searchRoster(q, null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        List<DBSort> sorts = captor.getValue().getSorts();
        //机构 join 别名 B 也有 CTIME，仅主表别名 A. 放行（防歧义），B.CTIME 按非白名单丢弃
        assertEquals(1, sorts.size());
        assertEquals("A.CTIME", sorts.get(0).getField());
        assertEquals(DBSort.SORT_TYPE.DESC, sorts.get(0).getSort_type());
    }

    //------------- PF_ 动态档案条件（v0.14.1）-------------

    @Test
    void PF文本like命中参与交集() {
        mockTemplate();
        when(hrEmpProfileValueDao.findUserKeysByProfileText("f_phone", "138")).thenReturn(List.of("u1"));
        mockOneRow("u1");

        DataQuery q = new DataQuery().addRule(new DBRule("PF_f_phone", "138", "like"));
        service.searchRoster(q, null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        //默认 0/1/2（u1,u2,u5,u6）∩ 文本命中（u1）= u1
        assertEquals(Set.of("u1"), new java.util.HashSet<>(vals.values()));
    }

    @Test
    void PF文本类型必须用like_等值被拒绝() {
        mockTemplate();
        DataQuery q = new DataQuery().addRule(new DBRule("PF_f_phone", "138", "="));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.searchRoster(q, null));
        assertTrue(ex.getMessage().contains("电话"));
        verify(localUserService, never()).searchLocalUser(any());
    }

    @Test
    void PF字典多值任一命中_逗号串拆分() {
        mockTemplate();
        when(hrEmpProfileValueDao.findUserKeysByProfileValues("f_deg", List.of("BK", "MS")))
                .thenReturn(List.of("u2", "u5"));
        mockOneRow("u2");

        DataQuery q = new DataQuery().addRule(new DBRule("PF_f_deg", "BK,MS", "="));
        service.searchRoster(q, null);

        ArgumentCaptor<DataQuery> captor = ArgumentCaptor.forClass(DataQuery.class);
        verify(localUserService).searchLocalUser(captor.capture());
        Map<String, Object> vals = captor.getValue().getRules().stream()
                .filter(r -> r instanceof org.farm2.tools.db.commons.WhereInRule)
                .findFirst().orElseThrow().getSafeValues();
        assertEquals(Set.of("u2", "u5"), new java.util.HashSet<>(vals.values()));
    }

    @Test
    void PF日期区间两端共用一次查询() {
        mockTemplate();
        when(hrEmpProfileValueDao.findUserKeysByProfileRange("f_grad", "20200101", "20251231"))
                .thenReturn(List.of("u1"));
        mockOneRow("u1");

        DataQuery q = new DataQuery()
                .addRule(new DBRule("PF_f_grad_FROM", "20200101", "="))
                .addRule(new DBRule("PF_f_grad_TO", "20251231", "="));
        service.searchRoster(q, null);
        verify(hrEmpProfileValueDao).findUserKeysByProfileRange("f_grad", "20200101", "20251231");
    }

    @Test
    void PF日期字段用等值形态被拒_要求区间() {
        mockTemplate();
        DataQuery q = new DataQuery().addRule(new DBRule("PF_f_grad", "20200101", "="));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.searchRoster(q, null));
        assertTrue(ex.getMessage().contains("毕业日期"));
    }

    @Test
    void PF不在模板的字key拒绝_明细列不可筛() {
        mockTemplate();
        DataQuery q = new DataQuery().addRule(new DBRule("PF_no_such", "x", "like"));
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.searchRoster(q, null));
        //DBRule 会把 key 大写化，断言不区分大小写
        assertTrue(ex.getMessage().toLowerCase().contains("no_such"));

        //明细组列（f_edu_row 在 g2 明细组）虽在模板字段表中，但不在标量字段集，同样拒绝
        DataQuery q2 = new DataQuery().addRule(new DBRule("PF_f_edu_row", "北大", "like"));
        assertThrows(RuntimeException.class, () -> service.searchRoster(q2, null));
    }

    //------------- 动态列富化（v0.14.1）-------------

    @Test
    void 动态列pivot_文本原值_字典翻译为名称_多值聚合为数组() {
        mockTemplate();
        //字典映射：BK→本科（与档案校验同链路）
        DicEntity entity = new DicEntity();
        entity.setId("ent1");
        when(dicEntityService.getDicEntityByKeyId("dicX")).thenReturn(entity);
        DicType bk = new DicType();
        bk.setKeyid("BK");
        bk.setName("本科");
        when(dicTypeService.getDicTypes(any(DataQuery.class))).thenReturn(List.of(bk));

        DataResult result = mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());
        //EAV：u1 电话一行（文本原值）+ 学历两行（多值，字典项翻译）
        when(hrEmpProfileValueDao.findActiveByUserkeysAndFieldkeys(List.of("u1"), List.of("f_phone", "f_deg")))
                .thenReturn(List.of(
                        Map.of("USERKEY", "u1", "FIELDKEY", "f_phone", "SEQ", "1", "VALUE", "13800000000"),
                        Map.of("USERKEY", "u1", "FIELDKEY", "f_deg", "SEQ", "1", "VALUE", "BK"),
                        Map.of("USERKEY", "u1", "FIELDKEY", "f_deg", "SEQ", "2", "VALUE", "ZZ")));

        service.searchRoster(new DataQuery(), List.of("f_phone", "f_deg"));

        Map<String, Object> row = result.getData().get(0);
        assertEquals("13800000000", row.get("f_phone"));
        assertEquals(List.of("本科", "ZZ"), row.get("f_deg"));//BK 翻译、缺失项 ZZ 落原值
    }

    @Test
    void 动态列非法fieldkey忽略不报错_模板外容错() {
        mockTemplate();
        DataResult result = mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());

        service.searchRoster(new DataQuery(), List.of("no_such_field", "f_edu_row"));

        Map<String, Object> row = result.getData().get(0);
        assertFalse(row.containsKey("no_such_field"));
        assertFalse(row.containsKey("f_edu_row"));
        verify(hrEmpProfileValueDao, never()).findActiveByUserkeysAndFieldkeys(anyList(), anyList());
    }

    @Test
    void 字典实体缺失时翻译容错落原值() {
        mockTemplate();
        when(dicEntityService.getDicEntityByKeyId("dicX")).thenReturn(null);

        DataResult result = mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());
        when(hrEmpProfileValueDao.findActiveByUserkeysAndFieldkeys(List.of("u1"), List.of("f_deg")))
                .thenReturn(List.of(Map.of("USERKEY", "u1", "FIELDKEY", "f_deg", "SEQ", "1", "VALUE", "BK")));

        service.searchRoster(new DataQuery(), List.of("f_deg"));
        assertEquals("BK", result.getData().get(0).get("f_deg"));
    }

    @Test
    void 元数据端点只含可成列标量字段并携带字典项清单() {
        mockTemplate();
        DicEntity entity = new DicEntity();
        entity.setId("ent1");
        when(dicEntityService.getDicEntityByKeyId("dicX")).thenReturn(entity);
        DicType bk = new DicType();
        bk.setKeyid("BK");
        bk.setName("本科");
        when(dicTypeService.getDicTypes(any(DataQuery.class))).thenReturn(List.of(bk));

        RosterProfileFieldsDto dto = service.getProfileFields();
        assertEquals("3", dto.getVersion());
        assertEquals(7, dto.getFields().size());//f_phone/f_grad/f_deg/f_gender/f_edu19/f_idcard/f_bd（明细列 f_edu_row 排除）
        RosterProfileFieldsDto.Item deg = dto.getFields().stream()
                .filter(i -> "f_deg".equals(i.getFieldkey())).findFirst().orElseThrow();
        assertEquals(1, deg.getDicItems().size());
        assertEquals("本科", deg.getDicItems().get(0).getName());
        //性别 18：内禀选项 2 项
        RosterProfileFieldsDto.Item gender = dto.getFields().stream()
                .filter(i -> "f_gender".equals(i.getFieldkey())).findFirst().orElseThrow();
        assertEquals(2, gender.getOptions().size());
        assertTrue(gender.getOptions().stream().anyMatch(o -> "MALE".equals(o.getValue()) && "男".equals(o.getLabel())));
        //学历 19：内禀选项 7 项
        RosterProfileFieldsDto.Item edu = dto.getFields().stream()
                .filter(i -> "f_edu19".equals(i.getFieldkey())).findFirst().orElseThrow();
        assertEquals(7, edu.getOptions().size());
        //身份证 17：无选项清单
        RosterProfileFieldsDto.Item idcard = dto.getFields().stream()
                .filter(i -> "f_idcard".equals(i.getFieldkey())).findFirst().orElseThrow();
        assertNull(idcard.getOptions());
    }

    @Test
    void 内禀选项字段富化时code翻译为名称() {
        mockTemplate();
        DataResult result = mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());
        when(hrEmpProfileValueDao.findActiveByUserkeysAndFieldkeys(List.of("u1"), List.of("f_gender", "f_edu19")))
                .thenReturn(List.of(
                        Map.of("USERKEY", "u1", "FIELDKEY", "f_gender", "SEQ", "1", "VALUE", "MALE"),
                        Map.of("USERKEY", "u1", "FIELDKEY", "f_edu19", "SEQ", "1", "VALUE", "BACHELOR")));

        service.searchRoster(new DataQuery(), List.of("f_gender", "f_edu19"));

        Map<String, Object> row = result.getData().get(0);
        assertEquals("男", row.get("f_gender"));
        assertEquals("大学本科", row.get("f_edu19"));
    }

    @Test
    void 性别学历按等值筛选() {
        mockTemplate();
        mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());
        when(hrEmpProfileValueDao.findUserKeysByProfileValues("f_gender", List.of("MALE", "FEMALE")))
                .thenReturn(List.of("u1"));

        DataQuery q = new DataQuery().addRule(new DBRule("PF_f_gender", "MALE,FEMALE", "="));
        service.searchRoster(q, null);

        verify(hrEmpProfileValueDao).findUserKeysByProfileValues("f_gender", List.of("MALE", "FEMALE"));
    }

    @Test
    void 生日类型按区间筛选() {
        mockTemplate();
        mockOneRow("u1");
        when(hrEmpPositionService.getCurrentMainsInfo(anyList())).thenReturn(List.of());
        when(hrEmpProfileValueDao.findUserKeysByProfileRange("f_bd", "19850101", "19851231"))
                .thenReturn(List.of("u1"));

        DataQuery q = new DataQuery()
                .addRule(new DBRule("PF_f_bd_FROM", "19850101", "="))
                .addRule(new DBRule("PF_f_bd_TO", "19851231", "="));
        service.searchRoster(q, null);

        //20 与日期 4 同走区间通道（FROM/TO），不落"条件值不能为空"拒绝
        verify(hrEmpProfileValueDao).findUserKeysByProfileRange("f_bd", "19850101", "19851231");
    }

    @Test
    void 性别分布按在职口径聚合并追加未填桶() {
        mockTemplate();
        //u1 首行为空值（不占名额，取第二行 MALE）、再一行 FEMALE 防重复计数；
        //u2 女、u3 未填、u4 男但不在职（不计）
        when(hrEmpProfileValueDao.findActiveValuesByFieldkey("f_gender")).thenReturn(List.of(
                Map.of("USERKEY", "u1", "VALUE", ""),
                Map.of("USERKEY", "u1", "VALUE", "MALE"),
                Map.of("USERKEY", "u1", "VALUE", "FEMALE"),
                Map.of("USERKEY", "u2", "VALUE", "FEMALE"),
                Map.of("USERKEY", "u4", "VALUE", "MALE")));

        var dist = service.distByBuiltinField("18", List.of("u1", "u2", "u3"));

        assertNotNull(dist);
        assertEquals(3, dist.size());
        assertEquals("MALE", dist.get(0).getCode());
        assertEquals(1, dist.get(0).getCount());//u1 首行男（u4 非在职不计）
        assertEquals("FEMALE", dist.get(1).getCode());
        assertEquals(1, dist.get(1).getCount());
        assertEquals("未填", dist.get(2).getLabel());
        assertEquals(1, dist.get(2).getCount());//u3
    }

    @Test
    void 非内禀类型或空类型时分布短路返回null() {
        //supports/null 检查前置，短路在模板加载之前，无需模板桩
        assertNull(service.distByBuiltinField("5", List.of("u1")));//非内禀类型
        assertNull(service.distByBuiltinField(null, List.of("u1")));//空 fieldtype 走契约语义不 NPE
    }

    @Test
    void 模板未配置该内禀字段时分布返回null() {
        //精简模板：只有文本字段，无 18/19 内禀字段
        FormDefine define = new FormDefine();
        define.setId("def1");
        when(formDefineService.getByKey("HR_EMP_PROFILE")).thenReturn(define);
        FormVersion template = new FormVersion();
        template.setId("v1");
        when(formVersionService.getPublishedRow("def1")).thenReturn(template);
        FormGroup normal = new FormGroup();
        normal.setId("g1");
        normal.setGtype("1");
        when(formGroupDao.findByVersionid("v1")).thenReturn(List.of(normal));
        when(formFieldDao.findByVersionid("v1")).thenReturn(List.of(
                field("f_phone", "电话", "1", "g1", null, null)));

        assertNull(service.distByBuiltinField("18", List.of("u1")));
    }

    @Test
    void 在职集合为空时分布全零且不退化为全量() {
        mockTemplate();
        //库里有值但在职集合为空：必须全部计 0（不得退化为全量统计），且无未填桶
        when(hrEmpProfileValueDao.findActiveValuesByFieldkey("f_gender")).thenReturn(List.of(
                Map.of("USERKEY", "u1", "VALUE", "MALE"),
                Map.of("USERKEY", "u2", "VALUE", "FEMALE")));

        var dist = service.distByBuiltinField("18", List.of());

        assertNotNull(dist);
        assertEquals(2, dist.size());
        assertEquals(0, dist.get(0).getCount());
        assertEquals(0, dist.get(1).getCount());
    }
}
