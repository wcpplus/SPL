/**perf 域值槽纯函数（R36 行式表单统一件配套）：
 * 指标库预览 / 评价表预览 / 录入测试数据三宿主与 P4 真实评价表单共用一套
 * 「已填/越界/摘要文本/占位文案」口径，禁止各宿主再抄副本（漂移即 bug 温床）。*/
import type { GitemNode, GitemValueView } from '../perfproject/utils/perfproject';
import type { IndicatorValueForm } from '../perfindicator/utils/perfindicator';

/**槽内试填值（单值紧凑录入窗 perfindicator_preview_value_win 的值形态）*/
export interface SlotVal {
  num: number | null;
  opt: string;
  txt: string;
  /** F3-3 附件型（valuetype=7）：文件 ID 清单（空数组=未填）；其余类型不用此槽 */
  files?: string[];
}

/**值槽三态：已填（数字有值/选项已选/文本非空）、越界（仅数字型）、摘要文本（数字带单位/选项显档名/文本直显）。
 * optLabelOf：选项 value→中文档名查找（各宿主 options 存储形态不同——指标库为数组、组快照为 JSON 串——由宿主注入） */
export const slotStateOf = (
  val: { valuetype: string; minval?: number | null; maxval?: number | null; unit?: string | null },
  cur: SlotVal | null | undefined,
  optLabelOf: (optValue: string) => string,
): { filled: boolean; err: boolean; text: string } => {
  if (!cur) { return { filled: false, err: false, text: '' }; }
  if (val.valuetype === '3') {
    const filled = cur.num != null;
    const err = filled
      && ((val.minval != null && (cur.num as number) < val.minval)
        || (val.maxval != null && (cur.num as number) > val.maxval));
    const text = filled ? (val.unit ? `${cur.num} ${val.unit}` : String(cur.num)) : '';
    return { filled, err, text };
  }
  if (val.valuetype === '11') {
    return { filled: !!cur.opt, err: false, text: cur.opt ? optLabelOf(cur.opt) : '' };
  }
  //F3-3 附件型：已填=ID 清单非空，摘要显数量（文件名在值窗/字段清单内看）
  if (val.valuetype === '7') {
    const n = cur.files?.length ?? 0;
    return { filled: n > 0, err: false, text: n > 0 ? `已传 ${n} 个附件` : '' };
  }
  return { filled: !!cur.txt, err: false, text: cur.txt };
};

/**类型化占位文案（未填槽的灰字提示；数字型优先带出该值配置的计量单位，无单位只显"填数字"）*/
export const slotPlaceholderOf = (val: { valuetype: string; unit?: string | null }): string => {
  if (val.valuetype === '3') {
    const u = (val.unit || '').trim();
    return u ? `填数字（${u}）` : '填数字';
  }
  if (val.valuetype === '11') { return '选档位'; }
  if (val.valuetype === '4') { return '选日期'; }
  if (val.valuetype === '7') { return '传附件'; }
  return val.valuetype === '2' ? '填长文本' : '填文本';
};

/*---------------- 值槽装配（R38：预览窗/录入体两宿主共用的纯函数，原预览窗内抄现收编） ----------------*/

/**选项型值清单解析（组快照 options 是 JSON 串，录入窗要结构化数组）*/
export const parseOptions = (raw: string | null): { label: string; value: string; score: number | null }[] => {
  if (!raw) { return []; }
  try { return JSON.parse(raw); } catch { return []; }
};

/**档分覆盖解析：{valuekey:{opt:{score,bars}}}；解析失败按空（预览走指标默认档分）*/
export const parseMapjson = (raw: string | null): Record<string, Record<string, { score?: number | null }>> => {
  if (!raw || !raw.trim().startsWith('{')) { return {}; }
  try { return JSON.parse(raw); } catch { return {}; }
};

/**值槽视图→录入窗入参（字段同构；options JSON 串转结构化，档分按本挂接 MAPJSON 覆盖生效）*/
export const toValueForm = (g: GitemNode, v: GitemValueView): IndicatorValueForm => {
  const overrides = parseMapjson(g.mapjson)[v.valuekey] || {};
  const options = parseOptions(v.options).map((o) => (overrides[o.value] != null
    ? { ...o, score: overrides[o.value].score ?? o.score } : o));
  return {
    valuekey: v.valuekey, name: v.name, valuetype: v.valuetype,
    minval: v.minval, maxval: v.maxval, scale: v.scale, unit: v.unit,
    options, exnames: '', isrequired: v.isrequired ?? '0',
    inputtip: v.inputtip ?? null, validlen: null,
  };
};
