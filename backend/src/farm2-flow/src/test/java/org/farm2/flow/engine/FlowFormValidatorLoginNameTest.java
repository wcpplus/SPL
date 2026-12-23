package org.farm2.flow.engine;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.farm2.luser.domain.LocalUser;
import org.farm2.luser.service.LocalUserServiceInter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * FlowFormValidator 登录名字段（16）验重：
 * farm2_local_user 命中即占用（不分 STATE，禁用预建号也算）；空值/必填由通用口径处理。
 */
@ExtendWith(MockitoExtension.class)
class FlowFormValidatorLoginNameTest {

    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;
    @Mock private ResourceFileServiceInter resourceFileService;
    @Mock private FarmParameterInter farmParameter;
    @Mock private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    @Mock private LocalUserServiceInter localUserService;

    private FlowFormValidator validator;

    @BeforeEach
    void setUp() {
        validator = new FlowFormValidator(dicEntityService, dicTypeService,
                resourceFileService, farmParameter, localOrgDao, localUserService);
    }

    private FormTreeDto tree(FormFieldNodeDto field) {
        field.setName("登录名");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto t = new FormTreeDto();
        t.setGroups(List.of(group));
        return t;
    }

    private FormFieldNodeDto loginNameField() {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setFieldkey("loginname");
        field.setFieldtype("16");
        return field;
    }

    private LocalUser user(String loginname, String state) {
        LocalUser u = new LocalUser();
        u.setLoginname(loginname);
        u.setState(state);
        return u;
    }

    @Test
    void availableLoginNamePasses() {
        when(localUserService.getLocalUserByLoginName("newguy")).thenReturn(null);
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "newguy");
        assertTrue(validator.validate(tree(loginNameField()), data, false).isEmpty());
    }

    @Test
    void activeLoginNameRejected() {
        when(localUserService.getLocalUserByLoginName("oldguy")).thenReturn(user("oldguy", "1"));
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "oldguy");
        assertTrue(validator.validate(tree(loginNameField()), data, false)
                .get(0).contains("已被占用"));
    }

    /** 口径：禁用预建号（STATE=0）也算占用，提交前即拦截 */
    @Test
    void disabledPreCreatedLoginNameAlsoRejected() {
        when(localUserService.getLocalUserByLoginName("precreated")).thenReturn(user("precreated", "0"));
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "precreated");
        assertTrue(validator.validate(tree(loginNameField()), data, false)
                .get(0).contains("已被占用"));
    }

    /** 手工停用（STATE=8）同样算占用 */
    @Test
    void manuallyDisabledLoginNameAlsoRejected() {
        when(localUserService.getLocalUserByLoginName("stopped")).thenReturn(user("stopped", "8"));
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "stopped");
        assertTrue(validator.validate(tree(loginNameField()), data, false)
                .get(0).contains("已被占用"));
    }

    @Test
    void blankValueSkippedWhenOptional() {
        //非空判断先行：空白值对非必填字段直接放行，不触发查库
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "   ");
        assertTrue(validator.validate(tree(loginNameField()), data, false).isEmpty());
        org.mockito.Mockito.verify(localUserService,
                org.mockito.Mockito.never()).getLocalUserByLoginName(org.mockito.ArgumentMatchers.anyString());
    }

    /** 办理提交（editableOnly=true）：只读登录名字段不验重（值来自前序节点预填，防篡改由"只读不覆盖"口径兜底） */
    @Test
    void readonlyLoginNameSkippedOnComplete() {
        FormFieldNodeDto field = loginNameField();
        field.setReadonly("1");
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "sysadmin");//已占用也不查不拦
        assertTrue(validator.validate(tree(field), data, true).isEmpty());
        org.mockito.Mockito.verify(localUserService,
                org.mockito.Mockito.never()).getLocalUserByLoginName(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void surroundingSpacesTrimmedBeforeLookup() {
        when(localUserService.getLocalUserByLoginName("oldguy")).thenReturn(user("oldguy", "1"));
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", "  oldguy  ");
        assertTrue(validator.validate(tree(loginNameField()), data, false)
                .get(0).contains("已被占用"));
    }

    @Test
    void nonStringValueRejected() {
        Map<String, Object> data = new HashMap<>();
        data.put("loginname", List.of("oldguy"));
        assertTrue(validator.validate(tree(loginNameField()), data, false)
                .get(0).contains("登录名数据不合法"));
    }
}
