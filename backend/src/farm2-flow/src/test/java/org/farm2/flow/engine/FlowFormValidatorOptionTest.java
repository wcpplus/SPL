package org.farm2.flow.engine;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.form.dto.FormFieldNodeDto;
import org.farm2.form.dto.FormGroupNodeDto;
import org.farm2.form.dto.FormTreeDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * FlowFormValidator 校验：内置选项类（11/12 值须在 OPTIONS 的 value 集合内）
 * + 附件类（7：文件须存在、扩展名须在字段白名单或全局白名单内）。
 */
@ExtendWith(MockitoExtension.class)
class FlowFormValidatorOptionTest {

    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;
    @Mock private ResourceFileServiceInter resourceFileService;
    @Mock private FarmParameterInter farmParameter;
    @Mock private org.farm2.luser.dao.LocalOrgDao localOrgDao;
    @Mock private org.farm2.luser.service.LocalUserServiceInter localUserService;

    private FlowFormValidator validator;

    @BeforeEach
    void setUp() {
        validator = new FlowFormValidator(dicEntityService, dicTypeService,
                resourceFileService, farmParameter, localOrgDao, localUserService);
    }

    private FormTreeDto tree(FormFieldNodeDto field) {
        field.setName("字段");
        FormGroupNodeDto group = new FormGroupNodeDto();
        group.setName("组");
        group.setFields(List.of(field));
        FormTreeDto t = new FormTreeDto();
        t.setGroups(List.of(group));
        return t;
    }

    private FormFieldNodeDto optionField(String type) {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setFieldkey("gender");
        field.setFieldtype(type);
        field.setOptions("[{\"label\":\"男\",\"value\":\"1\"},{\"label\":\"女\",\"value\":\"2\"}]");
        return field;
    }

    // ---------------- 内置选项（11/12） ----------------

    @Test
    void singleValidValuePasses() {
        Map<String, Object> data = new HashMap<>();
        data.put("gender", "1");
        assertTrue(validator.validate(tree(optionField("11")), data, false).isEmpty());
    }

    @Test
    void singleInvalidValueRejected() {
        Map<String, Object> data = new HashMap<>();
        data.put("gender", "9");
        assertTrue(validator.validate(tree(optionField("11")), data, false)
                .get(0).contains("选项不合法"));
    }

    @Test
    void multiAllValidPasses() {
        Map<String, Object> data = new HashMap<>();
        data.put("gender", List.of("1", "2"));
        assertTrue(validator.validate(tree(optionField("12")), data, false).isEmpty());
    }

    @Test
    void multiContainsInvalidRejected() {
        Map<String, Object> data = new HashMap<>();
        data.put("gender", List.of("1", "x"));
        assertTrue(validator.validate(tree(optionField("12")), data, false)
                .get(0).contains("不合法选项"));
    }

    @Test
    void emptyOptionsRejectAnyValue() {
        FormFieldNodeDto field = optionField("11");
        field.setOptions("");
        Map<String, Object> data = new HashMap<>();
        data.put("gender", "1");
        assertTrue(validator.validate(tree(field), data, false)
                .get(0).contains("选项不合法"));
    }

    // ---------------- 字典单选（5）：合法项=字典实体（按 KEYID）下字典项 KEYID ----------------

    private FormFieldNodeDto dicField(String type) {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setFieldkey("ctype");
        field.setFieldtype(type);
        field.setDicid("HR_CONTRACT_TYPE");
        return field;
    }

    /**桩：字段 DICID 解析到字典实体，其下字典项 KEYID=TYPE_01/TYPE_02（与 HR 侧、前端同口径） */
    private void stubContractDict() {
        DicEntity entity = new DicEntity();
        entity.setId("ent1");
        entity.setKeyid("HR_CONTRACT_TYPE");
        when(dicEntityService.getDicEntityByKeyId("HR_CONTRACT_TYPE")).thenReturn(entity);
        when(dicTypeService.getDicTypes(any())).thenReturn(List.of(
                dicType("TYPE_01"), dicType("TYPE_02")));
    }

    private DicType dicType(String key) {
        DicType t = new DicType();
        t.setKeyid(key);
        return t;
    }

    @Test
    void dicSingleValidValuePasses() {
        stubContractDict();
        Map<String, Object> data = new HashMap<>();
        data.put("ctype", "TYPE_01");
        assertTrue(validator.validate(tree(dicField("5")), data, false).isEmpty());
    }

    @Test
    void dicSingleInvalidValueRejected() {
        //回归：旧实现误查 DicEntity.TYPE 导致合法项恒空，任何值（如 sysadmin）都被误拦
        stubContractDict();
        Map<String, Object> data = new HashMap<>();
        data.put("ctype", "sysadmin");
        assertTrue(validator.validate(tree(dicField("5")), data, false)
                .get(0).contains("选项不合法"));
    }

