package org.farm2.report.excel;

import java.util.ArrayList;
import java.util.List;

/**
 * 错误回执中的一行：原 Excel 行号 + 该行错误信息 + 与表头顺序对齐的原始值。
 */
public class ExcelErrorRow {

    private final int rowNo;
    private final String errorMessage;
    private final List<String> values;

    public ExcelErrorRow(int rowNo, String errorMessage, List<String> values) {
        this.rowNo = rowNo;
        this.errorMessage = errorMessage == null ? "" : errorMessage;
        this.values = values == null ? new ArrayList<>() : values;
    }

    public int getRowNo() {
        return rowNo;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public List<String> getValues() {
        return values;
    }
}
