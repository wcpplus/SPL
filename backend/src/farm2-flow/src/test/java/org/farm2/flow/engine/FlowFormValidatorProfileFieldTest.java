package org.farm2.flow.engine;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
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
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * FlowFormValidator 档案字段（17 身份证 / 18 性别 / 19 学历）校验。
 */
@ExtendWith(MockitoExtension.class)
class FlowFormValidatorProfileFieldTest {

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
        field.setName(field.getName() == null ? "字段" : field.getName());
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto t = new FormTreeDto();
        t.setGroups(List.of(group));
        return t;
    }

    private FormFieldNodeDto field(String type, String key) {
        FormFieldNodeDto f = new FormFieldNodeDto();
        f.setFieldtype(type);
        f.setFieldkey(key);
        f.setName(key);
        return f;
    }

    private Map<String, Object> data(String key, Object v) {
        Map<String, Object> d = new HashMap<>();
        d.put(key, v);
        return d;
    }

    // ---------------- 身份证（17） ----------------

    @Test
    void validIdCardPasses() {
        assertTrue(validator.validate(tree(field("17", "idcard")), data("idcard", "11010519491231002X"), false).isEmpty());
    }

    @Test
    void invalidIdCardRejected() {
        //校验位错误
        assertTrue(validator.validate(tree(field("17", "idcard")), data("idcard", "110105194912310021"), false)
                .get(0).contains("身份证号不合法"));
        //15 位旧号不收
        assertTrue(validator.validate(tree(field("17", "idcard")), data("idcard", "110105491231002"), false)
                .get(0).contains("身份证号不合法"));
    }

    @Test
    void blankIdCardSkippedWhenOptional() {
        assertTrue(validator.validate(tree(field("17", "idcard")), data("idcard", ""), false).isEmpty());
    }

    // ---------------- 性别（18）/学历（19） ----------------

    @Test
    void validBuiltinOptionPasses() {
        assertTrue(validator.validate(tree(field("18", "gender")), data("gender", "FEMALE"), false).isEmpty());
        assertTrue(validator.validate(tree(field("19", "education")), data("education", "BACHELOR"), false).isEmpty());
    }

    @Test
    void invalidBuiltinOptionRejected() {
        assertTrue(validator.validate(tree(field("18", "gender")), data("gender", "1"), false)
                .get(0).contains("选项不合法"));
        assertTrue(validator.validate(tree(field("19", "education")), data("education", "本科"), false)
                .get(0).contains("选项不合法"));
    }

    @Test
    void nonStringBuiltinOptionRejected() {
        assertTrue(validator.validate(tree(field("18", "gender")), data("gender", List.of("MALE")), false)
                .get(0).contains("选项不合法"));
    }

    @Test
    void profileFieldsDoNotTouchUserOrDicServices() {
        //17/18/19 校验纯本地：不查用户表、不查字典
        validator.validate(tree(field("18", "gender")), data("gender", "MALE"), false);
        validator.validate(tree(field("17", "idcard")), data("idcard", "11010519491231002X"), false);
        verifyNoInteractions(localUserService, dicEntityService, dicTypeService, localOrgDao);
    }
}
