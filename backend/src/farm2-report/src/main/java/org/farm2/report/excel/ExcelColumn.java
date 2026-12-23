package org.farm2.report.excel;

import java.util.ArrayList;
import java.util.List;

/**
 * Excel 列模型（代码定义列，替代人手维护 xlsx 模板）。
 *
 * <p>列由 {@link #title}（表头中文名）唯一锚定：读取时按表头名匹配列，列顺序可任意调整、
 * 中间可插列，均不影响解析；{@link #key} 是业务侧取值键（如动态档案字段 fieldkey）。</p>
 */
public class ExcelColumn {

    /** 业务键，读取结果 Map 的 key（动态档案列用 fieldkey）。 */
    private String key;

    /** 表头中文名，也是读取时的列锚点；模板表头与它逐字一致（首尾空白会被容错 trim）。 */
    private String title;

    /** 列宽（字符数），默认 18。 */
    private int width = 18;

    /** 是否必填（仅体现在模板表头批注与"填写说明"页，业务校验由调用方负责）。 */
    private boolean required = false;

    /** 表头批注/填写说明；为空时按必填/选填生成默认说明。 */
    private String comment;

    /** 下拉选项（仅模板生效）：在该列挂 Excel 数据有效性；不限制粘贴/录入其它值，业务侧仍需校验。 */
    private List<String> options = new ArrayList<>();

    public ExcelColumn() {
    }

    public ExcelColumn(String key, String title) {
        this.key = key;
        this.title = title;
    }

    public static ExcelColumn of(String key, String title) {
        return new ExcelColumn(key, title);
    }

    public ExcelColumn key(String key) {
        this.key = key;
        return this;
    }

    public ExcelColumn title(String title) {
        this.title = title;
        return this;
    }

    public ExcelColumn width(int width) {
        this.width = width;
        return this;
    }

    public ExcelColumn required() {
        this.required = true;
        return this;
    }

    public ExcelColumn required(boolean required) {
        this.required = required;
        return this;
    }

    public ExcelColumn comment(String comment) {
        this.comment = comment;
        return this;
    }

    public ExcelColumn options(List<String> options) {
        if (options != null) {
            this.options = new ArrayList<>(options);
        }
        return this;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public List<String> getOptions() {
        return options;
    }

    public void setOptions(List<String> options) {
        this.options = options;
    }
}
