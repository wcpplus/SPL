package org.farm2.report.excel.support;

import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.metadata.data.ReadCellData;
import com.alibaba.excel.read.listener.ReadListener;
import com.alibaba.excel.read.metadata.holder.ReadSheetHolder;
import org.farm2.report.excel.ExcelColumn;
import org.farm2.report.excel.ExcelReadResult;
import org.farm2.report.excel.ParsedExcelRow;
import org.farm2.report.excel.UnknownColumn;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按表头中文名绑定列模型的 SAX 读取监听器：
 * 列顺序任意、允许插列（未知列忽略并回报）、缺列按必填/选填分类回报、表头重名判致命；
 * 全空白行跳过。单元格值已由 {@link TolerantStringConverter} 统一转成全精度字符串。
 */
public class HeaderBoundReadListener implements ReadListener<Map<Integer, String>> {

    private final List<ExcelColumn> columns;
    private final ExcelReadResult result = new ExcelReadResult();

    /** 物理列序号 → 规范化后的表头名。 */
    private final Map<Integer, String> headerIndex = new HashMap<>();
    /** 列模型 title → 物理列序号（表头核对后填充）。 */
    private final Map<String, Integer> titleToColumnIndex = new HashMap<>();
    private boolean headerResolved = false;

    public HeaderBoundReadListener(List<ExcelColumn> columns) {
        this.columns = columns;
    }

    public ExcelReadResult getResult() {
        return result;
    }

    @Override
    public void invokeHead(Map<Integer, ReadCellData<?>> headMap, AnalysisContext context) {
        if (result.getSheetName() == null) {
            ReadSheetHolder sheetHolder = context.readSheetHolder();
            result.setSheetName(sheetHolder.getReadSheet().getSheetName());
        }
        for (Map.Entry<Integer, ReadCellData<?>> entry : headMap.entrySet()) {
            String title = headTitle(entry.getValue());
            if (title != null && !title.isEmpty()) {
                headerIndex.put(entry.getKey(), title);
            }
        }
    }

    @Override
    public void invoke(Map<Integer, String> row, AnalysisContext context) {
        if (!headerResolved) {
            resolveHeader();
        }
        int rowNo = context.readRowHolder().getRowIndex() + 1;
        ParsedExcelRow parsed = new ParsedExcelRow(rowNo);
        boolean hasValue = false;
        for (ExcelColumn column : columns) {
            Integer index = titleToColumnIndex.get(column.getTitle());
            String value = null;
            if (index != null) {
                value = TolerantStringConverter.normalize(row.get(index));
            }
            parsed.getValues().put(column.getKey(), value);
            if (value != null && !value.isEmpty()) {
                hasValue = true;
            }
        }
        if (hasValue) {
            result.getRows().add(parsed);
        }
    }

    @Override
    public void doAfterAllAnalysed(AnalysisContext context) {
        if (!headerResolved) {
            resolveHeader();
        }
    }

    private void resolveHeader() {
        headerResolved = true;
        Set<String> expectedTitles = new HashSet<>();
        for (ExcelColumn column : columns) {
            //列模型自身重名=代码错误，直接判歧义（两列会绑到同一物理列）
            if (!expectedTitles.add(column.getTitle())
                    && !result.getDuplicateTitles().contains(column.getTitle())) {
                result.getDuplicateTitles().add(column.getTitle());
            }
        }
        // 重名表头：列归属有歧义，致命
        Map<String, Integer> titleCount = new HashMap<>();
        for (String title : headerIndex.values()) {
            titleCount.merge(title, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> entry : titleCount.entrySet()) {
            if (entry.getValue() > 1) {
                result.getDuplicateTitles().add(entry.getKey());
            }
        }
        // 期望列 → 物理序号；缺失按必填/选填分类
        for (ExcelColumn column : columns) {
            Integer index = null;
            for (Map.Entry<Integer, String> entry : headerIndex.entrySet()) {
                if (column.getTitle().equals(entry.getValue())) {
                    index = entry.getKey();
                    break;
                }
            }
            if (index == null) {
                if (column.isRequired()) {
                    result.getMissingRequiredTitles().add(column.getTitle());
                } else {
                    result.getMissingOptionalTitles().add(column.getTitle());
                }
            } else {
                titleToColumnIndex.put(column.getTitle(), index);
            }
        }
        // 多余列：忽略数据，仅提示
        for (Map.Entry<Integer, String> entry : headerIndex.entrySet()) {
            if (!expectedTitles.contains(entry.getValue())) {
                result.getUnknownColumns().add(new UnknownColumn(entry.getKey(), entry.getValue()));
            }
        }
    }

    /** 表头单元格一般是文本；容忍数字表头。 */
    private String headTitle(ReadCellData<?> cell) {
        if (cell == null || cell.getType() == null) {
            return null;
        }
        switch (cell.getType()) {
            case STRING:
            case DIRECT_STRING:
            case RICH_TEXT_STRING:
                return TolerantStringConverter.normalize(cell.getStringValue());
            case NUMBER:
                BigDecimal number = cell.getOriginalNumberValue() != null
                        ? cell.getOriginalNumberValue() : cell.getNumberValue();
                return number == null ? null : TolerantStringConverter.normalize(number.stripTrailingZeros().toPlainString());
            default:
                return null;
        }
    }
}
