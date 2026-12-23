package org.farm2.aiflow.app.paras.model;

import lombok.Data;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 用来描述一个前台的参数规格，最终将传到前台用来构造一个表单，比如：保存RAG中知识分片器的参数
 */
@Data
public class JsonParamFieldModel implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 字段唯一标识 (Key)
     * 对应最终提交 JSON 中的 key，例如："chunk_size"
     */
    private String key;

    /**
     * 字段标签/名称 (Label)
     * 前端显示的文字，例如："分片大小"
     */
    private String label;

    /**
     * 字段类型 (Type)
     * 枚举值参考下方的 ParamType
     * 例如：TEXT, NUMBER, SELECT, SWITCH, TEXTAREA, RADIO
     */
    private JsonParamFieldType type;

    /**
     * 默认值
     * 可以是字符串、数字或布尔值，建议统一用 Object 接收，前端自行转换
     */
    private Object defaultValue;

    /**
     * 是否必填
     */
    private Boolean required = true;

    /**
     * 提示信息/描述
     * 前端显示在 label 旁边的小问号提示，例如："建议设置为 512-1024"
     */
    private String placeholder;


    /**
     * 可选项列表 (仅当 type 为 SELECT, RADIO, CHECKBOX 时有效)
     * 结构示例：[{"label": "按字符", "value": "char"}, {"label": "按段落", "value": "para"}]
     */
    private List<JsonParamOption> options;

    /**
     * "空值=全量"语义声明（仅 CHECKBOX 有意义）：true 时前端做双向归一化——
     * 存储空值界面全部打勾、全部勾选按空数组落库（新注册选项自动可用）。
     * 缺省/false=不做该映射（如 quote_fields 的"空"=默认字段集而非全量，映射会撒谎——审查 F1）。
     */
    private Boolean emptyMeansAll;

    /**
     * 是否禁用
     */
    private Boolean disabled;

    /**
     * 字段排序权重
     */
    private Integer order;

    public JsonParamFieldModel addRequired(boolean required) {
        this.required = required;
        return this;
    }

    // --- 便捷构建方法 (Builder 模式简化版) ---

    public static JsonParamFieldModel getInstance(String key, String label, JsonParamFieldType type, Object defaultValue) {
        JsonParamFieldModel model = new JsonParamFieldModel();
        model.key = key;
        model.label = label;
        model.type = type;
        model.defaultValue = defaultValue;
        return model;
    }


    public static JsonParamFieldModel getInstance(String key, String label, JsonParamFieldType type, Object defaultValue, List<JsonParamOption> options) {
        JsonParamFieldModel model = new JsonParamFieldModel();
        model.key = key;
        model.label = label;
        model.type = type;
        model.defaultValue = defaultValue;
        model.options = options;
        return model;
    }

    public static JsonParamFieldModel getInstance(String key, String label, JsonParamFieldType type, Object defaultValue, String placeholder) {
        JsonParamFieldModel model = new JsonParamFieldModel();
        model.key = key;
        model.label = label;
        model.type = type;
        model.defaultValue = defaultValue;
        model.placeholder = placeholder;
        return model;
    }


    public static boolean isBlank(Object clientIdObj) {
        return clientIdObj == null || "".equals(clientIdObj) || "NONE".equals(clientIdObj);
    }
}


