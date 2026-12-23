package org.farm2.hr.service.impl;

import org.farm2.files.domain.ResourceFile;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.hr.domain.HrPosition;
import org.farm2.hr.dto.RosterProfileFieldsDto;
import org.farm2.hr.dto.importdto.ImportConfirmDto;
import org.farm2.hr.dto.importdto.ImportConfirmResultDto;
import org.farm2.hr.dto.importdto.ImportPreviewDto;
import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpProfileServiceInter;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrPositionServiceInter;
import org.farm2.luser.dao.LocalOrgDao;
import org.farm2.luser.domain.LocalOrg;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.FarmExcel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 员工导入预检/确认关键口径测试：文件内重名、状态联动校验、字典/选项名称反查、
 * 多值拆分与日期归一、更新合并、SKIP 策略、确认期错误整批中止、单行失败隔离回执。
 */
@ExtendWith(MockitoExtension.class)
class HrEmpImportServiceImplTest {

    @Mock
    private HrEmpRosterServiceInter rosterService;
    @Mock
    private LocalUserServiceInter localUserService;
    @Mock
    private LocalOrgDao localOrgDao;
    @Mock
    private HrPositionServiceInter hrPositionService;
    @Mock
    private HrEmpProfileServiceInter profileService;
    @Mock
    private ResourceFileServiceInter resourceFileService;
    @Mock
    private HrEmpImportRowWriter rowWriter;

    private HrEmpImportServiceImpl service;

    private static final String FILE_ID = "fid0000000000000000000000000001";

    @BeforeEach
    void setUp() {
        service = new HrEmpImportServiceImpl(rosterService, localUserService, localOrgDao,
                hrPositionService, profileService, resourceFileService, rowWriter);
    }

    // ------------------------------------------------------------------
    // 预检
    // ------------------------------------------------------------------

    @Test
    void preview_newNotJoined_dictNameConvertedToCode() {
        prepareMeta(metaDegree());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        excelFile(List.of(row("张三", "zhangsan", "未入职", "研发部", "", "", "",
                Map.of("degree", "本科"))));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertTrue(preview.isHeaderValid());
        assertEquals(1, preview.getTotalRows());
        assertEquals(1, preview.getNewCount());
        assertEquals(0, preview.getErrorCount(), String.valueOf(preview.getRows().get(0).getErrors()));
        assertEquals("新建", preview.getRows().get(0).getAction());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(profileService).validateImportValues(captor.capture());
        assertEquals("deg_bk", captor.getValue().get("degree"));
    }

