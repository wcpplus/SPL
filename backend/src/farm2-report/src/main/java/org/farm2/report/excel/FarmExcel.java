package org.farm2.report.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.alibaba.excel.write.metadata.WriteSheet;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.farm2.report.excel.support.ExportSheetSetupHandler;
import org.farm2.report.excel.support.HeaderBoundReadListener;
import org.farm2.report.excel.support.SheetBeautyHandler;
import org.farm2.report.excel.support.ReceiptErrorStyleHandler;
import org.farm2.report.excel.support.TolerantStringConverter;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 代码列模型的 Excel 读写门面，替代旧的 JXLS 模板（批注指令）+ HSSF 只读 .xls 方案。
 *
 * <p>设计目标（对应旧方案的失效点）：</p>
 * <ul>
 *   <li>列由代码定义、模板运行时生成：仓库内不存在需要人手编辑的 xlsx，WPS/Office 保存改坏批注/区域的问题根除；</li>
 *   <li>读取按表头中文名绑定列，列序任意、允许插列；数字全精度、日期多形态、首尾空白容错；</li>
 *   <li>流式读写（EasyExcel/POI SAX + SXSSF），不整表占内存；直接写输出流，业务目录不留文件
 *       （SXSSF 窗口外行有临时分片落 java.io.tmpdir，writer 关闭时自动清理）；</li>
 *   <li>同时接受 .xlsx 与 .xls（按文件头魔数识别，不依赖扩展名）。</li>
 * </ul>
 */
public final class FarmExcel {

    /** 模板随附的填写说明页名。 */
    public static final String INSTRUCTION_SHEET = "填写说明";

    /** 模板下拉选项的隐藏 sheet 名。 */
    public static final String OPTIONS_SHEET = "_excel_options";

