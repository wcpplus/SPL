package org.farm2.perf.service;

import org.farm2.perf.dao.PerfTalignDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTtagDao;
import org.farm2.perf.domain.PerfTarget;
import org.farm2.perf.domain.PerfTtag;
import org.farm2.perf.service.impl.PerfTargetServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PerfTargetServiceImpl 规则分支测试（Mockito，无需 DB）：
 * 层级×绑定联动、枚举/日期/标签归一、版本+audit 触发与不触发、STATE 留痕、
 * 删除保护三分支、move 防移入自身子孙、事件受影响面为空跳过。
 *
 * @author farm2-perf
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTargetServiceImplTest {

    @Mock
    private PerfTargetDao perfTargetDao;
    @Mock
    private PerfTtagDao perfTtagDao;
    @Mock
    private PerfTalignDao perfTalignDao;
    @Mock
    private PerfAuditServiceInter perfAuditService;

    @InjectMocks
    private PerfTargetServiceImpl service;

    private PerfTarget target(String id, String level) {
        PerfTarget t = new PerfTarget();
        t.setId(id);
        t.setName("目标" + id);
        t.setTgtlevel(level);
        t.setOrgid("NONE");
        t.setPostid("NONE");
        t.setOwnerkey("NONE");
        t.setCycletype("2");
        t.setVisrange("2");
        t.setState("1");
        t.setVersion(1);
        t.setParentid("NONE");
        t.setTreecode(id);
        t.setSortcode(1);
        return t;
    }

    @BeforeEach
    void stubTtags() {
        when(perfTtagDao.findAll()).thenReturn(new ArrayList<>());
    }

    //---------------- 层级×绑定联动 ----------------
    @Test
    void insertRejectsInvalidLevel() {
        PerfTarget entity = target(null, "9");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
        verify(perfTargetDao, never()).insert(any());
    }

    @Test
    void insertRejectsDeptLevelWithoutOrg() {
        PerfTarget entity = target(null, "2");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
        verify(perfTargetDao, never()).insert(any());
    }

    @Test
    void insertRejectsPostLevelWithoutPost() {
        PerfTarget entity = target(null, "3");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
    }

    @Test
    void insertRejectsPersonLevelWithoutOwner() {
        PerfTarget entity = target(null, "4");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
    }

    @Test
    void insertRejectsBadDate() {
        PerfTarget entity = target(null, "1");
        entity.setBegindate("2026-01-01");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
    }

    @Test
    void insertRejectsBeginAfterEnd() {
        PerfTarget entity = target(null, "1");
        entity.setBegindate("20261231");
        entity.setEnddate("20260101");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
    }

    @Test
    void insertRejectsUnknownTag() {
        when(perfTtagDao.findAll()).thenReturn(new ArrayList<>(List.of(ttag("k1", 1))));
        PerfTarget entity = target(null, "1");
        entity.setTags("k1,ghost");
        assertThrows(RuntimeException.class, () -> service.insertPerfTargetEntity(entity));
        verify(perfTargetDao, never()).insert(any());
    }

    private PerfTtag ttag(String key, int sort) {
        PerfTtag t = new PerfTtag();
        t.setId("id_" + key);
        t.setTagkey(key);
        t.setName(key);
        t.setState("1");
        t.setSortcode(sort);
        return t;
    }

    //---------------- 编辑：版本与留痕 ----------------
    @Test
    void editWithoutBusinessChangeSkipsVersionAndAudit() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        PerfTarget entity = target("id1", "1");
        entity.setNote("只改备注");
        service.editPerfTargetEntity(entity, null);
        assertEquals(1, db.getVersion());
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void editBusinessChangeRequiresReason() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        PerfTarget entity = target("id1", "1");
        entity.setName("新名称");
        assertThrows(RuntimeException.class, () -> service.editPerfTargetEntity(entity, null));
        verify(perfAuditService, never()).append(anyString(), anyString(), anyString(), any(), any(), any());
    }

    @Test
    void editBusinessChangeBumpsVersionAndAudits() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findSubNodes("id1")).thenReturn(new ArrayList<>());
        when(perfTargetDao.findIndicatorsByTarget("id1")).thenReturn(new ArrayList<>());
        PerfTarget entity = target("id1", "1");
        entity.setName("新名称");
        service.editPerfTargetEntity(entity, "战略调整");
        assertEquals(2, db.getVersion());
        assertEquals("新名称", db.getName());
        verify(perfAuditService).append(eq("TARGET"), eq("id1"), eq("EDIT"),
                eq(Map.of("NAME", "目标id1")), eq(Map.of("NAME", "新名称")), eq("战略调整"));
    }

    @Test
    void editLevelChangeResetsBindings() {
        PerfTarget db = target("id1", "2");
        db.setOrgid("org1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findSubNodes("id1")).thenReturn(new ArrayList<>());
        when(perfTargetDao.findIndicatorsByTarget("id1")).thenReturn(new ArrayList<>());
        PerfTarget entity = target("id1", "4");
        entity.setOwnerkey("zhangsan");
        service.editPerfTargetEntity(entity, "层级调整");
        //层级归一：机构绑定被重置 NONE
        assertEquals("NONE", db.getOrgid());
        assertEquals("zhangsan", db.getOwnerkey());
        assertEquals(2, db.getVersion());
    }

    @Test
    void editStateChangeAuditsWithoutVersion() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        PerfTarget entity = target("id1", "1");
        entity.setState("0");
        service.editPerfTargetEntity(entity, null);
        assertEquals(1, db.getVersion());
        verify(perfAuditService).append(eq("TARGET"), eq("id1"), eq("DISABLE"),
                eq(Map.of("STATE", "1")), eq(Map.of("STATE", "0")), isNull());
    }

    @Test
    void editTagsNormalizedByTagSortcode() {
        when(perfTtagDao.findAll()).thenReturn(new ArrayList<>(List.of(ttag("k1", 1), ttag("k2", 2))));
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findSubNodes("id1")).thenReturn(new ArrayList<>());
        when(perfTargetDao.findIndicatorsByTarget("id1")).thenReturn(new ArrayList<>());
        PerfTarget entity = target("id1", "1");
        entity.setTags("k2,k1");
        service.editPerfTargetEntity(entity, "打标");
        assertEquals("k1,k2", db.getTags());
    }

    @Test
    void editSubstantiveChangeWithAffectedFaceEmitsQuietly() {
        //有子孙目标时走事件发射路径（无事务直发队列，参数规格与注册表对齐验证）
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findSubNodes("id1")).thenReturn(new ArrayList<>(List.of(target("sub1", "2"))));
        when(perfTargetDao.findIndicatorsByTarget("id1")).thenReturn(new ArrayList<>());
        PerfTarget entity = target("id1", "1");
        entity.setName("改名触发事件");
        service.editPerfTargetEntity(entity, "事件验证");
        assertEquals(2, db.getVersion());
    }

    //---------------- 删除保护 ----------------
    @Test
    void deleteRejectsWhenChildrenExist() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findByParentId("id1")).thenReturn(List.of(target("sub1", "2")));
        assertThrows(RuntimeException.class, () -> service.delPerfTarget("id1"));
        verify(perfTargetDao, never()).deleteById(anyString());
    }

    @Test
    void deleteRejectsWhenIndicatorBound() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findByParentId("id1")).thenReturn(new ArrayList<>());
        when(perfTargetDao.countIndicatorRefs("id1")).thenReturn(2);
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.delPerfTarget("id1"));
        assertEquals("目标已被 2 个指标绑定，请先解除绑定后再删除:目标id1", ex.getMessage());
        verify(perfTargetDao, never()).deleteById(anyString());
    }

    @Test
    void deleteCascadesAlignsAndAudits() {
        PerfTarget db = target("id1", "1");
        when(perfTargetDao.findById("id1")).thenReturn(db);
        when(perfTargetDao.findByParentId("id1")).thenReturn(new ArrayList<>());
        when(perfTargetDao.countIndicatorRefs("id1")).thenReturn(0);
        when(perfTargetDao.countAlignsByTarget("id1")).thenReturn(3);
        when(perfTargetDao.deleteAlignsByTarget("id1")).thenReturn(3);
        service.delPerfTarget("id1");
        verify(perfTargetDao).deleteAlignsByTarget("id1");
        verify(perfAuditService).append(eq("TARGET"), eq("id1"), eq("ALIGN_DEL"),
                eq(Map.of("aligns", 3)), isNull(), eq("目标删除级联清理对齐关系"));
        verify(perfAuditService).append(eq("TARGET"), eq("id1"), eq("DELETE"), any(), isNull(), isNull());
        verify(perfTargetDao).deleteById("id1");
    }

    //---------------- 树操作 ----------------
    @Test
    void moveRejectsIntoOwnDescendant() {
        PerfTarget node = target("AAA", "1");
        PerfTarget target = target("BBB", "1");
        target.setTreecode("AAABBB");
        when(perfTargetDao.findById("AAA")).thenReturn(node);
        when(perfTargetDao.findById("BBB")).thenReturn(target);
        assertThrows(RuntimeException.class, () -> service.moveTreeNode(List.of("AAA"), "BBB"));
    }
}
