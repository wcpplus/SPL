package org.farm2.report.excel;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一行解析结果：{@link #rowNo} 为 Excel 物理行号（从 1 开始，含表头），
 * {@link #values} 以列模型 key 为键，单元格统一为去首尾空白后的字符串（数字按全精度转写）。
 */
public class ParsedExcelRow {

    private final int rowNo;
    private final Map<String, String> values = new LinkedHashMap<>();

    public ParsedExcelRow(int rowNo) {
        this.rowNo = rowNo;
    }

    public int getRowNo() {
        return rowNo;
    }

    public Map<String, String> getValues() {
        return values;
    }
}
