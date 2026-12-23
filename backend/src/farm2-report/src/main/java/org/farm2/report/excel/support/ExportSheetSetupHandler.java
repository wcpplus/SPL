package org.farm2.report.excel.support;

import com.alibaba.excel.write.handler.SheetWriteHandler;
import com.alibaba.excel.write.handler.context.SheetWriteHandlerContext;
import org.apache.poi.ss.usermodel.Sheet;
import org.farm2.report.excel.ExcelColumn;

import java.util.List;

/**
 * 导出 sheet 落头后的版面设置：列宽（按列模型）+ 首行冻结。
 * 仅作用于与列模型同名的目标 sheet，避免误伤同工作簿的说明页等。
 */
public class ExportSheetSetupHandler implements SheetWriteHandler {

    private final String targetSheetName;
    private final List<ExcelColumn> columns;

    public ExportSheetSetupHandler(String targetSheetName, List<ExcelColumn> columns) {
        this.targetSheetName = targetSheetName;
        this.columns = columns;
    }

    @Override
    public void afterSheetCreate(SheetWriteHandlerContext context) {
        Sheet sheet = context.getWriteSheetHolder().getSheet();
        if (!targetSheetName.equals(sheet.getSheetName())) {
            return;
        }
        for (int i = 0; i < columns.size(); i++) {
            // POI 列宽单位是 1/256 字符，上限 255 字符：先对字符数封顶（CJK 给 1.6 倍余量）再换算
            int widthChars = (int) Math.min(255, Math.max(8, columns.get(i).getWidth()) * 1.6);
            sheet.setColumnWidth(i, widthChars * 256);
        }
        sheet.createFreezePane(0, 1);
    }
}
