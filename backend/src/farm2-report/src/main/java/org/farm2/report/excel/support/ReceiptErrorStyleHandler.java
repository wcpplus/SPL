package org.farm2.report.excel.support;

import com.alibaba.excel.write.handler.CellWriteHandler;
import com.alibaba.excel.write.handler.context.CellWriteHandlerContext;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;

/**
 * 错误回执样式：第 2 列（"错误信息"）有内容时红色加粗、自动换行。
 * 边框/底色与 {@link SheetBeautyHandler} 保持一致（偶数斑马行各一套样式），
 * 注册顺序必须在 SheetBeautyHandler 之后以覆盖该列样式。表头（head=true）不着色。
 */
public class ReceiptErrorStyleHandler implements CellWriteHandler {

    private static final byte[] ZEBRA_BACK = {(byte) 0xf4, (byte) 0xf6, (byte) 0xf9};
    private static final byte[] BORDER = {(byte) 0xd9, (byte) 0xd9, (byte) 0xd9};

    private final String targetSheetName;
    private CellStyle plainErrorStyle;
    private CellStyle zebraErrorStyle;

    public ReceiptErrorStyleHandler(String targetSheetName) {
        this.targetSheetName = targetSheetName;
    }

    /** 晚于 SheetBeautyHandler（order=0）执行以覆盖错误信息列样式 */
    @Override
    public int order() {
        return 100;
    }

    @Override
    public void afterCellDispose(CellWriteHandlerContext context) {
        Integer columnIndex = context.getColumnIndex();
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        if (Boolean.TRUE.equals(context.getHead()) || columnIndex == null
                || columnIndex != 1 || !targetSheetName.equals(sheet.getSheetName())) {
            return;
        }
        Cell cell = context.getCell();
        if (cell.getStringCellValue() == null || cell.getStringCellValue().isEmpty()) {
            return;
        }
        if (plainErrorStyle == null) {
            initStyles(context);
        }
        Integer relativeRowIndex = context.getRelativeRowIndex();
        cell.setCellStyle((relativeRowIndex != null && relativeRowIndex % 2 == 1)
                ? zebraErrorStyle : plainErrorStyle);
    }

    private void initStyles(CellWriteHandlerContext context) {
        // SXSSFWorkbook 的 createCellStyle/createFont 委托底层 XSSF 工作簿，返回 XSSF 实现
        var workbook = context.getWriteWorkbookHolder().getWorkbook();
        plainErrorStyle = errorStyle(workbook, null);
        zebraErrorStyle = errorStyle(workbook, new XSSFColor(ZEBRA_BACK, null));
    }

    private CellStyle errorStyle(org.apache.poi.ss.usermodel.Workbook workbook, XSSFColor backColor) {
        XSSFCellStyle style = (XSSFCellStyle) workbook.createCellStyle();
        XSSFColor borderColor = new XSSFColor(BORDER, null);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setTopBorderColor(borderColor);
        style.setBottomBorderColor(borderColor);
        style.setLeftBorderColor(borderColor);
        style.setRightBorderColor(borderColor);
        if (backColor != null) {
            style.setFillForegroundColor(backColor);
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        XSSFFont font = (XSSFFont) workbook.createFont();
        font.setColor(new XSSFColor(new byte[]{(byte) 0xd9, 0x00, 0x00}, null));
        font.setBold(true);
        style.setFont(font);
        return style;
    }
}
