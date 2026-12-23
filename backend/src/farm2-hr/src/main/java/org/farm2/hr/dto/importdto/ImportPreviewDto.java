package org.farm2.hr.dto.importdto;

import lombok.Data;
import org.farm2.report.excel.UnknownColumn;

import java.util.ArrayList;
import java.util.List;

/**
 * 员工导入预检结果（dry-run，不写库）。
 *
 * @author SPL
 */
@Data
public class ImportPreviewDto {

    /** 表头是否可用（必填列齐全、无重名）；false 时行结果无意义，要求修正模板重新上传 */
    private boolean headerValid;
    private List<String> missingRequiredTitles = new ArrayList<>();
    private List<String> duplicateTitles = new ArrayList<>();
    /** 模板多出的列（数据忽略） */
    private List<String> unknownColumns = new ArrayList<>();
    /** 档案模板版本号 */
    private String templateVersion;

    private int totalRows;
    private int newCount;
    private int updateCount;
    private int errorCount;

    private List<ImportPreviewRowDto> rows = new ArrayList<>();

    public void addUnknownColumn(UnknownColumn column) {
        unknownColumns.add(column.getTitle());
    }
}
