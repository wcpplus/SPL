package org.farm2.report.excel;

import java.util.ArrayList;
import java.util.List;

/**
 * Excel 读取结果：表头核对结论 + 数据行。
 *
 * <p>表头三层结论：</p>
 * <ul>
 *   <li>{@link #missingRequiredTitles} 必填列缺失（致命，调用方不应入库）；</li>
 *   <li>{@link #missingOptionalTitles} 选填列缺失（允许，对应字段按空处理）；</li>
 *   <li>{@link #unknownColumns} 多出的列（忽略其数据，仅提示）；</li>
 *   <li>{@link #duplicateTitles} 表头重名（致命，列归属有歧义）。</li>
 * </ul>
 */
public class ExcelReadResult {

    private String sheetName;
    private final List<String> missingRequiredTitles = new ArrayList<>();
    private final List<String> missingOptionalTitles = new ArrayList<>();
    private final List<UnknownColumn> unknownColumns = new ArrayList<>();
    private final List<String> duplicateTitles = new ArrayList<>();
    private final List<ParsedExcelRow> rows = new ArrayList<>();

    /** 表头是否可用：必填列齐全且无重名。 */
    public boolean isHeaderValid() {
        return missingRequiredTitles.isEmpty() && duplicateTitles.isEmpty();
    }

    public boolean hasUnknownColumns() {
        return !unknownColumns.isEmpty();
    }

    public String getSheetName() {
        return sheetName;
    }

    public void setSheetName(String sheetName) {
        this.sheetName = sheetName;
    }

    public List<String> getMissingRequiredTitles() {
        return missingRequiredTitles;
    }

    public List<String> getMissingOptionalTitles() {
        return missingOptionalTitles;
    }

    public List<UnknownColumn> getUnknownColumns() {
        return unknownColumns;
    }

    public List<String> getDuplicateTitles() {
        return duplicateTitles;
    }

    public List<ParsedExcelRow> getRows() {
        return rows;
    }
}
