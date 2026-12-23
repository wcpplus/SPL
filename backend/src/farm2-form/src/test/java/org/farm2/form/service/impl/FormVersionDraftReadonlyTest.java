package org.farm2.form.service.impl;

import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.form.dao.FormDefineDao;
import org.farm2.form.dao.FormFieldDao;
import org.farm2.form.dao.FormGroupDao;
import org.farm2.form.dao.FormVersionDao;
import org.farm2.form.domain.FormField;
import org.farm2.form.domain.FormGroup;
import org.farm2.form.domain.FormVersion;
import org.farm2.form.dto.FormTreeDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FormVersionServiceImpl.getDraftReadonly：预览场景只读取树（复制分组浏览源表单）。
 * 底本=草稿优先/无草稿取当前发布；任何分支都不建行（对照 getDraft 无草稿会复制建行）。
 *
 * @author SPL
 */
@ExtendWith(MockitoExtension.class)
class FormVersionDraftReadonlyTest {

    @Mock private FormVersionDao formVersionDao;
    @Mock private FormGroupDao formGroupDao;
    @Mock private FormFieldDao formFieldDao;
    @Mock private FormDefineDao formDefineDao;
    @Mock private DicEntityServiceInter dicEntityServiceImpl;
    @InjectMocks private FormVersionServiceImpl service;

    private FormVersion version(String id) {
        FormVersion v = new FormVersion();
        v.setId(id);
        return v;
    }

    private void stubTree(String versionid) {
        FormGroup group = new FormGroup();
        group.setId("g1");
        group.setName("基本信息");
        FormField field = new FormField();
        field.setId("f1");
        field.setGroupid("g1");
        field.setFieldkey("f001");
        field.setName("姓名");
        when(formGroupDao.findByVersionid(versionid)).thenReturn(List.of(group));
        when(formFieldDao.findByVersionid(versionid)).thenReturn(List.of(field));
    }

    @Test
    void readonlyPrefersDraftWithoutInsert() {
        when(formVersionDao.findByDefineidAndState("d1", "0")).thenReturn(List.of(version("vD")));
        stubTree("vD");

        FormTreeDto tree = service.getDraftReadonly("d1");

        assertEquals("vD", tree.getId());
        assertEquals(1, tree.getGroups().size());
        //草稿命中后不再查发布；全程不建行
        verify(formVersionDao, never()).findByDefineidAndState("d1", "1");
        verify(formVersionDao, never()).insert(any());
        verify(formGroupDao, never()).insert(any());
        verify(formFieldDao, never()).insert(any());
    }

    @Test
    void readonlyFallsBackToPublishedWithoutInsert() {
        when(formVersionDao.findByDefineidAndState("d1", "0")).thenReturn(List.of());
        when(formVersionDao.findByDefineidAndState("d1", "1")).thenReturn(List.of(version("vP")));
        stubTree("vP");

        FormTreeDto tree = service.getDraftReadonly("d1");

        //直接返回发布树，不像 getDraft 那样复制出草稿行
        assertEquals("vP", tree.getId());
        assertEquals(1, tree.getGroups().size());
        verify(formVersionDao, never()).insert(any());
        verify(formGroupDao, never()).insert(any());
        verify(formFieldDao, never()).insert(any());
    }

    @Test
    void readonlyReturnsEmptyTreeWhenNoVersion() {
        when(formVersionDao.findByDefineidAndState("d1", "0")).thenReturn(List.of());
        when(formVersionDao.findByDefineidAndState("d1", "1")).thenReturn(List.of());

        FormTreeDto tree = service.getDraftReadonly("d1");

        assertTrue(tree.getGroups().isEmpty());
        verify(formVersionDao, never()).insert(any());
    }
}
