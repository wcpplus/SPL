/**
 * 参数字段类型枚举(自定义表单中的字段定义)
 * 对应 Java: org.farm2.aiflow.app.paras.enums.JsonParamFieldType
 */
export type JsonParamFieldType =
  | "TEXT"
  | "NUMBER"
  | "SELECT"
  | "SWITCH"
  | "TEXTAREA"
  | "RADIO"
  | "CHECKBOX"
  | "DATE"
  | "TIME"
  | "PASSWORD"
  | "CHAT_MODEL_LLM"
  | "EMBEDDING_MODEL_LLM"
  | "KNOW_TYPES"   // 知识分类多选，值为分类ID的JSON数组
  | "KNOW_TAGS";   // 知识标签多选，值为标签 tagkey 的JSON数组

/**
 * 可选项结构
 * 对应 Java 注释中的示例：[{"label": "按字符", "value": "char"}, ...]
 * 注意：如果后端 Java 字段确实是 List<String>，请将此类型改为 string[]
 */
export interface JsonParamOption {
  label: string;
  value: string | number | boolean;
  /**
   * 可选的详细说明（纯界面展示）：存在时 CHECKBOX 选项行尾显示 ⓘ 图标，点击弹层查看。
   * 对应 Java: JsonParamOption.note（如 Agent 工具复选项的完整能力描述）
   */
  note?: string;
}

/**
 * 参数规格模型
 * 对应 Java: org.farm2.aiflow.app.paras.model.JsonParamFieldModel
 * 用途：描述前台参数规格，用于动态构造表单
 */
export interface JsonParamFieldModel {
  /**
   * 字段唯一标识 (Key)
   * 对应最终提交 JSON 中的 key，例如："chunk_size"
   */
  key: string;

  /**
   * 字段标签/名称 (Label)
   * 前端显示的文字，例如："分片大小"
   */
  label: string;

  /**
   * 字段类型
   */
  type: JsonParamFieldType;

  /**
   * 默认值
   * 可以是字符串、数字或布尔值
   */
  defaultValue?: string | number | boolean | null;

  /**
   * 是否必填
   */
  required?: boolean;

  /**
   * 提示信息/描述
   * 前端显示在 label 旁边的小问号提示
   */
  placeholder?: string;

  /**
   * 可选项列表
   * 仅当 type 为 SELECT, RADIO, CHECKBOX 时有效
   */
  options?: JsonParamOption[] | string[];

  /**
   * "空值=全量"语义声明（仅 CHECKBOX）：true 时做双向归一化（空值全勾/全选存空），
   * 缺省=false 不映射（如 quote_fields 的"空"=默认字段集而非全量）。对应 Java 同名字段
   */
  emptyMeansAll?: boolean;

  /**
   * 是否禁用
   */
  disabled?: boolean;

  /**
   * 字段排序权重
   */
  order?: number;
}
