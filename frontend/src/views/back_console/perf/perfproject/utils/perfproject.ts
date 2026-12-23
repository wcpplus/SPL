/**考核项目（P2-F1）页面类型与字典*/
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';

/**等次清单项（GRADEJSON.grades 元素）*/
/**档字典项（P3-F5 换代：档本身无分数线，分界全在分档树 gradeTree 上）*/
export interface GradeItem {
  key: string;
  name: string;
  color: string | null;
  sort: number;
}

/**分档树 v2（R41 验收重构·用户模型）：规则三分 分数归类 score/排序归类 rank/条件归类 condition
 * （均为容器，children=分支数组）+ 定档叶 leaf（纯选档位，流入即定档）；
 * 分支=归类下的一个"入口"（分数区间/名额/条件），分支里挂 定档 或 再挂一条规则——无限递归。*/
/**编辑态规则节点（同 GradeTreeNode，type 允许 undefined=空组；保存闸拦）*/
export type DraftGradeNode = {
  type?: 'score' | 'rank' | 'condition' | 'leaf';
  gradeKey?: string;
  quotaBase?: 'roster' | 'pool';
  children?: GradeBranch[];
};

export interface GradeTreeNode {
  type: 'score' | 'rank' | 'condition' | 'leaf';
  /**leaf：终档 key（须在档字典）*/
  gradeKey?: string;
  /**rank：配额基数 roster 分段 R0（默认）/pool 池内*/
  quotaBase?: 'roster' | 'pool';
  /**规则节点的分支列表（leaf 恒无）*/
  children?: GradeBranch[];
}

/**归类规则下的分支（一个入口）：按所属规则类型带 range/slot/expr 其一，
 *  node=挂的内容（定档叶 或 嵌套规则）*/
export interface GradeBranch {
  /**score 分支：区间 [lo,hi) 左闭右开（null=无界；分支按分值从低到高不重叠，留口合法）*/
  range?: [number | null, number | null];
  /**rank 分支：名额（比例/末位/兜底）*/
  slot?: GradeSlot;
  /**rank 分支：名额资格（可选，不满足者跳过此名额向下流）*/
  qualExpr?: string;
  /**condition 分支：条件表达式（按分支序首匹配）*/
  expr?: string;
  /**分支内容：定档叶 或 嵌套规则（二选一）；null=未挂等次的前端编辑态（保存闸拦）*/
  node: GradeTreeNode | null;
}

/**rank 名额：ratio 比例（maxRatio 字面量）/last 末位 n 名/rest 兜底*/
export interface GradeSlot {
  type: 'ratio' | 'last' | 'rest';
  maxRatio?: number;
  n?: number;
}

/**GRADEJSON 信封（P3-F5 换代：档字典+分档树；旧分数线键随信封换代废除；
 *  R42：smallSample 小样本挂起/并段已移除——"人数少上会"由条件分支 {roster_size}<=N 挂待定档表达）*/
export interface GradeEnvelope {
  grades: GradeItem[];
  /**分布范围：1全体/2机构/3岗位/4机构×岗位；树在每分段内独立执行（R42：3 名义职等，
   *  当前按岗位分段，P5 接岗位→职等映射）*/
  distScope: string | null;
  /**根层子节点有序数组（根隐式=分段 R0）*/
  gradeTree: GradeTreeNode[];
  /**比例名额取整（R43）：HALF_UP 四舍五入（默认）/CEILING 向上（不足1按1）/FLOOR 向下（严格不超）*/
  rounding: { quota: 'HALF_UP' | 'CEILING' | 'FLOOR' } | null;
  /**分段机构（仅 distScope=2/4：显式多选、互不为祖先；段成员=机构子树所有人）*/
  segmentOrgs?: { id: string; name: string; treecode: string }[];
}

/**R47 算分留痕：单节点（指标/票/单元/组）本次求值的可审计过程*/
export interface CalcTraceMember {
  name: string;
  /**变量坐标原文（如 {grp.g005.total}），非公式机制可空*/
  token?: string | null;
  value: number | null;
  /**百分制权重；无权重语义为 null*/
  weight?: number | null;
  /**true=引用存在但本次未出分/缺失*/
  missing: boolean;
}
export interface CalcTraceStep {
  /**aggregate/init/coef/rule_setto/rule_add/clamp_min/clamp_max/round*/
  act: string;
  text: string;
  before?: number | null;
  after?: number | null;
}
export interface CalcTrace {
  /**item 指标项 / ticket 样本票 / unit 评价单元 / group 分组*/
  stage: 'item' | 'ticket' | 'unit' | 'group';
  groupId?: string | null;
  unitId?: string | null;
  /**票在单元内序号（0 起；ticket/item 有值）*/
  seq?: number | null;
  gitemId?: string | null;
  mechanism: string;
  mechanismName: string;
  /**公式原文（公式类机制）*/
  formula?: string | null;
  /**实例化公式：占位符替换实际值，缺失显〈未出分〉；执行失败也产出*/
  formulaBound?: string | null;
  /**非公式机制的原始公式（变量坐标形式）；单元层=数学定义式*/
  formulaTemplate?: string | null;
  /**引擎生成算式（非公式机制，代入本次取值，如 (80×60+90×40)÷100=84）*/
  expression?: string | null;
  members?: CalcTraceMember[];
  steps?: CalcTraceStep[];
  notes?: string[];
  score?: number | null;
}

/**trygrade 逐人定档结果（POST /api/perfproject/{id}/trygrade 响应行，F4）*/
export interface TryGradePerson {
  objkey: string;
  totalScore: number | null;
  /**R46：根组非公式聚合自动乘入总分的系数；null=未自动乘（公式模式或系数=1）*/
  coefApplied?: number | null;
  /**R47：算分留痕（整树不过滤），得分树点分数下钻*/
  traces?: CalcTrace[];
  computable: boolean;
  pendingReason: string | null;
  exempttype: string | null;
  resigned: boolean;
  orgid: string | null;
  postid: string | null;
  segmentKey: string | null;
  rankNo: number | null;
  rosterSize: number | null;
  finalGrade: string | null;
  /**事件降级双值：事件函数恒假重跑得到的档（R6）*/
  gradeByScoreOnly: string | null;
  /**在 R0 内但树未承接（区间缺口/条件穷尽/无兜底）*/
  notEntered: boolean;
  notEnteredPath: string[] | null;
  /**F6b 定档时间线（动作序列；非 R0 为 null）；段级名额台账见 TryGradeResult.segments*/
  timeline: GradeTimelineStep[] | null;
  warnings: { code: string; message: string }[];
}

