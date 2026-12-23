package org.farm2.perf.treview.service.impl;

import org.farm2.auth.domain.DicEntity;
import org.farm2.auth.domain.DicType;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.perf.treview.constant.PerfTreviewConstants;
import org.farm2.perf.treview.dao.PerfTreviewAuditDao;
import org.farm2.perf.treview.dao.PerfTreviewMemberDao;
import org.farm2.perf.treview.dao.PerfTreviewTagDao;
import org.farm2.perf.treview.domain.PerfTreview;
import org.farm2.perf.treview.domain.PerfTreviewAudit;
import org.farm2.perf.treview.domain.PerfTreviewMember;
import org.farm2.perf.treview.domain.PerfTreviewTag;
import org.farm2.perf.treview.dto.TreviewTagOptionView;
import org.farm2.perf.treview.dto.TreviewTagSaveDto;
import org.farm2.tools.db.DataQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PerfTreviewTagServiceImplTest {

    @Mock private PerfTreviewAccessService accessService;
    @Mock private PerfTreviewMemberDao memberDao;
    @Mock private PerfTreviewTagDao tagDao;
    @Mock private PerfTreviewAuditDao auditDao;
    @Mock private DicEntityServiceInter dicEntityService;
    @Mock private DicTypeServiceInter dicTypeService;

    private PerfTreviewTagServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new PerfTreviewTagServiceImpl();
        ReflectionTestUtils.setField(service, "accessService", accessService);
        ReflectionTestUtils.setField(service, "memberDao", memberDao);
        ReflectionTestUtils.setField(service, "tagDao", tagDao);
        ReflectionTestUtils.setField(service, "auditDao", auditDao);
        ReflectionTestUtils.setField(service, "dicEntityService", dicEntityService);
        ReflectionTestUtils.setField(service, "dicTypeService", dicTypeService);
        FarmUserContext user = new FarmUserContext();
        user.setLoginname("tester");
        user.setName("测试人");
        user.setType("1");
        FarmUserContextLoader.put(user);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void nullTagKeys_rejectedInsteadOfClearingAllTags() {
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(dto(null), "tester"));

        assertEquals("标签集合不能为空，全部撤销请传空数组", error.getMessage());
        verify(accessService, never()).requireReadable(anyString());
        verify(tagDao, never()).softRemove(anyString(), anyString(), anyString());
    }

    @Test
    void options_readsAllEnabledItemsWithoutHundredRowLimit() {
        DicEntity entity = new DicEntity();
        entity.setId("dict-entity");
        entity.setState("1");
        when(dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT)).thenReturn(entity);
        DicType item = new DicType();
        item.setKeyid("CORE_TALENT");
        item.setName("核心人才");
        item.setState("1");
        item.setSortcode(1);
        when(dicTypeService.getDicTypes(any())).thenReturn(List.of(item));

        List<TreviewTagOptionView> options = service.options();

        assertEquals(1, options.size());
        assertEquals("CORE_TALENT", options.get(0).getKeyid());
        ArgumentCaptor<DataQuery> query = ArgumentCaptor.forClass(DataQuery.class);
        verify(dicTypeService).getDicTypes(query.capture());
        assertEquals(-1, query.getValue().getPageSize());
        assertEquals("1", query.getValue().getRuleValue("STATE"));
    }

    @Test
    void options_rejectsDisabledParentDictionary() {
        DicEntity entity = new DicEntity();
        entity.setState("0");
        when(dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT)).thenReturn(entity);

        RuntimeException error = assertThrows(RuntimeException.class, () -> service.options());

        assertEquals("人才标签字典不存在或已停用", error.getMessage());
        verify(dicTypeService, never()).getDicTypes(any());
    }

    @Test
    void finalizedProject_rejectsTagWriteBeforeMemberOrDictionaryAccess() {
        when(accessService.requireReadable("t1")).thenReturn(project("2"));

        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.save(dto(List.of("CORE_TALENT")), "tester"));

        assertEquals("只有盘点中的项目可以编辑人才标签", error.getMessage());
        verify(memberDao, never()).findByBiz(anyString(), anyString());
        verify(dicEntityService, never()).getDicEntityByKeyId(anyString());
    }

    @Test
    void save_removesAddsAndReactivates_withServerDictionaryNameAndAudits() {
        when(accessService.requireReadable("t1")).thenReturn(project("1"));
        when(memberDao.findByBiz("t1", "u1")).thenReturn(member());
        PerfTreviewTag core = tag("old-core", "CORE_TALENT", "核心人才", "1");
        PerfTreviewTag needs = tag("old-needs", "NEEDS_IMPROVEMENT", "待改进", "0");
        when(tagDao.listByMember("t1", "u1")).thenReturn(List.of(core, needs));
        DicEntity entity = new DicEntity();
        entity.setId("dict-entity");
        entity.setState("1");
        when(dicEntityService.getDicEntityByKeyId(PerfTreviewConstants.TALENT_TAG_DICT)).thenReturn(entity);
        when(dicTypeService.getDicTypes(any())).thenAnswer(invocation -> {
            DicType item = new DicType();
            item.setName("服务端标签名");
            return List.of(item);
        });
        when(tagDao.listActiveByTreview("t1")).thenReturn(List.of());

        service.save(dto(List.of("MANAGEMENT_SUCCESSOR", "NEEDS_IMPROVEMENT")), "tester");

        verify(tagDao).softRemove(eq("old-core"), anyString(), eq("tester"));
        verify(tagDao).reactivate(eq("old-needs"), eq("服务端标签名"), anyString(), eq("tester"));
        ArgumentCaptor<PerfTreviewTag> inserted = ArgumentCaptor.forClass(PerfTreviewTag.class);
        verify(tagDao).insert(inserted.capture());
        assertEquals("MANAGEMENT_SUCCESSOR", inserted.getValue().getTagkey());
        assertEquals("服务端标签名", inserted.getValue().getTagnamesnap());
        verify(auditDao, times(3)).insert(any(PerfTreviewAudit.class));
    }

    @Test
    void unchangedHistoricalDisabledTag_isPreservedWithoutDictionaryRevalidation() {
        when(accessService.requireReadable("t1")).thenReturn(project("1"));
        when(memberDao.findByBiz("t1", "u1")).thenReturn(member());
        when(tagDao.listByMember("t1", "u1")).thenReturn(List.of(tag("old", "CUSTOM_OLD", "历史标签", "1")));

        service.save(dto(List.of("CUSTOM_OLD")), "tester");

        verify(dicEntityService, never()).getDicEntityByKeyId(anyString());
        verify(tagDao, never()).softRemove(anyString(), anyString(), anyString());
        verify(tagDao, never()).reactivate(anyString(), anyString(), anyString(), anyString());
        verify(tagDao, never()).insert(any());
        verify(auditDao, never()).insert(any());
    }

    @Test
    void removedMember_cannotBeTagged() {
        when(accessService.requireReadable("t1")).thenReturn(project("1"));
        PerfTreviewMember removed = member();
        removed.setState("0");
        when(memberDao.findByBiz("t1", "u1")).thenReturn(removed);

        assertThrows(RuntimeException.class, () -> service.save(dto(List.of()), "tester"));
        verify(tagDao, never()).listByMember(anyString(), anyString());
    }

    private static TreviewTagSaveDto dto(List<String> keys) {
        TreviewTagSaveDto dto = new TreviewTagSaveDto();
        dto.setTreviewId("t1");
        dto.setMemberKey("u1");
        dto.setTagKeys(keys);
        return dto;
    }

    private static PerfTreview project(String state) {
        PerfTreview project = new PerfTreview();
        project.setId("t1");
        project.setState("1");
        project.setTstate(state);
        return project;
    }

    private static PerfTreviewMember member() {
        PerfTreviewMember member = new PerfTreviewMember();
        member.setTreviewid("t1");
        member.setMemberkey("u1");
        member.setState("1");
        return member;
    }

    private static PerfTreviewTag tag(String id, String key, String name, String state) {
        PerfTreviewTag tag = new PerfTreviewTag();
        tag.setId(id);
        tag.setTreviewid("t1");
        tag.setMemberkey("u1");
        tag.setTagkey(key);
        tag.setTagnamesnap(name);
        tag.setState(state);
        return tag;
    }
}
