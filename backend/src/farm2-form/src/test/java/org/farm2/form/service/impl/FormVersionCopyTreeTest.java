package org.farm2.form.service.impl;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.dao.FormVersionDao;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FormVersionServiceImpl.copyTreeToDefine：跨定义整树复制（流程复制级联内联表单用）。
 * 底本=草稿优先/无草稿取当前发布；FIELDKEY 不变；源无版本则不动。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class FormVersionCopyTreeTest {

    @Mock private FormVersionDao formVersionDao;
    @Mock private FormGroupDao formGroupDao;
    @Mock private FormFieldDao formFieldDao;
    @Mock private FormDefineDao formDefineDao;
    @Mock private DicEntityServiceInter dicEntityServiceImpl;
    @InjectMocks private FormVersionServiceImpl service;

    /**模拟 DAO insert 生成主键（生产由 SuperDao 落库时赋值，被复制的组 ID 映射依赖此） */
    @org.junit.jupiter.api.BeforeEach
    void stubInsertIds() {
        org.mockito.Mockito.lenient().doAnswer(inv -> {
            ((FormVersion) inv.getArgument(0)).setId("vNew");
            return null;
        }).when(formVersionDao).insert(any(FormVersion.class));
        org.mockito.Mockito.lenient().doAnswer(inv -> {
            ((FormGroup) inv.getArgument(0)).setId("gNew");
            return null;
        }).when(formGroupDao).insert(any(FormGroup.class));
        org.mockito.Mockito.lenient().doAnswer(inv -> {
            ((FormField) inv.getArgument(0)).setId("fNew");
            return null;
        }).when(formFieldDao).insert(any(FormField.class));
    }

    private FormVersion version(String id, String note) {
        FormVersion v = new FormVersion();
        v.setId(id);
        v.setNote(note);
        return v;
    }

    private void stubSourceTree(String sourceVersionid) {
        FormGroup group = new FormGroup();
        group.setId("g1");
        group.setName("基本信息");
        group.setGroupkey("g1");
        group.setSortcode(1);
        FormField field = new FormField();
        field.setId("f1");
        field.setGroupid("g1");
        field.setFieldkey("f001");
        field.setName("姓名");
        field.setFieldtype("1");
        when(formGroupDao.findByVersionid(sourceVersionid)).thenReturn(List.of(group));
        when(formFieldDao.findByVersionid(sourceVersionid)).thenReturn(List.of(field));
    }

    @Test
    void copyPrefersDraftTree() {
        when(formVersionDao.findByDefineidAndState("src", "0")).thenReturn(List.of(version("svD", "草稿注")));
        stubSourceTree("svD");

        service.copyTreeToDefine("src", "tgt");

        //新草稿行：归属目标定义、state=0、version=0、备注沿用
        ArgumentCaptor<FormVersion> versionCap = ArgumentCaptor.forClass(FormVersion.class);
        verify(formVersionDao).insert(versionCap.capture());
        assertEquals("tgt", versionCap.getValue().getDefineid());
        assertEquals("0", versionCap.getValue().getState());
        assertEquals(0, versionCap.getValue().getVersion());
        assertEquals("草稿注", versionCap.getValue().getNote());
        assertNotNull(versionCap.getValue().getId());
        //组/字段复制到新版本下：FIELDKEY 不变、组归属重映射
        ArgumentCaptor<FormGroup> groupCap = ArgumentCaptor.forClass(FormGroup.class);
        verify(formGroupDao).insert(groupCap.capture());
        assertEquals(versionCap.getValue().getId(), groupCap.getValue().getVersionid());
        ArgumentCaptor<FormField> fieldCap = ArgumentCaptor.forClass(FormField.class);
        verify(formFieldDao).insert(fieldCap.capture());
        assertEquals(versionCap.getValue().getId(), fieldCap.getValue().getVersionid());
        assertEquals(groupCap.getValue().getId(), fieldCap.getValue().getGroupid());
        assertEquals("f001", fieldCap.getValue().getFieldkey());
        //草稿命中后不再查发布
        verify(formVersionDao, never()).findByDefineidAndState("src", "1");
    }

    @Test
    void copyFallsBackToPublishedWhenNoDraft() {
        when(formVersionDao.findByDefineidAndState("src", "0")).thenReturn(List.of());
        when(formVersionDao.findByDefineidAndState("src", "1")).thenReturn(List.of(version("svP", null)));
        stubSourceTree("svP");

        service.copyTreeToDefine("src", "tgt");

        ArgumentCaptor<FormVersion> versionCap = ArgumentCaptor.forClass(FormVersion.class);
        verify(formVersionDao).insert(versionCap.capture());
        assertEquals("tgt", versionCap.getValue().getDefineid());
        verify(formGroupDao).insert(any(FormGroup.class));
    }

    @Test
    void copyDoesNothingWhenSourceHasNoVersion() {
        when(formVersionDao.findByDefineidAndState("src", "0")).thenReturn(List.of());
        when(formVersionDao.findByDefineidAndState("src", "1")).thenReturn(List.of());

        service.copyTreeToDefine("src", "tgt");

        verify(formVersionDao, never()).insert(any());
        verify(formGroupDao, never()).insert(any());
        verify(formFieldDao, never()).insert(any());
    }
}