export interface GradeTimelineStep {
  nodePath: string;
  /**ENTER/RATIO_KEEP/RATIO_PRESS/RATIO_ZERO/LAST_DROP/QUAL_SKIP/TIED_OVERFLOW/TIED_LAST*/
  action: string;
  fromGrade: string | null;
  toGrade: string | null;
  reason: string | null;
  /**RATIO_ZERO 的结构化名额证据，供共享时间线还原比例×人数=0名额白话*/
  quotaEvidence?: {
    gradeKey: string | null;
    ratio: number;
    base: number;
    rounding: 'HALF_UP' | 'CEILING' | 'FLOOR' | string;
    quota: number;
  } | null;
}

export interface GradeQuotaRow {
  nodePath: string;
  gradeKey: string | null;
  /**名额类型：ratio 比例/last 末位/rest 兜底（R43：rest 也出账）*/
  slotType: 'ratio' | 'last' | 'rest' | string;
  quotaBase: string | null;
  /**名额数；rest 兜底名额无上限=null*/
  quota: number | null;
  actual: number;
  tiedOverflow: boolean;
}

/**F6b 段视图（trygrade 响应 segments 行：段名已做机构/岗位中文解析）*/
export interface GradeSegmentView {
  /**段键：ALL / 机构ID / 岗位ID / 机构ID|岗位ID*/
  key: string;
  name: string;
  /**本段 R0 冻结人头*/
  rosterSize: number;
  /**本段最终入档人数*/
  entered: number;
  /**排序名额台账（纯分数线方案为 []）*/
  quotaRows: GradeQuotaRow[];
}

/**trygrade 响应*/
export interface TryGradeResult {
  tdataId: string;
  setName: string;
  distScope: string;
  /**R43 比例名额取整口径（台账标注）：HALF_UP/CEILING/FLOOR*/
  quotaRounding?: 'HALF_UP' | 'CEILING' | 'FLOOR';
  /**R43 分档树实际引用到的档 key（段台账区分"0 人"与"规则未引用"）*/
  usedGradeKeys?: string[];
  grades: { key: string; name: string; color: string | null }[];
  /**F6b 实际跑出的段视图（配置了但 R0=0 的段不出现；key 与逐人 segmentKey 同值）*/
  segments?: GradeSegmentView[];
  persons: TryGradePerson[];
  warnings: { code: string; message: string }[];
}

/**项目抽屉表单（小驼峰，对齐后端实体/DTO）*/
export interface ProjectForm {
  id?: string;
  prokey: string;
  name: string;
  categoryid: string;
  /**考核范围（P4-F1 三维化：{posts,orgs,roles}，空对象=全员；旧裸数组由 parseScope 兼容）*/
  postscope: ScopeJson;
  cycletype: string;
  /**周期锚点（P2-19）：周=1~7/月=1~31/季半年年=MM-dd；null=默认锚；不定期恒 null*/
  cycleanchor: string | null;
  nograde: string;
  needconfirm: string;
  /**F1b 上级复核二级开关：1=本人+上级双签，0=仅本人确认；空=默认 1（仅总开关开启时有意义）*/
  needmgrconfirm?: string;
  /**目标确认期限（工作日 -365~365；null=不限期；R40 起配置在周期定义窗）*/
  confirmdays?: number | null;
  grades: GradeItem[];
  distScope: string;
  publishdays: number;
  appealdays: number;
  note: string;
}

/**列表行（DataResult 大写列；CATEGORYNAME 为后端行加工）*/
export interface ProjectRow {
  ID: string;
  NAME: string;
  PROKEY: string;
  CATEGORYID: string;
  CATEGORYNAME: string;
  CYCLETYPE: string;
  NOGRADE: string;
  /**发布状态：0 草稿、1 已发布（PUB-1，仅已发布可启动周期）*/
  PUBSTATE: string;
  CTIME: string;
}

/**项目详情（GET /{id} 实体 JSON 小驼峰）*/
export interface ProjectDetail {
  id: string;
  prokey: string;
  name: string;
  categoryid: string;
  postscope: string | null;
  cycletype: string;
  cycleanchor: string | null;
  nograde: string;
  needconfirm: string;
  /**F1b 上级复核二级开关：1=双签，0=仅本人；缺省按 1（后端归一：总开关关时强制回 1）*/
  needmgrconfirm?: string;
  /**目标确认期限（工作日 -365~365；负=周期开始前、0=起始日当天截止；null=不限期；R40 起配置在周期定义窗）*/
  confirmdays: number | null;
  gradejson: string | null;
  publishdays: number;
  appealdays: number;
  note: string | null;
  /** R4F：0不自动安排/1按冻结直接上级/2统一指定人员 */
  interviewmode?: string;
  interviewkey?: string | null;
  interviewname?: string | null;
  warnjson?: string | null;
  /**发布状态：0 草稿、1 已发布（PUB-1；只经 publish/unpublish 端点变更，新建/编辑入参不带）*/
  pubstate?: string;
}

/**发布状态字典（PUB-1：0 草稿/1 已发布）*/
export const PUBSTATE_DRAFT = '0';
export const PUBSTATE_PUBLISHED = '1';
export const PUBSTATE_MAP: Record<string, { label: string; type: 'info' | 'primary' }> = {
  [PUBSTATE_DRAFT]: { label: '草稿', type: 'info' },
  [PUBSTATE_PUBLISHED]: { label: '已发布', type: 'primary' },
};

/**F5 解析项目催办配置：WARNJSON → 提前自然日数，坏数据/未配置/0 均返 null（不催）*/
export const parseRemindDays = (warnjson?: string | null): number | null => {
  if (!warnjson) { return null; }
  try {
    const n = JSON.parse(warnjson)?.windowRemindDays;
    return typeof n === 'number' && n > 0 ? n : null;
  } catch {
    return null;
  }
};

