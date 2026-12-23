/**指标管理页类型定义（R23 平权模型：指标值同构，无主值/附加之分）*/

/**选项型值(11)的单个选项：label 显示名/value 自动短码/score 默认档分可空 */
export interface IndicatorOption {
  label: string;
  value: string;
  score: number | null;
}

/**指标值（perf_ivalue；随指标整体保存；对齐后端 PerfIvalueDto） */
export interface IndicatorValueForm {
  /**值 key（小写字母开头；同指标唯一；公式第五段；新建可改、保存后锁定） */
  valuekey: string;
  name: string;
  /**3数字/11选项单选/1文本/2长文本/4日期/7附件（编码同动态表单 FormFieldType） */
  valuetype: string;
  minval?: number | null;
  maxval?: number | null;
  /**数字型小数位数（0=整数，0~6，空按默认 2；仅 3） */
  scale?: number | null;
  unit?: string | null;
  /**选项型清单（≥2 项；仅 11） */
  options?: IndicatorOption[] | null;
  /**附件型扩展名白名单（仅 7；空=全局白名单） */
  exnames?: string | null;
  /**1必填/0非必填 */
  isrequired: string;
  /**1佐证值/0计分值（R27：仅数字/选项型生效；佐证=录入留痕不参与得分） */
  isassist?: string;
  /**填写提示（纯文本≤200；评价人录入控件下方展示；全类型通用，空=不展示） */
  inputtip?: string | null;
  /**文本族长度上限（仅 1/2） */
  validlen?: number | null;
}

/**指标列表行（/query 大写列；CONTENT 大字段被后端裁剪） */
export interface IndicatorRow {
  ID: string;
  INDKEY: string;
  NAME: string;
  TARGETID: string;
  BINDNAME?: string;
  /**绑定目标层级（行加工回填，供层级色点；NONE/空串=不显示色点） */
  BINDLEVEL?: string;
  /**引用方案数（/query 行加工回填，按方案去重；无引用为 0，/byTarget 不回填） */
  REFCOUNT?: number;
  SCOREFORMULA?: string | null;
  TAGS?: string | null;
  STATE: string;
  CTIME: string;
}

/**引用方案弹窗：方案内挂接该指标的评价组（GET /{id}/refprojects 小写实体口径） */
export interface IndicatorRefGroup {
  groupid: string;
  groupname: string;
  /**组类型：2 环评组、4 共评组 */
  grouptype: string;
}

/**引用方案弹窗行：一个考核方案一行（GET /{id}/refprojects） */
export interface IndicatorRefProject {
  projectid: string;
  projectname: string;
  prokey: string;
  /**发布状态：0 草稿、1 已发布 */
  pubstate: string;
  /**挂接处数（=groups 条数） */
  gitemcount: number;
  groups: IndicatorRefGroup[];
}

/**指标表单提交体（字段小驼峰，typeIds/values 为数组，对齐后端 PerfIndicatorDto） */
export interface IndicatorFormBody {
  id?: string;
  indkey: string;
  name: string;
  targetid: string;
  /**得分公式（可空=按值得分四态；五段式 {grp.unit.item.INDKEY.VALUEKEY}） */
  scoreformula?: string | null;
  tags?: string | null;
  content?: string | null;
  note?: string | null;
  typeIds: string[];
  /**指标值（随指标同事务删旧插新，至少 1 个，数组顺序=位次） */
  values: IndicatorValueForm[];
}

/**指标详情（GET /{id}：实体小写字段 + typeIds + values） */
export type IndicatorDetail = IndicatorFormBody & {
  ctime?: string;
  etime?: string;
  state?: string;
};

/**控件预览入参（小写实体口径；列表入口由调用方从详情映射） */
export interface IndicatorPreviewData {
  name: string;
  indkey?: string;
  /**指标说明（定义信息区展示） */
  content?: string | null;
  /**得分公式（空=按值得分四态） */
  scoreformula?: string | null;
  /**指标值（一个指标渲染成一行时逐值展开为行内录入件） */
  values: IndicatorValueForm[];
}

/**分类全量扁平行（POST /api/perfitype/map） */
export interface ItypeMapRow {
  ID: string;
  PARENTID: string;
  NAME: string;
  SORTCODE: number;
}

/**左树「未分类」虚拟节点 ID（后端 PerfItypeConstants.UNCATEGORIZED_ID 同源；不落地 perf_itype） */
export const UNCATEGORIZED_ID = 'UNCATEGORIZED';

/**批量设置分类模式：APPEND 追加补缺 / REPLACE 整体重写（空分类=清空归属） */
export type BatchItypeMode = 'APPEND' | 'REPLACE';

/**批量设置分类提交体（POST /api/perfindicator/batch/itype） */
export interface BatchItypeBody {
  ids: string[];
  typeIds: string[];
  mode: BatchItypeMode;
}

/**新建指标的预填参数（R15 目标页"指标"抽屉：targetid 预填锁定；
 * 指标管理页左树选中分类时用 typeIds 预勾分类归属，用户仍可增删） */
export interface IndicatorCreateOpts {
  targetid?: string;
  targetname?: string;
  lockTarget?: boolean;
  typeIds?: string[];
}

/**
 * 由指标详情构造「新建」提交体（指标复制单行/批量共用，2026-11-19）。
 * 值槽扩展列按指标表单新建同口径处理：他型字段强制清空（后端亦有兜底）；
 * 得分公式原样保留——五段式坐标只引用他指标，自身标识不入自身公式。
 */
export const buildCopyPayload = (
  src: IndicatorDetail,
  override: { indkey: string; name: string; typeIds: string[] },
): IndicatorFormBody => ({
  indkey: override.indkey,
  name: override.name,
  targetid: src.targetid,
  scoreformula: src.scoreformula ?? null,
  tags: src.tags ?? null,
  content: src.content ?? null,
  note: src.note ?? null,
  typeIds: [...override.typeIds],
  values: (src.values || []).map((x) => ({
    valuekey: x.valuekey,
    name: x.name,
    valuetype: x.valuetype,
    minval: x.valuetype === '3' ? (x.minval ?? null) : null,
    maxval: x.valuetype === '3' ? (x.maxval ?? null) : null,
    scale: x.valuetype === '3' ? (x.scale ?? 2) : null,
    unit: x.valuetype === '3' ? (x.unit ?? null) : null,
    options: x.valuetype === '11' ? (x.options || []) : null,
    exnames: x.valuetype === '7' ? (x.exnames ?? null) : null,
    isrequired: x.isrequired,
    isassist: (x.valuetype === '3' || x.valuetype === '11') ? (x.isassist ?? '0') : '0',
    inputtip: x.inputtip ?? null,
    validlen: (x.valuetype === '1' || x.valuetype === '2') ? (x.validlen ?? null) : null,
  })),
});
