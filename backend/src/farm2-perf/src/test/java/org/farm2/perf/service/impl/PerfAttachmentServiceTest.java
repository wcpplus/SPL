package org.farm2.perf.service.impl;

import org.farm2.files.dao.ResourceFileRegisteDao;
import org.farm2.files.domain.ResourceFile;
import org.farm2.files.domain.ResourceFileRegiste;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.files.utils.Farm2RegisteTypeEnum;
import org.farm2.tools.db.DataResult;
import org.farm2.perf.domain.PerfScore;
import org.farm2.perf.domain.PerfSharedScore;
import org.farm2.perf.dto.etask.AttachmentView;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * F3-3 评分附件服务单测：附件值槽识别、submit/cancel 平衡矩阵、上传白名单双闸。
 * files 服务全 mock，本类只锁 perf 侧编排与容错。
 */
@ExtendWith(MockitoExtension.class)
class PerfAttachmentServiceTest {

    @Mock
    private ResourceFileServiceInter resourceFileService;
    @Mock
    private ResourceFileRegisteDao resourceFileRegisteDao;

    private PerfAttachmentService service;

    @BeforeEach
    void setUp() {
        service = new PerfAttachmentService(resourceFileService, resourceFileRegisteDao);
    }

    /*--------------------------------- collectFileValueKeys ---------------------------------*/

    @Test
    void collect_nullScheme_returnsEmpty() {
        assertTrue(service.collectFileValueKeys(null).isEmpty());
    }

    @Test
    void collect_mixedValueTypes_onlyType7Collected() {
        Scheme scheme = new Scheme();
        scheme.setGitems(List.of(
                gitemWithValues(List.of(valueDef("fk1", "7"), valueDef("num1", "3"))),
                gitemWithValues(List.of(valueDef("fk2", "7"), valueDef("opt1", "11")))));

        Set<String> keys = service.collectFileValueKeys(scheme);

        assertEquals(Set.of("fk1", "fk2"), keys);
    }

    @Test
    void collect_nullGitemsOrValues_safe() {
        Scheme empty = new Scheme();
        assertTrue(service.collectFileValueKeys(empty).isEmpty());
        Scheme.Gitem noValues = new Scheme.Gitem();
        empty.setGitems(List.of(noValues));
        assertTrue(service.collectFileValueKeys(empty).isEmpty());
    }

    /*--------------------------------- 平衡矩阵 ---------------------------------*/

    @Test
    void submit_rowsWithFileIds_callsSubmitPerIdWithRowAppid() {
        PerfScore row1 = score("row-1", "{\"fk1\":[\"fa\",\"fb\"]}");
        PerfScore row2 = score("row-2", "{\"fk1\":[\"fc\"]}");

        service.submitByRows(List.of(row1, row2), Set.of("fk1"));

        verify(resourceFileService).submit("fa", Farm2RegisteTypeEnum.PERF_SCORE, "row-1");
        verify(resourceFileService).submit("fb", Farm2RegisteTypeEnum.PERF_SCORE, "row-1");
        verify(resourceFileService).submit("fc", Farm2RegisteTypeEnum.PERF_SCORE, "row-2");
    }

    @Test
    void cancel_rowsWithFileIds_callsCancelPerId() {
        PerfScore row = score("row-9", "{\"fk1\":[\"fa\"]}");

        service.cancelByRows(List.of(row), Set.of("fk1"));

        verify(resourceFileService).cancel("fa", Farm2RegisteTypeEnum.PERF_SCORE, "row-9");
    }

    @Test
    void balance_emptyInputs_zeroInteraction() {
        PerfScore row = score("row-1", "{\"fk1\":[\"fa\"]}");
        service.submitByRows(null, Set.of("fk1"));
        service.submitByRows(List.of(), Set.of("fk1"));
        service.submitByRows(List.of(row), Set.of());
        service.submitByRows(List.of(row), null);
        service.cancelByRows(null, Set.of("fk1"));

        verifyNoInteractions(resourceFileService);
    }

    @Test
    void balance_nonArrayValue_warnAndSkip() {
        //契约要求数组形态；畸形字符串值不触达 files（保存口 fail-closed 校验保证合法链路不出现）
        PerfScore row = score("row-1", "{\"fk1\":\"not-an-array\"}");

        service.submitByRows(List.of(row), Set.of("fk1"));

        verifyNoInteractions(resourceFileService);
    }