/**分组实体（perf_group，/design groups 元素小驼峰）*/
export interface GroupNode {
  id: string;
  projectid: string;
  parentid: string;
  treecode: string;
  sortcode: number;
  grpkey: string;
  name: string;
  /**1聚合组、2评价组；根组恒 1*/
  grouptype: string;
  /**在父聚合组眼中的权重（%）；根组恒 null*/
  weight: number | null;
  maxscore: number | null;
  /**正向加减分累计上限（R5/F3 ⑦VETO；null=不限；面板暂无输入，保存走持久态携带防误清）*/
  /**组下限分（R43）：0=最低0分；负数=允许组分扣到该分（扣分业务）*/
  minscore: number;
  capplus: number | null;
  /**负向加减分累计上限（绝对值；R5/F3；null=不限）*/
  capminus: number | null;
  initscore: number | null;
  /**下级汇总（P2-16）：weighted_sum 权重加权和（默认）/avg 取平均/sum 累加/formula 公式（F5）。
   *  P4-F0 起票内汇总 ITEMAGG/FORMULAITEM 已下沉到 UnitNode */
  childaggr: string;
  /**只读他组 GRPKEY JSON 数组串（仅评价组；F4 起可编辑；F2c-2 评价窗口已下沉 UnitNode.windjson）*/
  refgroups: string | null;
  /**单元/子组/引用汇总公式（F5：childaggr=formula 时生效；评价组=单元汇总、聚合组=子组汇总、引用组=引用行汇总）*/
  formula: string | null;
  /**外部参数声明 JSON 串（F5，仅评价组；项目级命名空间）*/
  paramjson: string | null;
}

/**
 * 只读引用视图（评价组 REFGROUPS 的前端解析结果，R51）：
 * 测试录入窗按此拉取被引组同被评人的 groupdata 做只读挂载；不参与本组保存与算分。
 */
export interface RefGroupView {
  /**被引组 PERF_GROUP.ID（拉 groupdata 用） */
  groupId: string;
  /**被引组标识键（REFGROUPS 数组元素） */
  grpkey: string;
  name: string;
  /**1 聚合组/2 评价组/3 引用组 */
  grouptype: string;
  /**被引组自己的评分单元（票内单元名解析） */
  units: UnitNode[];
  /**被引组自己的挂接指标（值宇宙/单位/选项映射） */
  gitems: GitemNode[];
  /**引用组（grouptype=3）的引用项目行定义；其余组型为空 */
  refLines?: { prokey: string; name: string; instaggr: string }[];
}

/**引用参数声明（PARAMJSON 元素，F5；2026-10-29 交互对齐引用组：key 自动=被引项目 PROKEY）*/
export interface ParamDecl {
  /**参数 key（=被引项目 PROKEY，自动派生） */
  key: string;
  /**被引项目 PROKEY */
  prokey: string;
  /**被引项目 ID（=本组项目 ID 时语义=本人历史周期） */
  refprojectid: string;
  /**实例聚合 avg/sum/last/max/min */
  instaggr: string;
  /**实例缺失 skip/zero/block */
  missingpolicy: string;
}

/**评分单元实体（perf_eunit，/design units 元素小驼峰；F3）*/
export interface UnitNode {
  id: string;
  projectid: string;
  groupid: string;
  unitkey: string;
  name: string;
  /**评价人解析型 1~7（EVAL_TYPE）*/
  evaltype: string;
  /**七型结构 JSON 串；1/2 为 "NONE"*/
  evalref: string;
  /**解析失败降级 1/2/3（FAILSAFE）*/
  failsafe: string;
  /**只读他单元 UNITKEY JSON 数组串*/
  showunits: string | null;
  /**单元内聚合 avg/trimmean/median/count_ratio*/
  unitaggr: string;
  /**票内汇总（P4-F0 从组下沉：多指标→本单元一张票）weighted_sum/avg/sum/formula；默认 weighted_sum*/
  itemagg: string;
  /**指标汇总公式（P4-F0 从组下沉：itemagg=formula 时生效；变量 {ind.key}/{param.key}/{sheet.coef}）*/
  formulaItem: string | null;
  /**匿名 1/0*/
  anonymous: string;
  /**单元权重（%），下级汇总=加权综合时生效；null=未配（按0+warning），单单元组默认100*/
  weight: number | null;
  /**字段级共填 {gitemId:{values[]}}=本单元填写宇宙（F4b）；null=独立填写全值可评*/
  ratablejson: string | null;
  /**回显字段（P4-echo）{gitemId:{values[]}}=只读看前排（全类型，与 ratablejson 独立可重叠）；null=无*/
  showvaluejson: string | null;
  /**锁行（P4-echo）1=动态指标禁增删行，仅回显行；0/空=不锁*/
  showrowlock: string | null;
  /**评价窗口（F2c-1 从评价组下沉）：{"start":"D-5","end":"D+10"}；null=不配窗，管理员运行期手动建窗*/
  windjson: string | null;
  sortcode: number;
}

/**3 上级岗位 / 4 上级职务 EVALREF 元素*/
export interface RefIdName {
  id: string;
  name: string;
}
/**6 360评价人组 EVALREF（P4-F1：引用项目级 perf_rater_group）*/
export interface RefRaterGroup {
  raterGroupId: string;
  /**组名冗余（快照可读性；存在性以后端按 id 勾稽为准）*/
  name: string;
}

/**360 评价人组（perf_rater_group，项目级资源；2026-11-04 收敛：N+最少有效票两参数）*/
export interface RaterGroupNode {
  id: string;
  projectid: string;
  name: string;
  /**候选范围 JSON 串：{posts,orgs,roles,users} 四维并集*/
  scopejson: string;
  /**圈人模式：1直接发卷、2HR圈定*/
  pickmode: string;
  /**评价人数 N：空=全员；候选>N 确定性随机取 N；HR圈定为建议人数*/
  ratercount: number | null;
  /**最少有效票（算分闸，空=不限；给值 ≤N）*/
  minrater: number | null;
  note?: string | null;
  sortcode: number;
}

/**范围三维+指定人（POSTSCOPE 无 users；360 组 SCOPEJSON 有）*/
export interface ScopeJson {
  posts?: RefIdName[];
  orgs?: RefIdName[];
  roles?: RefIdName[];
  users?: string[];
}