    @Test
    void dicMultiAllValidPasses() {
        stubContractDict();
        Map<String, Object> data = new HashMap<>();
        data.put("ctype", List.of("TYPE_01", "TYPE_02"));
        assertTrue(validator.validate(tree(dicField("6")), data, false).isEmpty());
    }

    // ---------------- 组织机构选择（15） ----------------

    private FormFieldNodeDto orgField() {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setFieldkey("department");
        field.setFieldtype("15");
        return field;
    }

    private org.farm2.luser.domain.LocalOrg org(String id, String state) {
        org.farm2.luser.domain.LocalOrg o = new org.farm2.luser.domain.LocalOrg();
        o.setId(id);
        o.setState(state);
        o.setName("研发部");
        return o;
    }

    @Test
    void orgValidValuePasses() {
        when(localOrgDao.findById("org1")).thenReturn(org("org1", "1"));
        Map<String, Object> data = new HashMap<>();
        data.put("department", "org1");
        assertTrue(validator.validate(tree(orgField()), data, false).isEmpty());
    }

    @Test
    void orgInactiveRejected() {
        when(localOrgDao.findById("org1")).thenReturn(org("org1", "0"));
        Map<String, Object> data = new HashMap<>();
        data.put("department", "org1");
        assertTrue(validator.validate(tree(orgField()), data, false)
                .get(0).contains("组织机构不存在或已停用"));
    }

    @Test
    void orgMissingRejected() {
        when(localOrgDao.findById("ghost")).thenReturn(null);
        Map<String, Object> data = new HashMap<>();
        data.put("department", "ghost");
        assertTrue(validator.validate(tree(orgField()), data, false)
                .get(0).contains("组织机构不存在或已停用"));
    }

    // ---------------- 附件扩展名白名单（7） ----------------

    private FormFieldNodeDto fileField(String exnames) {
        FormFieldNodeDto field = new FormFieldNodeDto();
        field.setFieldkey("contract");
        field.setFieldtype("7");
        field.setExnames(exnames);
        return field;
    }

    private ResourceFile rfile(String id, String exname) {
        ResourceFile rf = new ResourceFile();
        rf.setId(id);
        rf.setExname(exname);
        rf.setTitle("合同." + exname);
        return rf;
    }

    @Test
    void fileExtInFieldWhitelistPasses() {
        when(resourceFileService.getResourceFileById("fid1", true)).thenReturn(rfile("fid1", "pdf"));
        Map<String, Object> data = new HashMap<>();
        data.put("contract", List.of("fid1"));
        assertTrue(validator.validate(tree(fileField("pdf")), data, false).isEmpty());
    }

    @Test
    void fileExtNotInFieldWhitelistRejected() {
        when(resourceFileService.getResourceFileById("fid1", true)).thenReturn(rfile("fid1", "doc"));
        Map<String, Object> data = new HashMap<>();
        data.put("contract", List.of("fid1"));
        assertTrue(validator.validate(tree(fileField("pdf")), data, false)
                .get(0).contains("不允许的附件类型"));
    }

    @Test
    void blankFieldWhitelistFallsBackToGlobal() {
        //字段未配白名单：沿用全局白名单，doc 在全局内放行
        when(farmParameter.getStringListParameter("farm2.config.file.exnames"))
                .thenReturn(List.of("pdf", "doc"));
        when(resourceFileService.getResourceFileById("fid1", true)).thenReturn(rfile("fid1", "doc"));
        Map<String, Object> data = new HashMap<>();
        data.put("contract", List.of("fid1"));
        assertTrue(validator.validate(tree(fileField(null)), data, false).isEmpty());
    }

    @Test
    void uppercaseGlobalWhitelistDoesNotReject() {
        //全局参数含大写项：fallback 统一小写化，文件小写扩展名不误拦
        when(farmParameter.getStringListParameter("farm2.config.file.exnames"))
                .thenReturn(List.of("PDF", "DOC"));
        when(resourceFileService.getResourceFileById("fid1", true)).thenReturn(rfile("fid1", "pdf"));
        Map<String, Object> data = new HashMap<>();
        data.put("contract", List.of("fid1"));
        assertTrue(validator.validate(tree(fileField(null)), data, false).isEmpty());
    }

    @Test
    void missingFileRejected() {
        when(resourceFileService.getResourceFileById("fidX", true)).thenReturn(null);
        Map<String, Object> data = new HashMap<>();
        data.put("contract", List.of("fidX"));
        assertTrue(validator.validate(tree(fileField("pdf")), data, false)
                .get(0).contains("不存在的附件"));
    }
}