    @Test
    void preview_probationRequiresPositionAndDate() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        excelFile(List.of(row("张三", "zhangsan", "试用", "研发部", "", "", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(1, preview.getErrorCount());
        List<String> errors = preview.getRows().get(0).getErrors();
        assertTrue(errors.stream().anyMatch(e -> e.contains("岗位编码")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("入职日期")));
        verify(profileService, never()).validateImportValues(any());
    }

    @Test
    void preview_onjobWithPositionAndDate_passes() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        mockPosition("P001", "pos1", "org1");
        excelFile(List.of(row("张三", "zhangsan", "正式", "研发部", "P001", "2026-01-01", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(0, preview.getErrorCount(), String.valueOf(preview.getRows().get(0).getErrors()));
        assertEquals(1, preview.getNewCount());
    }

    @Test
    void preview_onjobWithoutDate_error() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        mockPosition("P001", "pos1", "org1");
        excelFile(List.of(row("张三", "zhangsan", "正式", "研发部", "P001", "", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(1, preview.getErrorCount());
        assertTrue(preview.getRows().get(0).getErrors().stream()
                .anyMatch(e -> e.contains("正式员工必须填写入职日期")));
    }

    @Test
    void preview_legacyOnjobText_rejectedAfterHardCut() {
        //硬切口径：码 2 文案只认"正式"，旧模板"在职"不再放行（STATUS_TEXT_ONJOB 已改名，不做别名兼容）；
        //状态非法在岗位联动校验之前报错，故不 stub 岗位解析（Mockito 严格模式禁多余 stub）
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        excelFile(List.of(row("张三", "zhangsan", "在职", "研发部", "P001", "2026-01-01", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(1, preview.getErrorCount());
        assertTrue(preview.getRows().get(0).getErrors().stream()
                .anyMatch(e -> e.contains("员工状态必须为：未入职/试用/正式")));
    }

    @Test
    void preview_positionOrgConflict_error() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        mockPosition("P001", "pos1", "org9");
        excelFile(List.of(row("张三", "zhangsan", "正式", "研发部", "P001", "", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertTrue(preview.getRows().get(0).getErrors().stream()
                .anyMatch(e -> e.contains("岗位") && e.contains("不属于")));
    }

    @Test
    void preview_duplicateLoginnameInFile_bothRowsError() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        excelFile(List.of(
                row("张三", "dup", "未入职", "研发部", "", "", "", Map.of()),
                row("李四", "dup", "未入职", "研发部", "", "", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(2, preview.getErrorCount());
        assertTrue(preview.getRows().get(0).getErrors().stream().anyMatch(e -> e.contains("文件内重复")));
        assertTrue(preview.getRows().get(1).getErrors().stream().anyMatch(e -> e.contains("文件内重复")));
    }

    @Test
    void preview_existingLoginname_markedUpdateWithWarnings() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of("olduser"));
        when(profileService.loadExistingProfileValues("olduser")).thenReturn(new LinkedHashMap<>());
        excelFile(List.of(row("老王", "olduser", "试用", "", "", "", "备注", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(0, preview.getErrorCount(), String.valueOf(preview.getRows().get(0).getErrors()));
        assertEquals(1, preview.getUpdateCount());
        assertEquals("更新", preview.getRows().get(0).getAction());
        assertFalse(preview.getRows().get(0).getWarnings().isEmpty());
        verify(profileService).loadExistingProfileValues("olduser");
    }

    @Test
    void preview_deletedOrCaseVariantLoginname_stillMarkedUpdate() {
        //已删除(STATE=9)用户占名/大小写变体：与写入查重 isExist 同口径（全部行+ci），
        //预检必须判"更新"，否则写入时撞"登录名已经存在"进 failures
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(java.util.Arrays.asList("GhostUser"));
        when(profileService.loadExistingProfileValues(anyString())).thenReturn(new LinkedHashMap<>());
        excelFile(List.of(row("小幽", "ghostuser", "未入职", "研发部", "", "", "", Map.of())));
        mockOrg("研发部", "org1");

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(0, preview.getErrorCount());
        assertEquals(1, preview.getUpdateCount());
        assertEquals("更新", preview.getRows().get(0).getAction());
    }

    @Test
    void preview_orgNameAmbiguous_error() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        LocalOrg a = new LocalOrg();
        a.setId("a");
        a.setName("研发部");
        LocalOrg b = new LocalOrg();
        b.setId("b");
        b.setName("研发部");
        when(localOrgDao.findById(anyString())).thenReturn(null);
        when(localOrgDao.findByName("研发部")).thenReturn(List.of(a, b));
        excelFile(List.of(row("张三", "zs", "未入职", "研发部", "", "", "", Map.of())));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertTrue(preview.getRows().get(0).getErrors().stream()
                .anyMatch(e -> e.contains("同名机构")));
    }

    @Test
    void preview_multiValueSplitAndDateNormalize() {
        RosterProfileFieldsDto meta = new RosterProfileFieldsDto();
        meta.setVersion("1");
        RosterProfileFieldsDto.Item hobby = item("hobby", "爱好", "12");
        hobby.setOptions(List.of(option("阅读", "read"), option("运动", "sport")));
        RosterProfileFieldsDto.Item birthday = item("birthday", "生日", "4");
        meta.setFields(List.of(hobby, birthday));
        prepareMeta(meta);
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        Map<String, Object> profiles = new LinkedHashMap<>();
        profiles.put("hobby", "阅读、运动");
        profiles.put("birthday", "2026/03/07");
        excelFile(List.of(row("张三", "zs", "未入职", "研发部", "", "", "", profiles)));

        ImportPreviewDto preview = service.preview(FILE_ID);

        assertEquals(0, preview.getErrorCount(), String.valueOf(preview.getRows().get(0).getErrors()));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(profileService).validateImportValues(captor.capture());
        assertEquals(List.of("read", "sport"), captor.getValue().get("hobby"));
        assertEquals("20260307", captor.getValue().get("birthday"));
    }

    // ------------------------------------------------------------------
    // 确认
    // ------------------------------------------------------------------

    @Test
    void confirm_errorsExist_abortWholeBatch() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        excelFile(List.of(row("张三", "zs", "非法状态", "研发部", "", "", "", Map.of())));

        ImportConfirmDto dto = new ImportConfirmDto();
        dto.setFileId(FILE_ID);
        assertThrows(RuntimeException.class, () -> service.confirm(dto));
        verify(rowWriter, never()).write(any());
    }

    @Test
    void confirm_skipStrategy_existingRowsSkipped() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of("olduser"));
        when(profileService.loadExistingProfileValues(anyString())).thenReturn(new LinkedHashMap<>());
        mockOrg("研发部", "org1");
        excelFile(List.of(
                row("老王", "olduser", "未入职", "", "", "", "", Map.of()),
                row("小李", "newbie", "未入职", "研发部", "", "", "", Map.of())));

        ImportConfirmDto dto = new ImportConfirmDto();
        dto.setFileId(FILE_ID);
        dto.setDupStrategy("SKIP");
        ImportConfirmResultDto result = service.confirm(dto);

        assertEquals(1, result.getSuccessCount());
        assertEquals(1, result.getSkipCount());
        assertEquals(1, result.getNewCount());
        verify(rowWriter, times(1)).write(argThat((HrEmpImportRowPlan p) -> HrEmpImportRowWriter.ACTION_NEW.equals(p.action)));
    }

    @Test
    void confirm_rowWriterFailure_collectedAsReceiptRow() {
        prepareMeta(metaSimple());
        when(localUserService.findAllLoginnames()).thenReturn(List.of());
        mockOrg("研发部", "org1");
        excelFile(List.of(row("张三", "zs", "未入职", "研发部", "", "", "", Map.of())));
        doThrow(new RuntimeException("写入失败"))
                .when(rowWriter).write(argThat((HrEmpImportRowPlan p) -> HrEmpImportRowWriter.ACTION_NEW.equals(p.action)));

        ImportConfirmDto dto = new ImportConfirmDto();
        dto.setFileId(FILE_ID);
        ImportConfirmResultDto result = service.confirm(dto);

        assertEquals(1, result.getFailCount());
        assertEquals("写入失败", result.getFailures().get(0).getMessage());
        assertEquals(result.getDataTitles().size(), result.getFailures().get(0).getValues().size());
    }

    // ------------------------------------------------------------------
    // 夹具
    // ------------------------------------------------------------------

    private RosterProfileFieldsDto metaSimple() {
        RosterProfileFieldsDto meta = new RosterProfileFieldsDto();
        meta.setVersion("1");
        meta.setFields(List.of());
        return meta;
    }

    private RosterProfileFieldsDto metaDegree() {
        RosterProfileFieldsDto meta = new RosterProfileFieldsDto();
        meta.setVersion("1");
        RosterProfileFieldsDto.Item degree = item("degree", "学历", "5");
        RosterProfileFieldsDto.DicItem bk = new RosterProfileFieldsDto.DicItem();
        bk.setKeyid("deg_bk");
        bk.setName("本科");
        degree.setDicItems(List.of(bk));
        meta.setFields(List.of(degree));
        return meta;
    }

    private void prepareMeta(RosterProfileFieldsDto meta) {
        lenient().when(rosterService.getProfileFields()).thenReturn(meta);
    }

    private RosterProfileFieldsDto.Item item(String key, String name, String type) {
        RosterProfileFieldsDto.Item item = new RosterProfileFieldsDto.Item();
        item.setFieldkey(key);
        item.setName(name);
        item.setFieldtype(type);
        return item;
    }

    private RosterProfileFieldsDto.Option option(String label, String value) {
        RosterProfileFieldsDto.Option option = new RosterProfileFieldsDto.Option();
        option.setLabel(label);
        option.setValue(value);
        return option;
    }

    private void mockOrg(String name, String id) {
        LocalOrg org = new LocalOrg();
        org.setId(id);
        org.setName(name);
        org.setState("1");
        when(localOrgDao.findById(anyString())).thenAnswer(inv -> id.equals(inv.getArgument(0)) ? org : null);
        when(localOrgDao.findByName(anyString())).thenAnswer(inv ->
                name.equals(inv.getArgument(0)) ? List.of(org) : List.of());
    }

    private void mockPosition(String code, String id, String orgid) {
        HrPosition position = new HrPosition();
        position.setId(id);
        position.setCode(code);
        position.setOrgid(orgid);
        position.setState("1");
        when(hrPositionService.getByCode(anyString())).thenAnswer(inv ->
                code.equals(inv.getArgument(0)) ? position : null);
    }

    /** 基础 7 列 + 动态档案列（profiles 的 key=fieldkey，按模板列顺序写出） */
    private Map<String, Object> row(String name, String loginname, String status, String org,
                                    String poscode, String entrydate, String note,
                                    Map<String, Object> profiles) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("NAME", name);
        row.put("LOGINNAME", loginname);
        row.put("EMPSTATUS", status);
        row.put("ORG", org);
        row.put("POSCODE", poscode);
        row.put("ENTRYDATE", entrydate);
        row.put("NOTE", note);
        row.putAll(profiles);
        return row;
    }

    private void excelFile(List<Map<String, Object>> dataRows) {
        try {
            List<ExcelColumn> columns = service.templateColumns();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            FarmExcel.write(bos, "员工导入", columns, dataRows);
            File temp = Files.createTempFile("import-test-", ".xlsx").toFile();
            temp.deleteOnExit();
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(bos.toByteArray());
            }
            ResourceFile rfile = new ResourceFile();
            rfile.setFilesize(1024L);
            lenient().when(resourceFileService.getResourceFileById(eq(FILE_ID), anyBoolean())).thenReturn(rfile);
            lenient().when(resourceFileService.getFile(rfile)).thenReturn(temp);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