/**指标值视图（/design 与 /perfgitem/{id}/detail 合并的 values 元素）*/
export interface GitemValueView {
  valuekey: string;
  name: string;
  /**3数字/11选项单选/1文本/2长文本/4日期/7附件*/
  valuetype: string;
  /**数字型小数位（0=整数）；其他型 null*/
  scale: number | null;
  minval: number | null;
  maxval: number | null;
  unit: string | null;
  /**选项型清单 JSON 串（其他型 null；F4b 档分配置用）*/
  options: string | null;
  /**1佐证值（不参与得分）、0/空=计分值；纯收集组判定用，与引擎 hasScorableItem 同口径*/
  isassist?: string | null;
  /**1必填、0非必填（指标定义卡回显用）*/
  isrequired?: string;
  /**填写提示（指标定义卡回显用）*/
  inputtip?: string | null;
}

/**指标定义完整回显（/perfgitem/{id}/detail 的 indicator 字段；新建态由指标详情组装同构）*/
export interface IndicatorProfile {
  scoreformula: string | null;
  tags: string | null;
  content: string | null;
  note: string | null;
  targetid: string | null;
  targetname: string | null;
}

/**挂接指标实体+合并字段（perf_gitem，/design gitems 元素小驼峰；F4）*/
export interface GitemNode {
  id: string;
  projectid: string;
  groupid: string;
  indid: string;
  /**组内权重（%）；null=未配（按0+warning）*/
  weight: number | null;
  /**动态加行 1/0*/
  dynamicadd: string;
  /**动态行聚合 sum/avg/max/min；dynamicadd=0 时 null*/
  aggrfunc: string | null;
  /**三级目标值 {valuekey:{base,target,stretch}} JSON 串*/
  targetjson: string | null;
  mapjson: string | null;
  veto: string;
  vetojson: string | null;
  /**R13 挂接级得分公式覆盖（空/null=用指标库公式；/design 另带 indicatorScoreformula 指标库原值）*/
  scoreformula?: string | null;
  sortcode: number;
  /**合并字段：指标标识/名称/值定义（面板卡片快照；开窗鲜活比对走 /detail）*/
  indkey: string;
  indname: string;
  values: GitemValueView[];
}

/**三级目标值单值档（TARGETJSON 值元素；三档均可空）*/
export interface TargetTriple {
  base: number | null;
  target: number | null;
  stretch: number | null;
}

/**档分覆盖单选项档（MAPJSON {valuekey:{opt:{score,bars}}} 的档元素；score 必填可负，bars 可空）*/
export interface MapOptOverride {
  score: number | null;
  bars: string | null;
}

/**跨级加减分规则（VETOJSON，2026-10-29 拍板由"否决权"泛化）*/
export interface VetoConf {
  /**触发器：option=选中档即触发；number=录入值落入 [min,max] 闭区间触发（空端=不限） */
  trigger: {
    type: 'option' | 'number';
    valueKey: string;
    optValue?: string;
    min?: number | null;
    max?: number | null;
  };
  /**review=false 时必填；scope=祖先链组 ID；op=add 正加负减≠0 / setto 置为固定分；纯打标（review=true）时可空 */
  action: { scope: string; op: string; value: number } | null;
  /**仅打标转人工审议（不自动执行） */
  review: boolean;
}

/**跨级加减分作用域链元素（挂接所在组→…→根组=总分；设计器上溯构造传配置抽屉）*/
export interface ScopeChainItem {
  id: string;
  name: string;
  /**组上限分（null=不限；setto 前台提示用） */
  maxscore: number | null;
}

/**字段级共填单挂接条目（RATABLEJSON {gitemId:{values[]}} 的元素；
 *  2026-11-03 起回显归单元级 SHOWUNITS，echo 字段已废弃，解析旧串时忽略）*/
export interface RatableEntry {
  /**本单元可填值子集（空=纯回显只看不填） */
  values: string[];
}

/**解析 RATABLEJSON 存储串（损坏/空返回空对象；键=gitemId；旧 echo 键忽略） */
export const parseRatablejson = (raw: string | null | undefined): Record<string, RatableEntry> => {
  if (!raw || !raw.trim().startsWith('{')) { return {}; }
  try {
    const o = JSON.parse(raw) as Record<string, Partial<{ echo: boolean; values: string[] }>>;
    const out: Record<string, RatableEntry> = {};
    for (const [k, v] of Object.entries(o)) {
      out[k] = { values: Array.isArray(v?.values) ? v!.values! : [] };
    }
    return out;
  } catch {
    return {};
  }
};

/*-------------------------------- 评价窗口（F2c-1 从评价组下沉到评价人单元） --------------------------------*/

/** 窗口偏移单格校验：支持正负整数（相对考核结束日的天数） */
const WIND_OFFSET_RE = /^[+-]?\d+$/;

/**
 * 评价窗口编辑态（正负整数两格）→ 存储串 {"start":"D±N","end":"D±N"}。
 * 两端同空=不配窗（返回空串，提交后后端归一 NULL）；只填一格/非整数/起晚于止返回 null（调用方提示）。
 * 与后端 PerfWindowDependencyValidator.normalizeWindjson 同口径。
 */
export const buildWindjson = (startRaw: string, endRaw: string): string | null => {
  const toD = (v: string): string | null => {
    if (!WIND_OFFSET_RE.test(v)) { return null; }
    const n = Number(v);
    return n < 0 ? `D${n}` : `D+${n}`;
  };
  const ws = startRaw.trim();
  const we = endRaw.trim();
  if (!ws && !we) { return ''; }
  const start = toD(ws);
  const end = toD(we);
  if (!start || !end) { return null; }
  if (Number(ws) > Number(we)) { return null; }
  return JSON.stringify({ start, end });
};

/** 存储串 → 编辑态两格（剥 D 前缀显示正负整数；损坏/空回两空格） */
export const parseWindjson = (raw: string | null | undefined): { start: string; end: string } => {
  const empty = { start: '', end: '' };
  if (!raw) { return empty; }
  try {
    const w = JSON.parse(raw) as { start?: string; end?: string };
    return {
      start: (w.start || '').replace(/^D\+?/, ''),
      end: (w.end || '').replace(/^D\+?/, ''),
    };
  } catch {
    return empty;
  }
};