    private static final byte[] OLE2_MAGIC = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0};
    private static final byte[] ZIP_MAGIC = {0x50, 0x4B, 0x03, 0x04};

    private FarmExcel() {
    }

    // ---------------------------------------------------------------------
    // 导出（数据写盘）
    // ---------------------------------------------------------------------

    /** 按列模型导出单 sheet 数据，直接写入输出流（SXSSF 流式，业务目录不落文件；窗口外临时分片关闭时清理）。 */
    public static void write(OutputStream out, String sheetName,
                             List<ExcelColumn> columns, List<Map<String, Object>> rows) {
        write(out, new ExcelDataSheet(sheetName, columns, rows));
    }

    public static void write(OutputStream out, ExcelDataSheet sheet) {
        validateSheetName(sheet.getSheetName());
        List<List<String>> head = headTitles(sheet.getColumns());
        try (ExcelWriter writer = EasyExcel.write(out)
                .excelType(ExcelTypeEnum.XLSX)
                .useDefaultStyle(false)
                .registerWriteHandler(new ExportSheetSetupHandler(sheet.getSheetName(), sheet.getColumns()))
                .registerWriteHandler(new SheetBeautyHandler(sheet.getSheetName()))
                .head(head)
                .build()) {
            WriteSheet writeSheet = EasyExcel.writerSheet(0, sheet.getSheetName()).build();
            writer.write(sheet.toCellRows(), writeSheet);
        }
    }

    // ---------------------------------------------------------------------
    // 模板（运行时生成，不允许人手维护 xlsx）
    // ---------------------------------------------------------------------

    /**
     * 生成导入模板：数据 sheet（表头样式 + 表头批注 + 冻结首行 + 下拉）+ 填写说明 sheet。
     * 用 XSSF 直接构建（模板无数据量，下拉/批注 API 完整可控），与导出的 SXSSF 路径分开。
     */
    public static void writeTemplate(OutputStream out, String sheetName, List<ExcelColumn> columns) {
        validateSheetName(sheetName);
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet dataSheet = workbook.createSheet(sheetName);
            CellStyle headStyle = poiHeadStyle(workbook);
            // 数据区列默认"文本"格式：防止身份证号/长数字被 Excel 按数值存储而永久丢失末位精度，
            // 也避免日期被自动改写成区域性格式；读取器对文本形态的日期/数字同样兼容
            XSSFCellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.getCreationHelper().createDataFormat().getFormat("@"));
            XSSFColor lightBorder = new XSSFColor(new byte[]{(byte) 0xd9, (byte) 0xd9, (byte) 0xd9}, null);
            textStyle.setBorderBottom(BorderStyle.THIN);
            textStyle.setBorderTop(BorderStyle.THIN);
            textStyle.setBorderLeft(BorderStyle.THIN);
            textStyle.setBorderRight(BorderStyle.THIN);
            textStyle.setBottomBorderColor(lightBorder);
            textStyle.setTopBorderColor(lightBorder);
            textStyle.setLeftBorderColor(lightBorder);
            textStyle.setRightBorderColor(lightBorder);
            textStyle.setVerticalAlignment(VerticalAlignment.CENTER);
            Row header = dataSheet.createRow(0);
            header.setHeightInPoints(22f);
            for (int i = 0; i < columns.size(); i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(columns.get(i).getTitle());
                cell.setCellStyle(headStyle);
                int widthChars = (int) Math.min(255, Math.max(8, columns.get(i).getWidth()) * 1.6);
                dataSheet.setColumnWidth(i, widthChars * 256);
                dataSheet.setDefaultColumnStyle(i, textStyle);
            }
            dataSheet.createFreezePane(0, 1);
            addHeaderComments(workbook, dataSheet, columns);
            addDropdowns(workbook, dataSheet, columns);
            writeInstructionSheet(workbook, columns);
            workbook.setActiveSheet(workbook.getSheetIndex(dataSheet));
            workbook.write(out);
        } catch (IOException | RuntimeException e) {
            throw new FarmExcelException("导入模板生成失败: " + e.getMessage(), e);
        }
    }

    private static void addHeaderComments(Workbook workbook, Sheet sheet, List<ExcelColumn> columns) {
        Drawing<?> drawing = null;
        CreationHelper helper = workbook.getCreationHelper();
        for (int i = 0; i < columns.size(); i++) {
            ExcelColumn column = columns.get(i);
            String desc = column.getComment();
            String prefix = column.isRequired() ? "必填" : "选填";
            String text = (desc == null || desc.isEmpty()) ? prefix : prefix + "。" + desc;
            if (drawing == null) {
                drawing = sheet.createDrawingPatriarch();
            }
            ClientAnchor anchor = helper.createClientAnchor();
            anchor.setCol1(i);
            anchor.setCol2(i + 3);
            anchor.setRow1(0);
            anchor.setRow2(2);
            Comment comment = drawing.createCellComment(anchor);
            comment.setString(helper.createRichTextString(text));
            Row row = sheet.getRow(0);
            if (row != null) {
                Cell cell = row.getCell(i);
                if (cell != null) {
                    cell.setCellComment(comment);
                }
            }
        }
    }

    /**
     * 下拉选项写到隐藏 sheet（每组一列），数据列用公式引用挂数据有效性。
     * 不用内联显式列表（Excel 255 字符上限），选项很多时也安全。
     * 不开启"录入错误拦截"：下拉只做输入引导，粘贴/手输其它值仍可上传，由业务层校验出错误回执。
     */
    private static void addDropdowns(Workbook workbook, Sheet dataSheet, List<ExcelColumn> columns) {
        boolean any = columns.stream().anyMatch(c -> c.getOptions() != null && !c.getOptions().isEmpty());
        if (!any) {
            return;
        }
        Sheet optionSheet = workbook.createSheet(OPTIONS_SHEET);
        int optionColumn = 0;
        for (int i = 0; i < columns.size(); i++) {
            List<String> options = columns.get(i).getOptions();
            if (options == null || options.isEmpty()) {
                continue;
            }
            for (int r = 0; r < options.size(); r++) {
                Row row = optionSheet.getRow(r);
                if (row == null) {
                    row = optionSheet.createRow(r);
                }
                row.createCell(optionColumn).setCellValue(options.get(r));
            }
            String colLetter = CellReference.convertNumToColString(optionColumn);
            String formula = "'" + OPTIONS_SHEET + "'!$" + colLetter + "$1:$"
                    + colLetter + "$" + options.size();
            DataValidationConstraint constraint =
                    dataSheet.getDataValidationHelper().createFormulaListConstraint(formula);
            CellRangeAddressList range = new CellRangeAddressList(1,
                    SpreadsheetVersion.EXCEL2007.getLastRowIndex(), i, i);
            DataValidation validation = dataSheet.getDataValidationHelper().createValidation(constraint, range);
            validation.setShowErrorBox(false);
            dataSheet.addValidationData(validation);
            optionColumn++;
        }
        workbook.setSheetHidden(workbook.getSheetIndex(optionSheet), true);
    }

    private static void writeInstructionSheet(XSSFWorkbook workbook, List<ExcelColumn> columns) {
        Sheet sheet = workbook.createSheet(INSTRUCTION_SHEET);
        CellStyle headStyle = poiHeadStyle(workbook);
        String[] titles = {"列名", "必填", "说明"};
        int[] widths = {24, 8, 80};
        Row header = sheet.createRow(0);
        header.setHeightInPoints(22f);
        for (int i = 0; i < titles.length; i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(titles[i]);
            cell.setCellStyle(headStyle);
            sheet.setColumnWidth(i, widths[i] * 256);
        }
        CellStyle wrapStyle = workbook.createCellStyle();
        wrapStyle.setWrapText(true);
        wrapStyle.setVerticalAlignment(VerticalAlignment.TOP);
        for (int i = 0; i < columns.size(); i++) {
            ExcelColumn column = columns.get(i);
            Row row = sheet.createRow(i + 1);
            row.createCell(0).setCellValue(column.getTitle());
            String prefix = column.isRequired() ? "必填" : "选填";
            row.createCell(1).setCellValue(prefix);
            String desc = column.getComment();
            String comment = (desc == null || desc.isEmpty()) ? prefix : prefix + "。" + desc;
            Cell commentCell = row.createCell(2);
            commentCell.setCellValue(comment);
            commentCell.setCellStyle(wrapStyle);
        }
        sheet.createFreezePane(0, 1);
    }

    // ---------------------------------------------------------------------
    // 读取（按表头名绑定，SAX 流式）
    // ---------------------------------------------------------------------

    /** 读取第一个 sheet。 */
    public static ExcelReadResult read(InputStream in, List<ExcelColumn> columns) {
        return read(in, null, columns);
    }

    /**
     * 按 sheet 名读取（传 null 取第一个 sheet）。文件格式按头魔数自动识别 .xlsx/.xls，
     * 不信任扩展名；表头核对结论见 {@link ExcelReadResult}，调用方应先判 isHeaderValid 再处理数据行。
     */
    public static ExcelReadResult read(InputStream in, String sheetName, List<ExcelColumn> columns) {
        PushbackInputStream pin = new PushbackInputStream(new BufferedInputStream(in), 8);
        ExcelTypeEnum excelType = detectExcelType(pin);
        HeaderBoundReadListener listener = new HeaderBoundReadListener(columns);
        com.alibaba.excel.ExcelReader reader = null;
        Exception failure = null;
        try {
            reader = EasyExcel.read(pin, listener)
                    .excelType(excelType)
                    .registerConverter(new TolerantStringConverter())
                    .ignoreEmptyRow(true)
                    .build();
            com.alibaba.excel.read.metadata.ReadSheet sheet = (sheetName == null || sheetName.isEmpty())
                    ? EasyExcel.readSheet(0).headRowNumber(1).build()
                    : EasyExcel.readSheet(sheetName).headRowNumber(1).build();
            reader.read(sheet);
        } catch (Exception e) {
            failure = e;
        } finally {
            if (reader != null) {
                try {
                    //finish 失败不能屏蔽主异常（坏文件解析中途崩溃后关闭 OPC 包可能再抛）
                    reader.finish();
                } catch (Exception finishError) {
                    if (failure == null) {
                        failure = finishError;
                    }
                }
            }
        }
        if (failure != null) {
            throw new FarmExcelException("Excel 解析失败: " + rootMessage(failure), failure);
        }
        return listener.getResult();
    }

    private static ExcelTypeEnum detectExcelType(PushbackInputStream pin) {
        byte[] head = new byte[8];
        int read;
        try {
            read = pin.read(head);
            pin.unread(head, 0, Math.max(read, 0));
        } catch (IOException e) {
            throw new FarmExcelException("Excel 文件无法读取: " + e.getMessage(), e);
        }
        if (read >= 4 && head[0] == ZIP_MAGIC[0] && head[1] == ZIP_MAGIC[1]) {
            return ExcelTypeEnum.XLSX;
        }
        if (read >= 4 && head[0] == OLE2_MAGIC[0] && head[1] == OLE2_MAGIC[1]
                && head[2] == OLE2_MAGIC[2] && head[3] == OLE2_MAGIC[3]) {
            return ExcelTypeEnum.XLS;
        }
        throw new FarmExcelException("不是有效的 Excel 文件（仅支持 .xlsx / .xls，请用 WPS/Excel 另存为标准格式后再上传）");
    }

    // ---------------------------------------------------------------------
    // 错误回执
    // ---------------------------------------------------------------------

    /**
     * 生成导入错误回执：前两列为"Excel行号/错误信息"（错误信息红色加粗自动换行），
     * 其后按 dataTitles 顺序回填用户原始数据，方便用户改完直接重新导入。
     */
    public static void writeErrorReceipt(OutputStream out, String sheetName,
                                         List<String> dataTitles, List<ExcelErrorRow> errorRows) {
        validateSheetName(sheetName);
        List<List<String>> head = new ArrayList<>(dataTitles.size() + 2);
        head.add(Collections.singletonList("Excel行号"));
        head.add(Collections.singletonList("错误信息"));
        for (String title : dataTitles) {
            head.add(Collections.singletonList(title));
        }
        //列宽：行号窄、错误信息宽（长文案自动换行）、数据列常规
        List<ExcelColumn> layout = new ArrayList<>(dataTitles.size() + 2);
        layout.add(ExcelColumn.of("_rowNo", "Excel行号").width(9));
        layout.add(ExcelColumn.of("_error", "错误信息").width(42));
        for (String title : dataTitles) {
            layout.add(ExcelColumn.of(title, title).width(18));
        }
        List<List<Object>> data = new ArrayList<>(errorRows.size());
        for (ExcelErrorRow errorRow : errorRows) {
            List<Object> cells = new ArrayList<>(dataTitles.size() + 2);
            cells.add(errorRow.getRowNo());
            cells.add(errorRow.getErrorMessage());
            cells.addAll(errorRow.getValues());
            data.add(cells);
        }
        try (ExcelWriter writer = EasyExcel.write(out)
                .excelType(ExcelTypeEnum.XLSX)
                .useDefaultStyle(false)
                .registerWriteHandler(new ExportSheetSetupHandler(sheetName, layout))
                .registerWriteHandler(new SheetBeautyHandler(sheetName))
                .registerWriteHandler(new ReceiptErrorStyleHandler(sheetName))
                .head(head)
                .build()) {
            WriteSheet writeSheet = EasyExcel.writerSheet(0, sheetName).build();
            writer.write(data, writeSheet);
        }
    }

    // ---------------------------------------------------------------------
    // 样式与内部工具
    // ---------------------------------------------------------------------

    /** sheet 名前置校验：Excel 限制（≤31 字符、禁用 :\\/?*[]）+ 保留名（说明页/隐藏选项页），避免裸 POI 异常逃逸 */
    private static void validateSheetName(String sheetName) {
        if (sheetName == null || sheetName.isBlank()) {
            throw new FarmExcelException("sheet 名称不能为空");
        }
        if (sheetName.length() > 31 || sheetName.matches(".*[:\\\\/?*\\[\\]].*")) {
            throw new FarmExcelException("sheet 名称不合法（≤31 字符且不能含 : \\/?*[]）: " + sheetName);
        }
        if (INSTRUCTION_SHEET.equals(sheetName) || OPTIONS_SHEET.equals(sheetName)) {
            throw new FarmExcelException("sheet 名称「" + sheetName + "」为系统保留名，请更换");
        }
    }

    private static List<List<String>> headTitles(List<ExcelColumn> columns) {
        List<List<String>> head = new ArrayList<>(columns.size());
        for (ExcelColumn column : columns) {
            head.add(Collections.singletonList(column.getTitle()));
        }
        return head;
    }

    /** 模板/说明页表头样式：主题蓝底白字（#4379c6），仅 XSSF 路径使用。 */
    private static CellStyle poiHeadStyle(XSSFWorkbook workbook) {
        XSSFCellStyle style = workbook.createCellStyle();
        XSSFColor headerBack = new XSSFColor(new byte[]{0x43, 0x79, (byte) 0xc6}, null);
        XSSFColor borderColor = new XSSFColor(new byte[]{(byte) 0xb6, (byte) 0xc4, (byte) 0xd9}, null);
        style.setFillForegroundColor(headerBack);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setBottomBorderColor(borderColor);
        style.setTopBorderColor(borderColor);
        style.setLeftBorderColor(borderColor);
        style.setRightBorderColor(borderColor);
        XSSFFont font = workbook.createFont();
        font.setColor(new XSSFColor(new byte[]{(byte) 255, (byte) 255, (byte) 255}, null));
        font.setBold(true);
        font.setFontHeightInPoints((short) 11);
        style.setFont(font);
        return style;
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}
