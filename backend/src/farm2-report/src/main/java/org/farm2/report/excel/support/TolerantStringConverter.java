package org.farm2.report.excel.support;

import com.alibaba.excel.converters.Converter;
import com.alibaba.excel.converters.ReadConverterContext;
import com.alibaba.excel.enums.CellDataTypeEnum;
import com.alibaba.excel.metadata.data.DataFormatData;
import com.alibaba.excel.metadata.data.ReadCellData;
import org.apache.poi.ss.usermodel.DateUtil;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 读取期"全容忍"字符串转换器：所有单元格统一输出字符串，供业务层按字段类型自行校验/转换。
 *
 * <ul>
 *   <li>文本：去首尾空白（含全角空格、BOM、零宽字符），保留内部内容；</li>
 *   <li>数字：按 BigDecimal 全精度转写，杜绝身份证号/手机号走科学计数法丢精度；</li>
 *   <li>日期形态的数字单元格（单元格自带日期格式）：转为 yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss
 *       或 HH:mm:ss 文本；业务层同时接受 yyyyMMdd / HHmmss 形态的手输文本；</li>
 *   <li>布尔：true/false；错误/空单元格：null。</li>
 * </ul>
 *
 * 注意：Excel 数字单元格本身只保留约 15 位有效数字，若用户把 18 位身份证录成数值型，
 * 在文件层精度已经丢失，任何读取器都无法恢复——模板会把此类列预置为文本格式。
 */
public class TolerantStringConverter implements Converter<String> {

    @Override
    public Class<?> supportJavaTypeKey() {
        return String.class;
    }

    @Override
    public CellDataTypeEnum supportExcelTypeKey() {
        // null = 对全部单元格类型生效，覆盖 EasyExcel 默认的分类型 String 转换器
        return null;
    }

    @Override
    public String convertToJavaData(ReadConverterContext<?> context) {
        ReadCellData<?> cell = context.getReadCellData();
        if (cell == null || cell.getType() == null) {
            return null;
        }
        switch (cell.getType()) {
            case STRING:
            case DIRECT_STRING:
            case RICH_TEXT_STRING:
                return normalize(cell.getStringValue());
            case NUMBER:
                return numberToString(cell);
            case BOOLEAN:
                return cell.getBooleanValue() == null ? null : cell.getBooleanValue().toString();
            case ERROR:
            case EMPTY:
            default:
                return null;
        }
    }

    private String numberToString(ReadCellData<?> cell) {
        BigDecimal number = cell.getOriginalNumberValue() != null
                ? cell.getOriginalNumberValue() : cell.getNumberValue();
        if (number == null) {
            return null;
        }
        DataFormatData format = cell.getDataFormatData();
        Short formatIndex = format == null ? null : format.getIndex();
        String formatString = format == null ? null : format.getFormat();
        boolean dateFormat = DateUtil.isADateFormat(formatIndex == null ? -1 : formatIndex, formatString);
        if (dateFormat) {
            Date date = DateUtil.getJavaDate(number.doubleValue());
            String pattern = chooseDatePattern(formatString);
            return new SimpleDateFormat(pattern).format(date);
        }
        // stripTrailingZeros：100.0 → "100"；toPlainString：杜绝科学计数法
        String plain = number.stripTrailingZeros().toPlainString();
        return normalize(plain);
    }

    /** 按格式串里出现的成分决定输出粒度：纯时间 / 含时分秒的日期时间 / 纯日期。
     *  只认 y（年）与 h（时）：分钟的 m 与月份的 m 无法在字符串层面可靠区分，故不作为判据。 */
    private String chooseDatePattern(String formatString) {
        String f = formatString == null ? "" : formatString.toLowerCase();
        boolean hasYear = f.contains("y");
        boolean hasHour = f.contains("h");
        if (hasHour && !hasYear) {
            return "HH:mm:ss";
        }
        if (hasHour) {
            return "yyyy-MM-dd HH:mm:ss";
        }
        return "yyyy-MM-dd";
    }

    /** 去首尾空白：普通空白、全角空格 　、BOM、零宽字符（​‌‍）。 */
    public static String normalize(String text) {
        if (text == null) {
            return null;
        }
        return text.replaceAll("[\\uFEFF\\u200B-\\u200F]", "")
                .replace('　', ' ')
                .trim();
    }
}