/** 单个偏移量人话：0=结束日当天；负=结束前 N 天；正=结束后 N 天 */
export const windOffsetText = (raw: string): string => {
  const n = Number(raw);
  if (Number.isNaN(n)) { return ''; }
  if (n === 0) { return '结束日当天'; }
  return n < 0 ? `结束前${-n}天` : `结束后${n}天`;
};

/** 窗口存储串→卡片展示人话（如"结束前10天 ~ 结束前6天"）；未配窗/损坏返回 '' */
export const formatWindjson = (raw: string | null | undefined): string => {
  const w = parseWindjson(raw);
  if (!w.start || !w.end) { return ''; }
  return `${windOffsetText(w.start)} ~ ${windOffsetText(w.end)}`;
};

/**动态行聚合裸枚举（AGGRFUNC；P3-F0 起另支持 expr JSON 行模板）*/
export const AGGR_FUNC_NAME: Record<string, string> = {
  sum: '累加',
  avg: '平均',
  max: '最大',
  min: '最小',
};

/**行级自定义聚合（AGGRFUNC 的 expr JSON 形态，P3 详设 §5.2）：
 * 每行先按 tpl 算出一个值，再按 aggr 在行间聚合 */
export interface RowExprConf {
  fn: 'expr';
  /**行映射值的外层聚合方式*/
  aggr: 'sum' | 'avg' | 'max' | 'min';
  /**行模板：变量 {row.值key[.三档属性]}、{rows.值key.聚合}、{echo[.单元key].…} 四形态，长度 ≤2048；
   *  标量函数限 sum/avg/max/min/count/if/case_range；静态校验在 perf_row_formula.validateRowFormula
   *  （与后端 PerfGitemJsonUtils.checkRowExpr 同口径），Aviator 真编译归远程试编译端点 */
  tpl: string;
}

/**下拉哨兵值：选中=编辑自定义行公式*/
export const ROW_EXPR_OPTION_VALUE = '__expr__';

/**AGGRFUNC 是否行模板 JSON 形态*/
export const isRowExpr = (raw: string | null | undefined): raw is string => {
  if (!raw || !raw.trim().startsWith('{')) { return false; }
  try { return JSON.parse(raw).fn === 'expr'; } catch { return false; }
};

/**解析行模板配置（非 expr 形态/损坏返回 null）*/
export const parseRowExpr = (raw: string | null | undefined): RowExprConf | null => {
  if (!isRowExpr(raw)) { return null; }
  try {
    const o = JSON.parse(raw) as Partial<RowExprConf>;
    //tpl 允许空串（刚选中"自定义公式"尚未录入的编辑中状态），非空校验在保存时做
    if (o.fn !== 'expr' || !o.aggr || typeof o.tpl !== 'string') { return null; }
    return { fn: 'expr', aggr: o.aggr, tpl: o.tpl };
  } catch { return null; }
};

/**GET /{id}/design 骨架（gitems F4 起填充）*/
export interface DesignData {
  project: ProjectDetail;
  groups: GroupNode[];
  units: UnitNode[];
  /**引用组的引用项目行（F3.5；求值 P4）*/
  refs: RefProjectRow[];
  gitems: GitemNode[];
}

/**组类型字典（F3.5 起 3=引用组；F7 起 4=共评组）。
 *  文件内私有：外部只用 GROUP_TYPE_NAME 与 isEvalLikeGroup/isSharedGroup，无直接消费者故不导出*/
const GROUP_TYPE = {
  AGG: '1',
  EVAL: '2',
  REF: '3',
  /**F7 共评组：全组共填一张当前表 */
  SHARED: '4',
} as const;
export const GROUP_TYPE_NAME: Record<string, string> = {
  '1': '聚合组',
  '2': '环评组',
  '3': '引用组',
  '4': '共评组',
};
/**评价类叶组（可挂评分单元/挂接指标）：环评组 2 + 共评组 4 */
export const isEvalLikeGroup = (t?: string | null): boolean =>
  t === GROUP_TYPE.EVAL || t === GROUP_TYPE.SHARED;
/**是否共评组（F7） */
export const isSharedGroup = (t?: string | null): boolean => t === GROUP_TYPE.SHARED;

/**引用项目行（perf_group_refproject；F3.5 骨架，P4 求值。
 * 实例范围不配粒度：本项目周期窗口内、被引项目考核结束日落入窗口的已完成实例）*/
export interface RefProjectRow {
  id: string;
  projectid: string;
  groupid: string;
  refprojectid: string;
  /**多实例聚合：avg/sum/last/max/min*/
  instaggr: string;
  /**实例缺失：zero/block（skip 已随 E12 取消）；grade 型恒空串（无缺失策略）*/
  missingpolicy: string;
  weight: number | null;
  sortcode: number;
}

export const REF_INST_AGGR_NAME: Record<string, string> = {
  avg: '平均',
  sum: '累加',
  last: '最近',
  max: '最大',
  min: '最小',
  grade: '等次',
};
export const REF_MISSING_NAME: Record<string, string> = {
  skip: '按0',
  zero: '按0',
  block: '阻塞',
};

/**下级汇总方式（CHILDAGGR/ITEMAGG 同一套；formula 随 F5 开放）*/
export const CHILD_AGGR_NAME: Record<string, string> = {
  weighted_sum: '按权重合计',
  avg: '取平均',
  sum: '累加',
  formula: '公式',
};

/*--------------------------------- F7 结果运用规则 ---------------------------------*/

/**事件级联动作参数元数据（POST /eventlog/cascade；type=INT/LONG/DECIMAL/TEXT/BOOL/DATETIME）*/
export interface EventParamMeta {
  key: string;
  title: string;
  type: string;
}
/**事件选择器回选结果（同 flowdefine event_choose 的 EventChooseResult）*/
export interface EventChooseResult {
  object: string;
  objectTitle: string;
  action: string;
  actionTitle: string;
  params: EventParamMeta[];
}

export interface RruleRow {
  id: string;
  projectid: string;
  /**等次 key 或 EXEMPT*/
  grade: string;
  /**1 当次 / 2 连续 N 次 / 3 累计 N 次*/
  triggertype: string;
  trignum: number | null;
  /**系统事件身份串 对象.动作（如 SYSTEM.NOTIFY）*/
  actiontype: string;
  /**事件静态参数字面量 JSON（值统一字符串）*/
  parasjson: string | null;
  sortcode: number;
}

