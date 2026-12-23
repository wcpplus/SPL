package org.farm2.report.excel.support;

import com.alibaba.excel.write.handler.CellWriteHandler;
import com.alibaba.excel.write.handler.RowWriteHandler;
import com.alibaba.excel.write.handler.context.CellWriteHandlerContext;
import com.alibaba.excel.write.handler.context.RowWriteHandlerContext;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;

/**
 * 导出 sheet 美化（配色与前端主题 token 对齐）：
 * 表头 #4379c6（--el-skc-theme-h-color）白字加粗居中、行高 22；
 * 正文浅灰蓝细边框，偶数数据行斑马底 #f4f6f9（--el-skc-theme-body-back-c）。
 * 仅作用于目标名的 sheet；三套样式全表共享、懒创建，避免每行生成样式撑爆 64k 上限。
 */
public class SheetBeautyHandler implements CellWriteHandler, RowWriteHandler {

    private static final byte[] HEADER_BACK = {0x43, 0x79, (byte) 0xc6};
    private static final byte[] ZEBRA_BACK = {(byte) 0xf4, (byte) 0xf6, (byte) 0xf9};
    private static final byte[] HEADER_BORDER = {(byte) 0xb6, (byte) 0xc4, (byte) 0xd9};
    private static final byte[] CONTENT_BORDER = {(byte) 0xd9, (byte) 0xd9, (byte) 0xd9};
    private static final float HEADER_HEIGHT = 22f;

    private final String targetSheetName;
    private CellStyle headStyle;
    private CellStyle contentStyle;
    private CellStyle zebraStyle;

    public SheetBeautyHandler(String targetSheetName) {
        this.targetSheetName = targetSheetName;
    }

    /** 基础美化固定先执行，错误回执红字 handler 以更大 order 覆盖错误列（不依赖注册顺序） */
    @Override
    public int order() {
        return 0;
    }

    @Override
    public void afterRowCreate(RowWriteHandlerContext context) {
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        if (!targetSheetName.equals(sheet.getSheetName())) {
            return;
        }
        if (Boolean.TRUE.equals(context.getHead())) {
            context.getRow().setHeightInPoints(HEADER_HEIGHT);
        }
    }

    @Override
    public void afterCellDispose(CellWriteHandlerContext context) {
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        if (!targetSheetName.equals(sheet.getSheetName())) {
            return;
        }
        if (headStyle == null) {
            initStyles(context);
        }
        CellStyle style;
        if (Boolean.TRUE.equals(context.getHead())) {
            style = headStyle;
        } else {
            Integer relativeRowIndex = context.getRelativeRowIndex();
            style = (relativeRowIndex != null && relativeRowIndex % 2 == 1) ? zebraStyle : contentStyle;
        }
        context.getCell().setCellStyle(style);
    }

    private void initStyles(CellWriteHandlerContext context) {
        var workbook = context.getWriteWorkbookHolder().getWorkbook();
        headStyle = baseStyle(workbook, HEADER_BORDER);
        headStyle.setFillForegroundColor(new XSSFColor(HEADER_BACK, null));
        headStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headStyle.setAlignment(HorizontalAlignment.CENTER);
        Font headFont = workbook.createFont();
        if (headFont instanceof XSSFFont xssfFont) {
            xssfFont.setColor(new XSSFColor(new byte[]{(byte) 255, (byte) 255, (byte) 255}, null));
        }
        headFont.setBold(true);
        headFont.setFontHeightInPoints((short) 11);
        headStyle.setFont(headFont);

        contentStyle = baseStyle(workbook, CONTENT_BORDER);
        zebraStyle = baseStyle(workbook, CONTENT_BORDER);
        zebraStyle.setFillForegroundColor(new XSSFColor(ZEBRA_BACK, null));
        zebraStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }

    private CellStyle baseStyle(org.apache.poi.ss.usermodel.Workbook workbook, byte[] borderRgb) {
        // EasyExcel 写 xlsx 时工作簿是 SXSSFWorkbook，createCellStyle 底层仍返回 XSSFCellStyle
        XSSFCellStyle style = (XSSFCellStyle) workbook.createCellStyle();
        XSSFColor borderColor = new XSSFColor(borderRgb, null);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setTopBorderColor(borderColor);
        style.setBottomBorderColor(borderColor);
        style.setLeftBorderColor(borderColor);
        style.setRightBorderColor(borderColor);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }
}
