package org.farm2.auth.service.impl;

import org.farm2.auth.dao.DicEntityDao;
import org.farm2.auth.dao.DicTypeDao;
import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 数据字典标识唯一校验：
 * 字典实体 KEYID 全局唯一；字典项 KEYID 同一 ENTITYID 下唯一。
 */
@ExtendWith(MockitoExtension.class)
class DicKeyUniqueTest {

    @Mock private DicEntityDao dicEntityDao;
    @Mock private DicTypeDao dicTypeDao;

    @InjectMocks private DicEntityServiceImpl dicEntityService;
    @InjectMocks private DicTypeServiceImpl dicTypeService;

    @BeforeEach
    void setUp() {
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("u1");
        FarmUserContextLoader.put(user);
    }

    @AfterEach
    void clear() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    // ---------------- 字典实体：KEYID 全局唯一 ----------------

    @Test
    void entityDuplicateKeyRejected() {
        when(dicEntityDao.isExist(any(), eq("KEYID"), eq("HR_CONTRACT_TYPE"))).thenReturn(true);
        DicEntity e = new DicEntity();
        e.setKeyid("HR_CONTRACT_TYPE");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> dicEntityService.insertDicEntityEntity(e));
        assertTrue(ex.getMessage().contains("已存在"));
        verify(dicEntityDao, never()).insert(any());
    }

    @Test
    void entityBlankKeyRejected() {
        DicEntity e = new DicEntity();
        e.setKeyid("   ");
        assertThrows(RuntimeException.class, () -> dicEntityService.insertDicEntityEntity(e));
        verify(dicEntityDao, never()).insert(any());
    }

    @Test
    void entityKeyTrimmedBeforeCheck() {
        //带空格提交：trim 成 HR_X 后查重命中（若未 trim，查的是" HR_X "不会命中桩）
        when(dicEntityDao.isExist(any(), eq("KEYID"), eq("HR_X"))).thenReturn(true);
        DicEntity e = new DicEntity();
        e.setKeyid(" HR_X ");
        assertThrows(RuntimeException.class, () -> dicEntityService.insertDicEntityEntity(e));
    }

    @Test
    void entityUniqueKeyInserted() {
        when(dicEntityDao.isExist(any(), eq("KEYID"), eq("HR_X"))).thenReturn(false);
        DicEntity e = new DicEntity();
        e.setName("合同类型");
        e.setKeyid("HR_X");
        assertDoesNotThrow(() -> dicEntityService.insertDicEntityEntity(e));
        verify(dicEntityDao).insert(any());
    }

    // ---------------- 字典项：同 ENTITYID 下 KEYID 唯一 ----------------

    @Test
    void dicTypeDuplicateKeyInSameEntityRejected() {
        when(dicTypeDao.countData(any())).thenReturn(1);
        DicType t = new DicType();
        t.setEntityid("ent1");
        t.setKeyid("TYPE_01");
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> dicTypeService.insertDicTypeEntity(t));
        assertTrue(ex.getMessage().contains("同一字典下已存在"));
        verify(dicTypeDao, never()).insert(any());
    }

    @Test
    void dicTypeBlankKeyRejected() {
        DicType t = new DicType();
        t.setEntityid("ent1");
        t.setKeyid(" ");
        assertThrows(RuntimeException.class, () -> dicTypeService.insertDicTypeEntity(t));
        verify(dicTypeDao, never()).insert(any());
    }

    @Test
    void dicTypeWithoutEntityRejected() {
        DicType t = new DicType();
        t.setKeyid("TYPE_01");
        assertThrows(RuntimeException.class, () -> dicTypeService.insertDicTypeEntity(t));
        verify(dicTypeDao, never()).insert(any());
    }

    @Test
    void dicTypeEditDuplicateRejected() {
        //编辑：归属实体以库中旧记录为准，同实体下撞别的项即拦
        DicType old = new DicType();
        old.setId("t1");
        old.setEntityid("ent1");
        when(dicTypeDao.findById("t1")).thenReturn(old);
        when(dicTypeDao.countData(any())).thenReturn(1);
        DicType t = new DicType();
        t.setId("t1");
        t.setEntityid("ent_changed");//前端即便篡改归属，查重仍按库中 ent1
        t.setKeyid("TYPE_02");
        assertThrows(RuntimeException.class, () -> dicTypeService.editDicTypeEntity(t));
        verify(dicTypeDao, never()).update(any());
    }
}