export const TRIGGER_TYPE = { ONCE: '1', CONTINUOUS: '2', CUMULATIVE: '3' };
export const TRIGGER_TYPE_NAME: Record<string, string> = {
  '1': '当次',
  '2': '连续 N 次',
  '3': '累计 N 次',
};
/**固定等次：不确定档次/豁免*/
export const RRULE_EXEMPT = 'EXEMPT';

export const triggerSummary = (t: string, n: number | null): string => {
  if (t === '1') return '当次';
  if (t === '2') return `连续 ${n ?? 'N'} 次`;
  if (t === '3') return `累计 ${n ?? 'N'} 次`;
  return t || '—';
};

/**解析规则 PARASJSON（坏 JSON 兜底空对象，列表展示不致命）*/
export const parseRruleParas = (raw: string | null | undefined): Record<string, string> => {
  if (!raw) return {};
  try {
    return (JSON.parse(raw) as Record<string, string>) || {};
  } catch {
    return {};
  }
};

/**评价人解析型（EVALTYPE；P4-F1：6 改引用360评价人组，7 改名数据提取）*/
export const EVAL_TYPE = {
  SELF: '1',
  DIRECT_LEADER: '2',
  POSITION: '3',
  DUTY: '4',
  USERS: '5',
  RATER_GROUP: '6',
  EXTRACTION: '7',
} as const;
export const EVAL_TYPE_NAME: Record<string, string> = {
  '1': '本人',
  '2': '直属上级',
  '3': '上级岗位',
  '4': '上级职务',
  '5': '指定人',
  '6': '360评价组',
  '7': '数据提取',
};

/**解析失败降级（FAILSAFE；6/7 型只许跳过/转人工）*/
export const FAILSAFE_NAME: Record<string, string> = {
  '1': '跳过该单元',
  '2': '回退直属上级',
  '3': '转人工处理',
};

/**圈人模式（perf_rater_group.PICKMODE）*/
export const PICK_MODE_NAME: Record<string, string> = {
  '1': '直接发卷',
  '2': 'HR圈定',
};

/**评价人数摘要：N 空=全员，否则"抽 N 人"/HR圈定"建议 N"*/
export const formatRaterCount = (row: Pick<RaterGroupNode, 'ratercount' | 'pickmode'>): string => {
  if (row.ratercount == null) { return '全员'; }
  return row.pickmode === '2' ? `建议 ${row.ratercount}` : `抽 ${row.ratercount} 人`;
};

/**单元内聚合（UNITAGGR；expr: 自定义随 F5/P3）*/
export const UNIT_AGGR_NAME: Record<string, string> = {
  avg: '平均分',
  trimmean: '去极值平均',
  median: '中位数',
  count_ratio: '达标率',
};

/**UNITAGGR 配置（P2-15 参数化：无参裸值 avg/median；带参 JSON）*/
export interface UnitAggrConf {
  fn: string;
  /**trimmean：去掉最高/最低各 N 个（1/2）*/
  n?: number;
  /**count_ratio：达标得分率阈值（0.01~1，如 0.8=80%）*/
  rate?: number;
}

/**解析 UNITAGGR 存储串（裸值或 JSON；异常回退 avg 默认）*/
export const parseUnitAggr = (raw: string | null | undefined): UnitAggrConf => {
  if (!raw) { return { fn: 'avg' }; }
  const s = raw.trim();
  if (!s.startsWith('{')) {
    return UNIT_AGGR_NAME[s] ? { fn: s } : { fn: 'avg' };
  }
  try {
    const o = JSON.parse(s) as UnitAggrConf;
    return UNIT_AGGR_NAME[o.fn] ? o : { fn: 'avg' };
  } catch {
    return { fn: 'avg' };
  }
};

/**序列化为存储串（avg/median 裸值；带参 JSON）*/
export const serializeUnitAggr = (c: UnitAggrConf): string => {
  if (c.fn === 'trimmean') {
    return JSON.stringify({ fn: 'trimmean', n: c.n ?? 1 });
  }
  if (c.fn === 'count_ratio') {
    return JSON.stringify({ fn: 'count_ratio', rate: c.rate ?? 0.8 });
  }
  return c.fn === 'median' ? 'median' : 'avg';
};

/**列表/摘要展示：带参数的函数显示参数*/
export const formatUnitAggr = (raw: string | null | undefined): string => {
  const c = parseUnitAggr(raw);
  const base = UNIT_AGGR_NAME[c.fn] || c.fn;
  if (c.fn === 'trimmean') { return `${base}（各${c.n ?? 1}）`; }
  if (c.fn === 'count_ratio') { return `${base}（≥${Math.round((c.rate ?? 0.8) * 100)}%）`; }
  return base;
};

/**评分单元卡片的引用摘要（七型 EVALREF 解析为短文本；纯展示用）*/
export const formatUnitRef = (u: Pick<UnitNode, 'evaltype' | 'evalref'>): string => {
  const typeName = EVAL_TYPE_NAME[u.evaltype] || u.evaltype;
  if (u.evaltype === '1' || u.evaltype === '2' || !u.evalref || u.evalref === 'NONE') {
    return typeName;
  }
  let o: Record<string, unknown> = {};
  try { o = JSON.parse(u.evalref); } catch { return typeName; }
  const joinNames = (arr: unknown, key: string): string => {
    const list = (arr as Array<Record<string, string>>) || [];
    const names = list.slice(0, 3).map((x) => x?.[key]).filter(Boolean).join('、');
    return list.length > 3 ? `${names} 等${list.length}项` : names;
  };
  switch (u.evaltype) {
    case '3':
      return `${typeName} · ${joinNames(o.posts, 'name') || '未配置'}`;
    case '4':
      return `${typeName} · ${joinNames(o.duties, 'name') || '未配置'}`;
    case '5':
      return `${typeName} · ${((o.users as string[]) || []).slice(0, 3).join('、') || '未配置'}`;
    case '6':
      return `${typeName} · ${(o.name as string) || '未配置'}`;
    case '7': {
      //F6-5：v3 形态在名称后补接管值数；旧 {name} 注记形态只显名称。
      //存储态三层（items:{gid:{values:{...}}}），复用 parse 解包后再计数，避免把 values 键误算成一项
      const parsed = parseExtractEvalRef(u.evalref);
      const managed = countManagedValues(parsed.items);
      const name = parsed.name || '未配置';
      return managed > 0 ? `${typeName} · ${name} · 接管 ${managed} 项` : `${typeName} · ${name}`;
    }
    default:
      return typeName;
  }
};