    @Test
    void balance_badJson_treatedEmpty() {
        PerfScore row = score("row-1", "{broken json");

        service.cancelByRows(List.of(row), Set.of("fk1"));

        verifyNoInteractions(resourceFileService);
    }

    @Test
    void balance_ignoresNonFileKeys() {
        //同票行里其他值槽即使是数组形态，不在附件键集合内就不触达
        PerfScore row = score("row-1", "{\"num1\":[1,2],\"fk1\":[\"fa\"]}");

        service.submitByRows(List.of(row), Set.of("fk1"));

        verify(resourceFileService).submit("fa", Farm2RegisteTypeEnum.PERF_SCORE, "row-1");
        verify(resourceFileService, never()).submit(eq("1"), any(), any());
    }

    @Test
    void balance_arrayWithBlankElements_filtered() {
        PerfScore row = score("row-1", "{\"fk1\":[\"fa\",\"\",null,\"fb\"]}");

        service.submitByRows(List.of(row), Set.of("fk1"));

        verify(resourceFileService).submit("fa", Farm2RegisteTypeEnum.PERF_SCORE, "row-1");
        verify(resourceFileService).submit("fb", Farm2RegisteTypeEnum.PERF_SCORE, "row-1");
        verify(resourceFileService, org.mockito.Mockito.times(2)).submit(any(), any(), any());
    }

    /*--------------------------------- 上传 ---------------------------------*/

    @Test
    void upload_emptyFile_rejected() {
        MultipartFile empty = org.mockito.Mockito.mock(MultipartFile.class);
        when(empty.isEmpty()).thenReturn(true);

        assertThrows(RuntimeException.class, () -> service.upload(empty, null));
        verify(resourceFileService, never()).saveFile(any(String.class), any(MultipartFile.class));
    }

    @Test
    void upload_globalValidationFailure_propagates() {
        MultipartFile file = new MockMultipartFile("file", "x.exe", "application/octet-stream",
                new byte[]{1});
        doThrow(new RuntimeException("全局白名单拒绝"))
                .when(resourceFileService).validateFileByUpload(file, true);

        assertThrows(RuntimeException.class, () -> service.upload(file, null));
        verify(resourceFileService, never()).saveFile(any(String.class), any(MultipartFile.class));
    }

