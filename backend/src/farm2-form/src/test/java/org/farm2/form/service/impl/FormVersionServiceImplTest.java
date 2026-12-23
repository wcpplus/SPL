package org.farm2.form.service.impl;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.dao.FormVersionDao;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FormVersionServiceImpl.saveDraft：自动编号不得与本次提交中显式标识（回显/复制带入）冲突。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class FormVersionServiceImplTest {

    @Mock private FormVersionDao formVersionDao;
    @Mock private FormGroupDao formGroupDao;
    @Mock private FormFieldDao formFieldDao;
    @Mock private FormDefineDao formDefineDao;
    @Mock private DicEntityServiceInter dicEntityServiceImpl;
    @InjectMocks private FormVersionServiceImpl service;

    /**模拟 DAO insert 生成 id，并收集行供 buildTree 回查 */
    private final List<FormGroup> insertedGroups = new ArrayList<>();
    private final List<FormField> insertedFields = new ArrayList<>();

    @BeforeEach
    void setUp() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("u1");
        FarmUserContextLoader.put(user);

        //getDraftRow：无现存草稿 → 内部新建（lenient：选项校验失败用例不走到后续桩）
        lenient().when(formVersionDao.findByDefineidAndState("def1", "0")).thenReturn(List.of());
        //versionIdsOf
        lenient().when(formVersionDao.findByDefineid("def1")).thenReturn(List.of());
        //maxNewKeySeq：数据库无 f### 存量
        lenient().when(formFieldDao.findByVersionids(any())).thenReturn(List.of());
        //validateCustomKey：显式 key 无历史冲突
        lenient().when(formFieldDao.findByDefineidAndFieldkey(any(), anyString())).thenReturn(List.of());

        lenient().doAnswer(inv -> {
            FormGroup g = inv.getArgument(0);
            g.setId("grp_" + (insertedGroups.size() + 1));
            insertedGroups.add(g);
            return null;
        }).when(formGroupDao).insert(any(FormGroup.class));
        lenient().doAnswer(inv -> {
            FormField f = inv.getArgument(0);
            f.setId("fld_" + (insertedFields.size() + 1));
            insertedFields.add(f);
            return null;
        }).when(formFieldDao).insert(any(FormField.class));

        //buildTree 回查（返回本次插入行）
        lenient().when(formGroupDao.findByVersionid(any())).thenAnswer(inv -> insertedGroups);
        lenient().when(formFieldDao.findByVersionid(any())).thenAnswer(inv -> insertedFields);
    }

    @AfterEach
    void clear() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void autoKeySkipsExplicitKeyBroughtByEchoGroup() {
        //组1（回显带入）：显式 f001；组2（新增无标识）：应自动得 f002，不得重复 f001
        FormTreeDto tree = new FormTreeDto();

        FormFieldNodeDto echoField = new FormFieldNodeDto();
        echoField.setName("回显字段");
        echoField.setFieldtype("1");
        echoField.setFieldkey("f001");
        FormGroupNodeDto g1 = new FormGroupNodeDto();
        g1.setName("回显组");
        g1.setFields(List.of(echoField));

        FormFieldNodeDto newField = new FormFieldNodeDto();
        newField.setName("新字段");
        newField.setFieldtype("1");//无 fieldkey：系统自动编号
        FormGroupNodeDto g2 = new FormGroupNodeDto();
        g2.setName("新组");
        g2.setFields(List.of(newField));

        tree.setGroups(List.of(g1, g2));

        service.saveDraft("def1", tree);

        assertEquals(2, insertedFields.size());
        assertEquals("f001", insertedFields.get(0).getFieldkey());
        assertEquals("f002", insertedFields.get(1).getFieldkey());
    }

    //---------------------------------------------------------- 用户详情（13）

    @Test
    void userDetailFieldAccepted() {
        //用户详情为合法类型：正常保存（无值也不报错）
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("调岗员工");
        field.setFieldtype("13");
        field.setFieldkey("f013");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));

        service.saveDraft("def1", tree);

        assertEquals(1, insertedFields.size());
        assertEquals("13", insertedFields.get(0).getFieldtype());
    }

    @Test
    void userDetailFieldInDetailGroupRejected() {
        //明细分组不支持用户详情字段
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("调岗员工");
        field.setFieldtype("13");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("明细组");
        group.setGtype("2");
        group.setGroupkey("items");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));

        assertThrows(RuntimeException.class, () -> service.saveDraft("def1", tree));
    }

    //---------------------------------------------------------- 登录名（16）

    @Test
    void loginNameFieldAccepted() {
        //登录名为合法类型：普通分组可保存（验重在流程提交期由 FlowFormValidator 执行，设计期不查库）
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("登录名");
        field.setFieldtype("16");
        field.setFieldkey("f016");
        field.setValidreg("^[a-zA-Z0-9_.@-]{2,64}$");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));

        service.saveDraft("def1", tree);

        assertEquals(1, insertedFields.size());
        assertEquals("16", insertedFields.get(0).getFieldtype());
    }

    @Test
    void loginNameFieldInDetailGroupRejected() {
        //明细分组不支持登录名字段（账号标量，行内验重无意义，后端保存拦截）
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("登录名");
        field.setFieldtype("16");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("明细组");
        group.setGtype("2");
        group.setGroupkey("items");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));

        assertThrows(RuntimeException.class, () -> service.saveDraft("def1", tree));
    }

    //---------------------------------------------------------- 档案字段（17/18/19）

    @Test
    void profileFieldTypesAccepted() {
        //身份证 17 / 性别 18 / 学历 19 均为合法类型
        for (String type : List.of("17", "18", "19")) {
            FormFieldNodeDto field = new FormFieldNodeDto();
            field.setName("字段" + type);
            field.setFieldtype(type);
            field.setFieldkey("f0" + type);
            FormGroupNodeDto group = new FormGroupNodeDto();
            group.setName("组");
            group.setFields(List.of(field));
            FormTreeDto tree = new FormTreeDto();
            tree.setGroups(List.of(group));

            service.saveDraft("def1", tree);
        }
        assertEquals(3, insertedFields.size());
    }

    @Test
    void profileFieldTypesAllowedInDetailGroup() {
        //与附件/人员类不同：17/18/19 允许进入明细分组（标量文本/单选项，明细链路支持）
        for (String type : List.of("17", "18", "19")) {
            FormFieldNodeDto field = new FormFieldNodeDto();
            field.setName("字段" + type);
            field.setFieldtype(type);
            FormGroupNodeDto group = new FormGroupNodeDto();
            group.setName("明细组");
            group.setGtype("2");
            group.setGroupkey("items" + type);
            group.setFields(List.of(field));
            FormTreeDto tree = new FormTreeDto();
            tree.setGroups(List.of(group));

            service.saveDraft("def1", tree);
        }
    }

    @Test
    void irrelevantConfigColumnsClearedByType() {
        //性别（18）不消费 dicid/validlen/validreg：即使树里带了残留（由文本/字典类型切来），持久化也置空，
        //防止 UI/flow 按旧长度正则拦截、API/导入放行的跨渠道口径分裂
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("性别");
        field.setFieldtype("18");
        field.setFieldkey("f018");
        field.setDicid("dicX");
        field.setValidlen(5);
        field.setValidreg("^\\d+$");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));

        service.saveDraft("def1", tree);

        FormField saved = insertedFields.get(0);
        assertEquals("18", saved.getFieldtype());
        assertNull(saved.getDicid());
        assertNull(saved.getValidlen());
        assertNull(saved.getValidreg());
    }

    //---------------------------------------------------------- 内置选项（11/12）

    /** 单字段树：一个内置选项字段（options JSON 落库） */
    private FormTreeDto optionTree(String options) {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("性别");
        field.setFieldtype("11");
        field.setOptions(options);
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));
        return tree;
    }

    @Test
    void optionFieldSavedWithOptions() {
        String options = "[{\"label\":\"男\",\"value\":\"1\"},{\"label\":\"女\",\"value\":\"2\"}]";
        service.saveDraft("def1", optionTree(options));
        assertEquals(1, insertedFields.size());
        assertEquals(options, insertedFields.get(0).getOptions());
    }

    @Test
    void nonOptionFieldOptionsCleared() {
        //类型切回文本后残留 options 不落库
        FormTreeDto tree = optionTree("[{\"label\":\"a\",\"value\":\"a\"}]");
        tree.getGroups().get(0).getFields().get(0).setFieldtype("1");
        service.saveDraft("def1", tree);
        assertNull(insertedFields.get(0).getOptions());
    }

    @Test
    void optionFieldWithoutOptionsRejected() {
        assertThrows(RuntimeException.class, () -> service.saveDraft("def1", optionTree("")));
        assertThrows(RuntimeException.class,
                () -> service.saveDraft("def1", optionTree("[]")));
    }

    @Test
    void optionFieldDuplicateValueRejected() {
        assertThrows(RuntimeException.class, () -> service.saveDraft("def1",
                optionTree("[{\"label\":\"a\",\"value\":\"x\"},{\"label\":\"b\",\"value\":\"x\"}]")));
    }

    @Test
    void optionFieldBlankLabelRejected() {
        assertThrows(RuntimeException.class, () -> service.saveDraft("def1",
                optionTree("[{\"label\":\"\",\"value\":\"x\"}]")));
    }

    //------------------------------------------------ 编辑已有字段改类型（f### 跨版本冲突豁免）

    /** 构造一个带显式 key 的单字段树（用于改类型/自定义 key 场景） */
    private FormTreeDto singleFieldTree(String key, String type) {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setName("合同类型");
        field.setFieldtype(type);
        field.setFieldkey(key);
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto tree = new FormTreeDto();
        tree.setGroups(List.of(group));
        return tree;
    }

    @Test
    void existingDraftFieldTypeChangeAllowed() {
        //回归：草稿已有 f007=选项单选(11)（发布版历史同 key 亦为 11），本次改为字典单选(5)应放行，
        //不得再因发布版旧行类型不同而误拦（误拦信息：f007 已被字段「合同类型」使用且类型不同）
        FormField oldDraftField = new FormField();
        oldDraftField.setFieldkey("f007");
        oldDraftField.setFieldtype("11");
        oldDraftField.setName("合同类型");
        //persistTree 开头查草稿旧字段（第 1 次）→ 存量行；其后 buildTree 回查 → 本次插入行
        AtomicInteger fieldQueryRound = new AtomicInteger();
        //草稿版本 id 在 mock 下为 null，匹配器须用 any()（anyString 不匹配 null）
        when(formFieldDao.findByVersionid(any())).thenAnswer(inv ->
                fieldQueryRound.getAndIncrement() == 0 ? List.of(oldDraftField) : insertedFields);
        when(dicEntityServiceImpl.getDicEntityByKeyId("dic1")).thenReturn(new DicEntity());

        FormTreeDto tree = singleFieldTree("f007", "5");
        tree.getGroups().get(0).getFields().get(0).setDicid("dic1");

        service.saveDraft("def1", tree);

        assertEquals(1, insertedFields.size());
        assertEquals("5", insertedFields.get(0).getFieldtype());
        assertEquals("f007", insertedFields.get(0).getFieldkey());
        //编辑草稿已有字段：不再跨版本比对类型（发布版旧行类型不同也不拦）
        verify(formFieldDao, never()).findByDefineidAndFieldkey(any(), org.mockito.ArgumentMatchers.eq("f007"));
    }

    @Test
    void newExplicitKeyConflictingHistoryTypeStillRejected() {
        //防护不回退：草稿无存量，新建字段手填的标识撞上别的历史字段且类型不同 → 仍拒绝
        FormField publishedField = new FormField();
        publishedField.setFieldkey("my_key");
        publishedField.setFieldtype("7");
        publishedField.setName("别的附件字段");
        when(formFieldDao.findByDefineidAndFieldkey(any(), anyString()))
                .thenReturn(List.of(publishedField));

        assertThrows(RuntimeException.class,
                () -> service.saveDraft("def1", singleFieldTree("my_key", "1")));
    }
}
