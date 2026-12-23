package org.farm2.report.excel;

/**
 * 表头中存在、但列模型未声明的列（不阻断解析，数据忽略，仅提示用户该列不会被处理）。
 */
public class UnknownColumn {

    /** 0 基列序号。 */
    private final int columnIndex;
    private final String title;

    public UnknownColumn(int columnIndex, String title) {
        this.columnIndex = columnIndex;
        this.title = title;
    }

    public int getColumnIndex() {
        return columnIndex;
    }

    public String getTitle() {
        return title;
    }
}