/**R28 短码生成：同域 key 中 `前缀+≥3位数字` 的最大号+1（仅非最大号删除保证不复用，max+1 自然保证）*/
export const nextShortCode = (existingKeys: string[], prefix: string): string => {
  let max = 0;
  const re = new RegExp(`^${prefix}(\\d{3,})$`);//≥3 位：超 999 后 4 位码也要参与取 max（审查 L7）
  for (const k of existingKeys) {
    const m = k?.match(re);
    if (m) { max = Math.max(max, Number(m[1])); }
  }
  return `${prefix}${String(max + 1).padStart(3, '0')}`;
};

/*================ F6-5 数据提取规则（7 型 EVALREF v3，后端 PerfEvalRefUtils/PerfExtractConfig 同构） ================*/

/**池级聚合十词（与后端 PerfAggrEnum 同码；trimmean/count_ratio 为带参形态）*/
export const POOL_AGGR_NAME: Record<string, string> = {
  sum: '累加',
  avg: '平均',
  max: '最大',
  min: '最小',
  first: '最早一条',
  last: '最新一条',
  count: '行数计数',
  median: '中位数',
  trimmean: '去头尾平均',
  count_ratio: '达标率',
};
/**选项型值仅允许的两个聚合（后端 PerfAggrEnum.OPTION_ALLOWED 同集；A10 多条取最新复用 last）*/
export const OPTION_POOL_AGGRS = ['last', 'count_ratio'];
/**空值三策（与后端 PerfMissingPolicyEnum 同码；block 为默认；文案取短适配窄列，完整语义见卡片 tooltip）*/
export const MISSING_POLICY_NAME: Record<string, string> = {
  block: '拦住（缺采）',
  defval: '给默认值',
  skip: '跳过（不计分）',
};
export type MissingPolicy = 'block' | 'defval' | 'skip';
/**trimmean 默认截尾百分比（0~50 整数）*/
export const DEFAULT_TRIM_PCT = 20;
/**count_ratio 默认达标线百分数（1~100，存储转小数）*/
export const DEFAULT_RATE_PCT = 80;

/**值级提取配置编辑态（带参聚合拆成 fn+参数两字段，保存时再合成存储串）*/
export interface ExtractValueConf {
  /**聚合函数码（8 裸词或 trimmean/count_ratio）*/
  aggrFn: string;
  /**trimmean 截尾百分比 0~50 整数，其余形态 null*/
  trimPct: number | null;
  /**count_ratio 达标线百分数 1~100，其余形态 null*/
  ratePct: number | null;
  /**零行策略*/
  missing: MissingPolicy;
  /**默认值原始串（missing=defval 必填；数字型保存时转数字，选项型存 opt 值）*/
  defval: string | null;
}
/**gitemId → valuekey → 值级配置；未出现在 Map 内=未接管（留人工评价）*/
export type ExtractItems = Record<string, Record<string, ExtractValueConf>>;

export interface ExtractEvalRef {
  name: string;
  items: ExtractItems;
}

/**EVALREF v3 存储形态单值（aggr 为裸词或带参 JSON 串）*/
interface StoredValueConf {
  aggr: string;
  missing: MissingPolicy;
  defval: string | number | null;
}

/**
 * 解析 EVALREF v3；兼容 F6-4 前的旧 {name} 单注记形态（items 回落空 Map），
 * 非法 JSON 不抛异常，回空配置交保存期校验收口（设计器编辑不能被历史脏数据卡死）。
 */
export const parseExtractEvalRef = (raw: string | null | undefined): ExtractEvalRef => {
  if (!raw || raw === 'NONE') { return { name: '', items: {} }; }
  try {
    const o = JSON.parse(raw);
    const items: ExtractItems = {};
    //存储态三层：items:{gid:{values:{vkey:conf}}}，编辑态两层：items:{gid:{vkey:conf}}，这里解包 values
    const rawItems = o?.items ?? {};
    for (const [gid, entry] of Object.entries(rawItems as Record<string, { values?: Record<string, StoredValueConf> }>)) {
      const valueMap = entry?.values ?? {};
      items[gid] = {};
      for (const [vkey, conf] of Object.entries(valueMap)) {
        let aggrFn = conf.aggr;
        let trimPct: number | null = null;
        let ratePct: number | null = null;
        if (typeof conf.aggr === 'string' && conf.aggr.trim().startsWith('{')) {
          const p = JSON.parse(conf.aggr);
          aggrFn = p.fn;
          if (p.fn === 'trimmean') { trimPct = p.n ?? DEFAULT_TRIM_PCT; }
          if (p.fn === 'count_ratio') { ratePct = Math.round((p.rate ?? 0.8) * 100); }
        }
        items[gid][vkey] = {
          aggrFn,
          trimPct,
          ratePct,
          missing: conf.missing ?? 'block',
          defval: conf.defval == null ? null : String(conf.defval),
        };
      }
    }
    return { name: typeof o?.name === 'string' ? o.name : '', items };
  } catch {
    return { name: '', items: {} };
  }
};

/**已接管值总数（卡底"至少接管一个"红字与保存校验同源）*/
export const countManagedValues = (items: ExtractItems): number =>
  Object.values(items).reduce((sum, m) => sum + Object.keys(m).length, 0);

/**
 * 序列化为 EVALREF v3 存储串。
 * @param isNumeric 该值是否数字型（defval 数字型输出数字、选项/其他输出字符串）
 */