    @Test
    void upload_indicatorWhitelistReject() {
        MultipartFile file = new MockMultipartFile("file", "x.exe", "application/octet-stream",
                new byte[]{1});
        when(resourceFileService.getExname("x.exe")).thenReturn("exe");

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.upload(file, "pdf, doc"));
        assertTrue(ex.getMessage().contains("不在本指标允许范围"));
        verify(resourceFileService, never()).saveFile(any(String.class), any(MultipartFile.class));
    }

    @Test
    void upload_whitelistPass_returnsView() {
        MultipartFile file = new MockMultipartFile("file", "报告.pdf", "application/pdf",
                new byte[]{1, 2, 3});
        when(resourceFileService.getExname("报告.pdf")).thenReturn("pdf");
        ResourceFile saved = new ResourceFile();
        saved.setId("fid-1");
        saved.setTitle("报告.pdf");
        saved.setFilename("报告.pdf");
        saved.setExname("pdf");
        saved.setFilesize(3L);
        when(resourceFileService.saveFile("报告.pdf", file)).thenReturn(saved);

        AttachmentView view = service.upload(file, "pdf,doc");

        assertEquals("fid-1", view.getId());
        assertEquals("报告.pdf", view.getTitle());
        assertEquals("pdf", view.getExname());
        assertEquals(3L, view.getFilesize());
        //全局校验先于指标白名单
        verify(resourceFileService).validateFileByUpload(file, true);
    }

    @Test
    void upload_blankWhitelist_skipsIndicatorCheck() {
        MultipartFile file = new MockMultipartFile("file", "anything.bin", "application/octet-stream",
                new byte[]{1});
        ResourceFile saved = new ResourceFile();
        saved.setId("fid-2");
        when(resourceFileService.saveFile(any(String.class), any(MultipartFile.class))).thenReturn(saved);

        AttachmentView view = service.upload(file, "  ");

        assertEquals("fid-2", view.getId());
        //白名单为空时不查后缀
        verify(resourceFileService, never()).getExname(any());
        verify(resourceFileService).validateFileByUpload(any(), anyBoolean());
    }

    /*--------------------------------- D-55 保存口校验 ---------------------------------*/

    @Test
    void validate_nonCollection_throws() {
        assertThrows(RuntimeException.class, () -> service.validateFileValue("not-a-list", null));
        verifyNoInteractions(resourceFileService);
    }

    @Test
    void validate_emptyCollection_passesWithoutServiceCall() {
        service.validateFileValue(List.of(), "pdf,doc");
        verifyNoInteractions(resourceFileService);
    }

    @Test
    void validate_blankElement_throws() {
        assertThrows(RuntimeException.class,
                () -> service.validateFileValue(List.of("ok", "  "), null));
    }

    @Test
    void validate_missingFile_throws() {
        when(resourceFileService.getResourceFileById("gone", false)).thenReturn(null);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.validateFileValue(List.of("gone"), null));
        assertTrue(ex.getMessage().contains("附件不存在或已删除"));
    }

    @Test
    void validate_logicalDeletedFile_throws() {
        ResourceFile deleted = new ResourceFile();
        deleted.setId("del");
        deleted.setState("9");
        when(resourceFileService.getResourceFileById("del", false)).thenReturn(deleted);
        assertThrows(RuntimeException.class,
                () -> service.validateFileValue(List.of("del"), null));
    }

    @Test
    void validate_bypassesCache_ghostFileCleanedFromDbRejected() {
        //定时清理物理删行但不驱逐缓存的缝隙：强制 isByCache=false 读库真值，库里没有即拒，
        //哪怕缓存里还残留旧对象也不影响保存口判定
        when(resourceFileService.getResourceFileById("ghost", false)).thenReturn(null);
        assertThrows(RuntimeException.class,
                () -> service.validateFileValue(List.of("ghost"), null));
        verify(resourceFileService).getResourceFileById("ghost", false);
        verify(resourceFileService, never()).getResourceFileById(anyString(), eq(true));
    }

    @Test
    void validate_whitelistReject_throws() {
        ResourceFile exe = resourceFile("exe-id", "exe", "1");
        when(resourceFileService.getResourceFileById("exe-id", false)).thenReturn(exe);
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.validateFileValue(List.of("exe-id"), "pdf,doc"));
        assertTrue(ex.getMessage().contains("不在本指标允许范围"));
    }

    @Test
    void validate_tempState0WithWhitelist_passes() {
        //STATE=0 临时态合法（本保存事务随后即注册）；后缀命中白名单
        ResourceFile pdf = resourceFile("pdf-id", "pdf", "0");
        when(resourceFileService.getResourceFileById("pdf-id", false)).thenReturn(pdf);
        service.validateFileValue(List.of("pdf-id"), "pdf,doc");
        verify(resourceFileService).getResourceFileById("pdf-id", false);
    }

    /*--------------------------------- D-56 取票回显 ---------------------------------*/

    @Test
    @SuppressWarnings("unchecked")
    void resolveRowMetas_happyPath_groupsByValueKeyAndKeepsOrder() {
        PerfScore row = score("row-1", "{\"fk1\":[\"fa\",\"fb\"],\"num1\":[1]}");
        ResourceFileRegiste r1 = registe("row-1", "fa");
        ResourceFileRegiste r2 = registe("row-1", "fb");
        stubRegisteQuery(List.of(r1, r2));
        when(resourceFileService.getResourceFileById("fa", false)).thenReturn(resourceFile("fa", "pdf", "1"));
        when(resourceFileService.getResourceFileById("fb", false)).thenReturn(resourceFile("fb", "doc", "1"));

        Map<String, Map<String, List<AttachmentView>>> out =
                service.resolveRowMetas(List.of(row), Set.of("fk1"));

        List<AttachmentView> metas = out.get("row-1").get("fk1");
        assertEquals(2, metas.size());
        assertEquals("fa", metas.get(0).getId());
        assertEquals("fb", metas.get(1).getId());
        //非附件值槽不出键
        assertTrue(!out.get("row-1").containsKey("num1"));
    }

    @Test
    void resolveRowMetas_unregisteredAndNonPersistentFiles_filtered() {
        //fb/fc 无注册行（含 STATE=0 临时态）：只有持久注册的 fa 回显；未注册 ID 不触发文件查询
        PerfScore row = score("row-1", "{\"fk1\":[\"fa\",\"fb\",\"fc\"]}");
        stubRegisteQuery(List.of(registe("row-1", "fa")));
        when(resourceFileService.getResourceFileById("fa", false)).thenReturn(resourceFile("fa", "pdf", "1"));

        Map<String, Map<String, List<AttachmentView>>> out =
                service.resolveRowMetas(List.of(row), Set.of("fk1"));

        List<AttachmentView> metas = out.get("row-1").get("fk1");
        assertEquals(1, metas.size());
        assertEquals("fa", metas.get(0).getId());
    }

    @Test
    void resolveRowMetas_emptyInputs_returnsEmptyAndNoQuery() {
        assertTrue(service.resolveRowMetas(List.of(), Set.of("fk1")).isEmpty());
        assertTrue(service.resolveRowMetas(null, Set.of("fk1")).isEmpty());
        assertTrue(service.resolveRowMetas(List.of(score("r", "{}")), Set.of()).isEmpty());
        verify(resourceFileRegisteDao, never()).queryData(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolveRowMetas_sharedFileAcrossRows_fileReadOnce() {
        //N2：同一文件被两行票持有时，强制读库只发生一次，两行回显都能拿到该文件
        PerfScore row1 = score("row-1", "{\"fk1\":[\"fa\"]}");
        PerfScore row2 = score("row-2", "{\"fk1\":[\"fa\"]}");
        stubRegisteQuery(List.of(registe("row-1", "fa"), registe("row-2", "fa")));
        when(resourceFileService.getResourceFileById("fa", false))
                .thenReturn(resourceFile("fa", "pdf", "1"));

        Map<String, Map<String, List<AttachmentView>>> out =
                service.resolveRowMetas(List.of(row1, row2), Set.of("fk1"));

        assertEquals("fa", out.get("row-1").get("fk1").get(0).getId());
        assertEquals("fa", out.get("row-2").get("fk1").get(0).getId());
        verify(resourceFileService, times(1)).getResourceFileById("fa", false);
    }

    /*--------------------------------- 共评行适配器（F7-S3 刀4） ---------------------------------*/

    @Test
    void sharedRow_submit_usesPerfSharedScoreTypeWithRowAppid() {
        service.submitSharedRow("shared-row-1", List.of("fa", "fb"));

        verify(resourceFileService).submit("fa", Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-1");
        verify(resourceFileService).submit("fb", Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-1");
    }

    @Test
    void sharedRow_cancel_usesPerfSharedScoreType() {
        service.cancelSharedRow("shared-row-9", List.of("fa"));

        verify(resourceFileService).cancel("fa", Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-9");
    }

    @Test
    void sharedRow_balance_dedupAndBlankFiltered() {
        //同文件重复 ID 只注册一次；空白元素过滤
        service.submitSharedRow("shared-row-1", List.of("fa", "fa", "  ", "fb"));

        verify(resourceFileService, org.mockito.Mockito.times(1))
                .submit("fa", Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-1");
        verify(resourceFileService, org.mockito.Mockito.times(1))
                .submit("fb", Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-1");
    }

    @Test
    void sharedRow_balance_blankAnchorOrEmptyIds_zeroInteraction() {
        service.submitSharedRow(" ", List.of("fa"));
        service.submitSharedRow("r1", List.of());
        service.submitSharedRow("r1", null);
        service.cancelSharedRow(null, List.of("fa"));

        verifyNoInteractions(resourceFileService);
    }

    @Test
    void sharedRow_cancelAll_delegatesCancelByApp() {
        service.cancelSharedRowAll("shared-row-7");

        verify(resourceFileService).cancelByApp(Farm2RegisteTypeEnum.PERF_SHARED_SCORE, "shared-row-7");
    }

    @Test
    void sharedRow_cancelAll_blankAnchor_skipped() {
        service.cancelSharedRowAll("  ");
        verifyNoInteractions(resourceFileService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void resolveSharedRowMetas_happyPath_groupsByValueKeyAndKeepsOrder() {
        PerfSharedScore row = sharedRow("shared-1", "{\"fk1\":[\"fa\",\"fb\"],\"num1\":[1]}");
        stubRegisteQuery(List.of(
                registe("shared-1", "fa", Farm2RegisteTypeEnum.PERF_SHARED_SCORE),
                registe("shared-1", "fb", Farm2RegisteTypeEnum.PERF_SHARED_SCORE)));
        when(resourceFileService.getResourceFileById("fa", false)).thenReturn(resourceFile("fa", "pdf", "1"));
        when(resourceFileService.getResourceFileById("fb", false)).thenReturn(resourceFile("fb", "doc", "1"));

        Map<String, Map<String, List<AttachmentView>>> out =
                service.resolveSharedRowMetas(List.of(row), Set.of("fk1"));

        List<AttachmentView> metas = out.get("shared-1").get("fk1");
        assertEquals(2, metas.size());
        assertEquals("fa", metas.get(0).getId());
        assertEquals("fb", metas.get(1).getId());
        assertTrue(!out.get("shared-1").containsKey("num1"));
    }

    @Test
    void resolveSharedRowMetas_unregisteredFiles_filtered() {
        PerfSharedScore row = sharedRow("shared-1", "{\"fk1\":[\"fa\",\"fb\"]}");
        stubRegisteQuery(List.of(
                registe("shared-1", "fa", Farm2RegisteTypeEnum.PERF_SHARED_SCORE)));
        when(resourceFileService.getResourceFileById("fa", false)).thenReturn(resourceFile("fa", "pdf", "1"));

        Map<String, Map<String, List<AttachmentView>>> out =
                service.resolveSharedRowMetas(List.of(row), Set.of("fk1"));

        assertEquals(1, out.get("shared-1").get("fk1").size());
        assertEquals("fa", out.get("shared-1").get("fk1").get(0).getId());
    }

    @Test
    void resolveSharedRowMetas_emptyInputs_returnsEmptyAndNoQuery() {
        assertTrue(service.resolveSharedRowMetas(List.of(), Set.of("fk1")).isEmpty());
        assertTrue(service.resolveSharedRowMetas(null, Set.of("fk1")).isEmpty());
        assertTrue(service.resolveSharedRowMetas(List.of(sharedRow("r", "{}")), Set.of()).isEmpty());
        verify(resourceFileRegisteDao, never()).queryData(any());
    }

    /*--------------------------------- helpers ---------------------------------*/

    private ResourceFile resourceFile(String id, String exname, String state) {
        ResourceFile f = new ResourceFile();
        f.setId(id);
        f.setExname(exname);
        f.setState(state);
        f.setTitle(id + "." + exname);
        f.setFilesize(10L);
        return f;
    }

    private ResourceFileRegiste registe(String appid, String fileid) {
        return registe(appid, fileid, Farm2RegisteTypeEnum.PERF_SCORE);
    }

    private ResourceFileRegiste registe(String appid, String fileid, Farm2RegisteTypeEnum type) {
        ResourceFileRegiste r = new ResourceFileRegiste();
        r.setAppid(appid);
        r.setFileid(fileid);
        r.setType(type.name());
        return r;
    }

    private PerfSharedScore sharedRow(String id, String valuesjson) {
        PerfSharedScore s = new PerfSharedScore();
        s.setId(id);
        s.setValuesjson(valuesjson);
        return s;
    }

    private void stubRegisteQuery(List<ResourceFileRegiste> registes) {
        org.farm2.tools.db.DataResult dr = org.mockito.Mockito.mock(org.farm2.tools.db.DataResult.class);
        when(resourceFileRegisteDao.queryData(any())).thenReturn(dr);
        when(dr.getData(ResourceFileRegiste.class)).thenReturn(registes);
    }

    private PerfScore score(String id, String valuesjson) {
        PerfScore s = new PerfScore();
        s.setId(id);
        s.setValuesjson(valuesjson);
        return s;
    }

    private Scheme.Gitem gitemWithValues(List<Scheme.ValueDef> values) {
        Scheme.Gitem g = new Scheme.Gitem();
        g.setValues(values);
        return g;
    }

    private Scheme.ValueDef valueDef(String valuekey, String valuetype) {
        Scheme.ValueDef def = new Scheme.ValueDef();
        def.setValuekey(valuekey);
        def.setValuetype(valuetype);
        return def;
    }
}
