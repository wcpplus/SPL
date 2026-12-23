package org.farm2.report.excel;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FarmExcel 读写兼容性测试。
 * 夹具全部在测试内生成，模拟 WPS/Office 常见"脏输入"：列换序、插未知列、
 * 数值单元格、日期单元格、首尾全角空格/BOM、旧版 .xls、表头重名、缺必填列。
 */
class FarmExcelTest {

    private List<ExcelColumn> sampleColumns() {
        List<ExcelColumn> columns = new ArrayList<>();
        columns.add(ExcelColumn.of("name", "姓名").width(14).required());
        columns.add(ExcelColumn.of("loginname", "登录名").width(20).required());
        columns.add(ExcelColumn.of("idcard", "身份证号").width(24));
        columns.add(ExcelColumn.of("entrydate", "入职日期").width(14));
        columns.add(ExcelColumn.of("degree", "学历").options(Arrays.asList("博士", "硕士", "本科", "大专")));
        return columns;
    }

    private Map<String, Object> row(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put((String) kv[i], kv[i + 1]);
        }
        return map;
    }

    // ------------------------------------------------------------------
    // 导出 → 读取 往返
    // ------------------------------------------------------------------

    @Test
    void writeThenRead_roundTrip() throws Exception {
        List<Map<String, Object>> rows = Arrays.asList(
                row("name", "张三", "loginname", "zhangsan", "degree", "本科"),
                row("name", "李四", "loginname", "lisi", "entrydate", "20260101"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.write(out, "员工", sampleColumns(), rows);

        // 列宽/美化样式：列宽生效、表头主题蓝、斑马纹、正文细边框
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheet("员工");
            assertTrue(sheet.getColumnWidth(0) > 10 * 256, "姓名列宽应约 22 字符，实际=" + sheet.getColumnWidth(0));
            byte[] headBack = ((org.apache.poi.xssf.usermodel.XSSFCellStyle)
                    sheet.getRow(0).getCell(0).getCellStyle()).getFillForegroundColorColor().getRGB();
            assertArrayEquals(new byte[]{0x43, 0x79, (byte) 0xc6}, headBack);
            assertEquals(BorderStyle.THIN, sheet.getRow(1).getCell(0).getCellStyle().getBorderBottom());
            // 第 2 数据行（relativeRowIndex=1）为斑马底
            byte[] zebraBack = ((org.apache.poi.xssf.usermodel.XSSFCellStyle)
                    sheet.getRow(2).getCell(0).getCellStyle()).getFillForegroundColorColor().getRGB();
            assertArrayEquals(new byte[]{(byte) 0xf4, (byte) 0xf6, (byte) 0xf9}, zebraBack);
            // 表头行加高
            assertTrue(sheet.getRow(0).getHeightInPoints() >= 20f);
        }

        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(out.toByteArray()), sampleColumns());
        assertTrue(result.isHeaderValid());
        assertEquals(2, result.getRows().size());
        assertEquals("张三", result.getRows().get(0).getValues().get("name"));
        assertEquals("zhangsan", result.getRows().get(0).getValues().get("loginname"));
        assertEquals("本科", result.getRows().get(0).getValues().get("degree"));
        assertEquals("20260101", result.getRows().get(1).getValues().get("entrydate"));
        //物理行号：表头第1行，数据从第2行起
        assertEquals(2, result.getRows().get(0).getRowNo());
    }

    // ------------------------------------------------------------------
    // 读取容错（旧方案的核心失效点）
    // ------------------------------------------------------------------

    @Test
    void read_columnReordered_withUnknownColumn_stillBindsByHeaderName() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            // 表头：登录名、[多余列]、入职日期、姓名 —— 相对列模型换序且插入未知列
            String[] head = {"登录名", "公司内部备注列", "入职日期", "姓名"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) {
                h.createCell(i).setCellValue(head[i]);
            }
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("wangwu");
            r1.createCell(1).setCellValue("这列应被忽略");
            r1.createCell(2).setCellValue("2026-03-07");
            r1.createCell(3).setCellValue("王五");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), sampleColumns());
        assertTrue(result.isHeaderValid());
        assertEquals(1, result.getRows().size());
        assertEquals("wangwu", result.getRows().get(0).getValues().get("loginname"));
        assertEquals("王五", result.getRows().get(0).getValues().get("name"));
        assertEquals("2026-03-07", result.getRows().get(0).getValues().get("entrydate"));
        // 选填列缺失应进 missingOptional（学历/身份证未在表头）
        assertTrue(result.getMissingOptionalTitles().contains("学历"));
        assertTrue(result.getMissingOptionalTitles().contains("身份证号"));
        // 多余列回报
        assertEquals(1, result.getUnknownColumns().size());
        assertEquals("公司内部备注列", result.getUnknownColumns().get(0).getTitle());
    }

    @Test
    void read_numericCell_fullPrecision_andTextCellPreservesIdCard() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("登录名");
            h.createCell(2).setCellValue("身份证号");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("赵六");
            r1.createCell(1).setCellValue("zhaoliu");
            // 文本单元格承载 18 位身份证（模板会把该列预置为文本格式）：必须全精度
            Cell idCell = r1.createCell(2);
            idCell.setCellValue("11010119900307123X");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), sampleColumns());
        assertEquals("11010119900307123X", result.getRows().get(0).getValues().get("idcard"));

        // 数值单元格的普通数字（手机号）：按 BigDecimal 全精度转写，不走科学计数法
        byte[] numericBytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("登录名");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("钱七");
            r1.createCell(1).setCellValue(13800138000d);
            wb.write(bos);
            numericBytes = bos.toByteArray();
        }
        ExcelReadResult r2 = FarmExcel.read(new ByteArrayInputStream(numericBytes),
                Arrays.asList(sampleColumns().get(0), sampleColumns().get(1)));
        assertEquals("13800138000", r2.getRows().get(0).getValues().get("loginname"));
    }

    @Test
    void read_dateNumericCell_renderedAsDateText() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("入职日期");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("孙八");
            Cell dateCell = r1.createCell(1);
            dateCell.setCellValue(new Date(126, 2, 7)); // 2026-03-07（本地时区，断言只取日期前缀）
            CellStyle dateStyle = wb.createCellStyle();
            CreationHelper helper = wb.getCreationHelper();
            dateStyle.setDataFormat(helper.createDataFormat().getFormat("yyyy-MM-dd"));
            dateCell.setCellStyle(dateStyle);
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        List<ExcelColumn> cols = Arrays.asList(sampleColumns().get(0), sampleColumns().get(3));
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), cols);
        String value = result.getRows().get(0).getValues().get("entrydate");
        assertTrue(value.startsWith("2026-03-07"), "日期单元格应渲染为日期文本，实际=" + value);
    }

    @Test
    void read_trimsFullWidthSpaceBomAndZeroWidth() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("登录名");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("　 周九　");                 // 全角空格
            r1.createCell(1).setCellValue("﻿zhoujiu​");                 // BOM + 零宽空格
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        List<ExcelColumn> cols = Arrays.asList(sampleColumns().get(0), sampleColumns().get(1));
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), cols);
        assertEquals("周九", result.getRows().get(0).getValues().get("name"));
        assertEquals("zhoujiu", result.getRows().get(0).getValues().get("loginname"));
    }

    @Test
    void read_missingRequiredHeader_isInvalid() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            sheet.createRow(0).createCell(0).setCellValue("姓名"); // 缺必填"登录名"
            sheet.createRow(1).createCell(0).setCellValue("吴十");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), sampleColumns());
        assertFalse(result.isHeaderValid());
        assertTrue(result.getMissingRequiredTitles().contains("登录名"));
    }

    @Test
    void read_duplicateHeaders_isInvalid() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("姓名"); // 重名
            h.createCell(2).setCellValue("登录名");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("甲");
            r1.createCell(1).setCellValue("乙");
            r1.createCell(2).setCellValue("dup");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), sampleColumns());
        assertFalse(result.isHeaderValid());
        assertTrue(result.getDuplicateTitles().contains("姓名"));
    }

    @Test
    void read_legacyXlsByMagicNumber() throws Exception {
        byte[] bytes;
        try (Workbook wb = new HSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("员工");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("姓名");
            h.createCell(1).setCellValue("登录名");
            Row r1 = sheet.createRow(1);
            r1.createCell(0).setCellValue("旧版用户");
            r1.createCell(1).setCellValue("legacy");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        List<ExcelColumn> cols = Arrays.asList(sampleColumns().get(0), sampleColumns().get(1));
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(bytes), cols);
        assertTrue(result.isHeaderValid());
        assertEquals("旧版用户", result.getRows().get(0).getValues().get("name"));
        assertEquals("legacy", result.getRows().get(0).getValues().get("loginname"));
    }

    @Test
    void read_garbageFile_throwsFriendlyError() {
        byte[] garbage = "this is not an excel file".getBytes();
        FarmExcelException ex = assertThrows(FarmExcelException.class,
                () -> FarmExcel.read(new ByteArrayInputStream(garbage), sampleColumns()));
        assertTrue(ex.getMessage().contains("Excel"), ex.getMessage());
    }

    @Test
    void read_blankRows_areSkipped() {
        List<Map<String, Object>> rows = Arrays.asList(
                row("name", "张三", "loginname", "zs"),
                row("name", "", "loginname", ""),
                row("name", "李四", "loginname", "ls"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.write(out, "员工", Arrays.asList(sampleColumns().get(0), sampleColumns().get(1)), rows);
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(out.toByteArray()),
                Arrays.asList(sampleColumns().get(0), sampleColumns().get(1)));
        assertEquals(2, result.getRows().size());
    }

    // ------------------------------------------------------------------
    // 模板与错误回执
    // ------------------------------------------------------------------

    @Test
    void writeTemplate_containsInstructionsHiddenOptionsValidationAndComments() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.writeTemplate(out, "员工导入", sampleColumns());

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet data = wb.getSheet("员工导入");
            assertNotNull(data);
            // 表头
            assertEquals("姓名", data.getRow(0).getCell(0).getStringCellValue());
            // 数据区列默认文本格式（防身份证/长数字数值化丢精度）
            assertEquals("@", data.getColumnStyle(2).getDataFormatString());
            // 数据区默认样式带细边框
            assertEquals(BorderStyle.THIN, data.getColumnStyle(0).getBorderBottom());
            // 模板表头同为主题蓝白字
            byte[] headBack = ((org.apache.poi.xssf.usermodel.XSSFCellStyle)
                    data.getRow(0).getCell(0).getCellStyle()).getFillForegroundColorColor().getRGB();
            assertArrayEquals(new byte[]{0x43, 0x79, (byte) 0xc6}, headBack);
            // 学历列下拉数据有效性（不拦截录入）
            List<? extends DataValidation> validations = data.getDataValidations();
            boolean degreeValidation = validations.stream().anyMatch(v ->
                    v.getRegions().getCellRangeAddress(0).getFirstColumn() == 4);
            assertTrue(degreeValidation, "学历列应挂数据有效性下拉");
            boolean anyShowError = validations.stream().anyMatch(v -> v.getShowErrorBox());
            assertFalse(anyShowError, "下拉不应拦截粘贴/手输其它值（showErrorBox=false）");
            // 表头批注
            long commentCount = 0;
            for (Cell c : data.getRow(0)) {
                if (c.getCellComment() != null) {
                    commentCount++;
                }
            }
            assertTrue(commentCount >= 1, "至少应有表头批注");
            // 隐藏选项 sheet
            Sheet optionSheet = wb.getSheet(FarmExcel.OPTIONS_SHEET);
            assertNotNull(optionSheet);
            assertTrue(wb.isSheetHidden(wb.getSheetIndex(optionSheet)));
            // 填写说明页
            Sheet instruction = wb.getSheet(FarmExcel.INSTRUCTION_SHEET);
            assertNotNull(instruction);
            assertEquals("列名", instruction.getRow(0).getCell(0).getStringCellValue());
            assertEquals("学历", instruction.getRow(5).getCell(0).getStringCellValue());
        }
    }

    @Test
    void writeErrorReceipt_firstTwoColumnsAreRowNoAndMessage() throws Exception {
        List<String> titles = Arrays.asList("姓名", "登录名");
        List<ExcelErrorRow> errorRows = Arrays.asList(
                new ExcelErrorRow(3, "登录名已存在", Arrays.asList("张三", "zhangsan")),
                new ExcelErrorRow(7, "机构未发现", Arrays.asList("李四", "lisi")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.writeErrorReceipt(out, "导入错误", titles, errorRows);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheet("导入错误");
            assertEquals("Excel行号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("错误信息", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("姓名", sheet.getRow(0).getCell(2).getStringCellValue());
            assertEquals(7, (int) sheet.getRow(2).getCell(0).getNumericCellValue());
            assertEquals("机构未发现", sheet.getRow(2).getCell(1).getStringCellValue());
            assertEquals("lisi", sheet.getRow(2).getCell(3).getStringCellValue());
            // 错误信息列宽加宽（回归：回执列默认 8 字符，长错误信息被裁切）
            assertTrue(sheet.getColumnWidth(1) > 30 * 256, "错误信息列宽应≥30 字符，实际=" + sheet.getColumnWidth(1));
        }
    }

    @Test
    void write_rejectsReservedOrInvalidSheetName() {
        assertThrows(FarmExcelException.class, () -> FarmExcel.write(
                new ByteArrayOutputStream(), FarmExcel.INSTRUCTION_SHEET, sampleColumns(), List.of()));
        assertThrows(FarmExcelException.class, () -> FarmExcel.write(
                new ByteArrayOutputStream(), "非法/名称", sampleColumns(), List.of()));
        assertThrows(FarmExcelException.class, () -> FarmExcel.write(
                new ByteArrayOutputStream(), "  ", sampleColumns(), List.of()));
    }

    @Test
    void read_duplicateTitlesInColumnModel_isInvalid() {
        List<ExcelColumn> badColumns = Arrays.asList(
                ExcelColumn.of("a", "姓名"), ExcelColumn.of("b", "姓名"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FarmExcel.write(out, "员工", List.of(ExcelColumn.of("a", "姓名")),
                List.of(row("a", "张三")));
        ExcelReadResult result = FarmExcel.read(new ByteArrayInputStream(out.toByteArray()), badColumns);
        assertFalse(result.isHeaderValid());
        assertTrue(result.getDuplicateTitles().contains("姓名"));
    }
}