export const buildExtractEvalRef = (
  name: string,
  items: ExtractItems,
  isNumeric: (gitemId: string, valuekey: string) => boolean,
): string => {
  //存储态必须包 values 层：items:{gid:{values:{vkey:conf}}}，与后端 PerfExtractConfig 同构
  const stored: Record<string, { values: Record<string, StoredValueConf> }> = {};
  for (const [gid, valueMap] of Object.entries(items)) {
    for (const [vkey, c] of Object.entries(valueMap)) {
      const aggr = c.aggrFn === 'trimmean'
        ? JSON.stringify({ fn: 'trimmean', n: c.trimPct ?? DEFAULT_TRIM_PCT })
        : c.aggrFn === 'count_ratio'
          ? JSON.stringify({ fn: 'count_ratio', rate: (c.ratePct ?? DEFAULT_RATE_PCT) / 100 })
          : c.aggrFn;
      let defval: string | number | null = null;
      if (c.missing === 'defval' && c.defval !== null && c.defval !== '') {
        defval = isNumeric(gid, vkey) ? Number(c.defval) : c.defval;
      }
      ((stored[gid] ??= { values: {} }).values)[vkey] = { aggr, missing: c.missing, defval };
    }
  }
  return JSON.stringify({ name: name.trim(), items: stored });
};

/**周期节奏（0周/1月/2季/3半年/4年/5不定期；不定期=不规则周期，实例手工建档 P4）*/
export const CYCLE_OPTIONS = [
  { value: '0', label: '周度' },
  { value: '1', label: '月度' },
  { value: '2', label: '季度' },
  { value: '3', label: '半年' },
  { value: '4', label: '年度' },
  { value: '5', label: '不定期' },
];
/**周锚点选项（CYCLEANCHOR 存 1~7）*/
export const WEEK_ANCHOR_OPTIONS = [
  { value: '1', label: '周一' },
  { value: '2', label: '周二' },
  { value: '3', label: '周三' },
  { value: '4', label: '周四' },
  { value: '5', label: '周五' },
  { value: '6', label: '周六' },
  { value: '7', label: '周日' },
];
const CYCLE_MAP: Record<string, string> = Object.fromEntries(
  CYCLE_OPTIONS.map((o) => [o.value, o.label]));

/**个人考核等次分布范围（distScope：按机构分段不等于机构考核）*/
export const DIST_SCOPE_OPTIONS = [
  { value: '1', label: '全体统一比例' },
  { value: '2', label: '按机构分布' },
  { value: '3', label: '按岗位分布' },
  { value: '4', label: '机构×岗位分布' },
];

/**不定档空信封（形状与后端 PerfGradeUtils.emptyEnvelope 一致；F5 信封换代）*/
export const EMPTY_GRADE_ENVELOPE = (): GradeEnvelope => ({
  grades: [],
  distScope: null,
  gradeTree: [],
  rounding: null,
});

/**发布前校验定位锚点（F6-1，与后端 PerfValidateFinding.Loc 同构）*/
export interface ValidateLoc {
  /**project/group/unit/gitem/ref */
  type: 'project' | 'group' | 'unit' | 'gitem' | 'ref';
  id: string;
  name?: string | null;
  /**grpkey/unitkey/indkey/prokey */
  key?: string | null;
  /**所属组 ID（unit/gitem/ref 选树节点用；组级以上=自身） */
  groupId?: string | null;
  groupName?: string | null;
}

/**发布前校验单条发现（错误/提醒共用）*/
export interface ValidateFinding {
  /**E1~E12 / W1~W10（W9 推后未实现） */
  code: string;
  message: string;
  loc?: ValidateLoc | null;
}

/**POST /api/perfproject/{id}/validate 报告*/
export interface ValidateReport {
  errorCount: number;
  warningCount: number;
  errors: ValidateFinding[];
  warnings: ValidateFinding[];
}

/** 窗口警告码：W14 时序冲突、W15 只读引用循环依赖（D-25 起保存期降级为警告） */
export const WINDOW_WARNING_CODES = ['W14', 'W15'];

/**
 * 保存单元/组后静默体检，取窗口类警告文案（W14/W15）。
 * 失败静默返回空数组——警告呈现不得影响保存主流程；调用方负责弹通知。
 */
export const fetchWindowWarnings = async (projectId: string): Promise<string[]> => {
  if (!projectId) { return []; }
  try {
    const resp = await farm2Request.submit(
      `api/perfproject/${projectId}/validate`, RequestTypeEnum.post);
    const report = resp.data as ValidateReport | undefined;
    return (report?.warnings || [])
      .filter((f) => WINDOW_WARNING_CODES.includes(f.code))
      .map((f) => f.message);
  } catch {
    return [];
  }
};

/**解析范围 JSON（兼容 P2 旧裸数组 [{id,name}]=posts 维；P4-F1 三维化）*/
export const parseScope = (raw: string | null | undefined): ScopeJson => {
  if (!raw) { return {}; }
  try {
    const s = raw.trim();
    if (s.startsWith('[')) { return { posts: JSON.parse(s) as RefIdName[] }; }
    return (JSON.parse(s) as ScopeJson) || {};
  } catch {
    return {};
  }
};

/**范围是否四维全空（空=全员）*/
export const isScopeEmpty = (s: ScopeJson): boolean =>
  !(s.posts?.length || s.orgs?.length || s.roles?.length || s.users?.length);

/**范围摘要：各维名称拼接（超长截断），空=全员文案*/
export const formatScope = (raw: string | null | undefined, allText = '全员'): string => {
  const s = parseScope(raw);
  if (isScopeEmpty(s)) { return allText; }
  const dimNames = (arr: RefIdName[] | undefined): string =>
    (arr || []).slice(0, 3).map((x) => x.name).filter(Boolean).join('、')
      + ((arr?.length || 0) > 3 ? ` 等${arr!.length}项` : '');
  const parts: string[] = [];
  if (s.posts?.length) { parts.push(`岗位:${dimNames(s.posts)}`); }
  if (s.orgs?.length) { parts.push(`机构:${dimNames(s.orgs)}`); }
  if (s.roles?.length) { parts.push(`角色:${dimNames(s.roles)}`); }
  if (s.users?.length) {
    parts.push(`指定人:${s.users.slice(0, 3).join('、')}${s.users.length > 3 ? ` 等${s.users.length}人` : ''}`);
  }
  return parts.join('；');
};

const formatDate14 = (time14: string): string => {
  if (!time14 || time14.length < 8) return time14 || '';
  return `${time14.substring(0, 4)}-${time14.substring(4, 6)}-${time14.substring(6, 8)}`;
};

export default {
  formatCycle: (t: string) => CYCLE_MAP[t] || t || '—',
  formatDate14,
};
