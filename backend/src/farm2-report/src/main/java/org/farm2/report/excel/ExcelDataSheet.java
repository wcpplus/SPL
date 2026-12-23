package org.farm2.report.excel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 单 sheet 数据规格：sheet 名 + 列模型 + 数据行（Map 的 key 对应 {@link ExcelColumn#getKey()}）。
 */
public class ExcelDataSheet {

    private String sheetName;
    private List<ExcelColumn> columns = new ArrayList<>();
    private List<Map<String, Object>> rows = new ArrayList<>();

    public ExcelDataSheet() {
    }

    public ExcelDataSheet(String sheetName, List<ExcelColumn> columns, List<Map<String, Object>> rows) {
        this.sheetName = sheetName;
        this.columns = columns == null ? new ArrayList<>() : columns;
        this.rows = rows == null ? new ArrayList<>() : rows;
    }

    /** 按列模型顺序把行 Map 排平为 List 单元格，缺失键给空串。 */
    public List<List<Object>> toCellRows() {
        List<List<Object>> cellRows = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            List<Object> cells = new ArrayList<>(columns.size());
            for (ExcelColumn column : columns) {
                Object value = row == null ? null : row.get(column.getKey());
                cells.add(value == null ? "" : value);
            }
            cellRows.add(cells);
        }
        return cellRows;
    }

    public String getSheetName() {
        return sheetName;
    }

    public void setSheetName(String sheetName) {
        this.sheetName = sheetName;
    }

    public List<ExcelColumn> getColumns() {
        return columns;
    }

    public void setColumns(List<ExcelColumn> columns) {
        this.columns = columns;
    }

    public List<Map<String, Object>> getRows() {
        return rows;
    }

    public void setRows(List<Map<String, Object>> rows) {
        this.rows = rows;
    }
}
