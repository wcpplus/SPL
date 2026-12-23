<template>
  <!--评价表预览（设计期，F4a）：评价组全部挂接指标按统一指标卡片渲染（2026-11-04 起唯一形态），支持试填（不落库）——
      点值槽开单值紧凑录入窗（perfindicator_preview_value_win 复用），已填浅蓝摘要/越界红槽；
      卡头后缀=动态行标签+权重药丸。数据=设计器本地快照。
      R38：测试录入弹窗已迁出（perf_test_entry_win 壳+perf_test_eval_body 体），本窗回归纯预览-->
  <el-dialog v-model="isOpen" :title="`评价表预览-${groupName}`" width="760px" append-to-body
    :close-on-click-modal="false" class="farm-section-dialog perf-group-preview">
    <div class="gp-preview-list">
      <!--指标项卡片统一件 perf_row_form（2026-11-04 起唯一卡片形态）：
          权重/动态标签进卡头 name-tail 插槽（宿主语义）；预览不传 dynamic=无加行交互-->
      <Perf_row_form v-for="g in gitems" :key="g.id" :name="g.indname" :indkey="g.indkey"
        :tip-html="indContent(g.indid)"
        :values="g.values" :rows="PREVIEW_ROW" empty-text="（无值定义）"
        :placeholder-of="slotPlaceholderOf"
        :state-of="(vk, ri) => previewSlotState(g, vk, ri)"
        :model-of="(vk) => valVals[slotKey(g, g.values.find((x) => x.valuekey === vk)!)]"
        :options-of="(v) => toValueForm(g, v as GitemValueView).options ?? []"
        @value-input="(val, _ri, patch) => onInlineInput(g, val.valuekey, patch)"
        @slot-click="(val) => openSlot(g, val as GitemValueView)">
        <template #name-tail>
          <el-tag v-if="g.dynamicadd === '1'" size="small" type="info" effect="plain"
            title="评价人填表时可动态添加多行">动态行</el-tag>
          <span v-if="g.weight != null" class="gp-weight">{{ g.weight }}%</span>
        </template>
      </Perf_row_form>
      <el-empty v-if="gitems.length === 0" description="尚未挂接指标" :image-size="60" class="gp-empty" />
    </div>
    <div class="gp-footer-note">
      {{ aggrLabel }}　·　试填内容不会保存（设计期形态参考，真实填表在考核运行期）
    </div>
    <!--单值紧凑录入窗（R25 复用件）-->
    <PerfindicatorPreviewValueWin ref="valueWinRef" sandbox @confirm="onSlotConfirm" />
  </el-dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//评价组评价表预览窗（P2-F4a）：设计器指标项卡「预览」入口。
//指标卡片+试填与 perfindicator_preview_win 同源（perf_row_form 统一件/值槽/录入窗复用），组级多指标纵列。
//R38：测试录入模式整体迁出为 perf_test_entry_win（壳）+perf_test_eval_body（体），本窗纯预览。
import { ref, reactive, computed } from 'vue';
import { CHILD_AGGR_NAME, type GitemNode, type GitemValueView } from '../utils/perfproject';
import Perf_row_form from '../../components/perf_row_form.vue';
import { slotStateOf, slotPlaceholderOf, parseOptions, toValueForm, type SlotVal }
  from '../../utils/perfslot';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import PerfindicatorPreviewValueWin
  from '../../perfindicator/components/perfindicator_preview_value_win.vue';

const isOpen = ref(false);
const groupName = ref('');
const gitems = ref<GitemNode[]>([]);
const itemagg = ref('');
//P4-F0：票内汇总已下沉到评分单元（按单元配置），预览只展示行式形态
const aggrLabel = computed(() => itemagg.value
  ? `指标汇总：${CHILD_AGGR_NAME[itemagg.value] || itemagg.value}`
  : '指标汇总方式在各评分单元配置');
/**试填态：键=挂接行ID:值key（跨指标同 valuekey 不串）*/
const valVals = reactive<Record<string, SlotVal>>({});
const valueWinRef = ref<InstanceType<typeof PerfindicatorPreviewValueWin>>();

const slotKey = (g: GitemNode, v: GitemValueView) => `${g.id}:${v.valuekey}`;

/**预览模式静态单行（行块统一件 rows 载体，恒 1 行）*/
const PREVIEW_ROW = [0];

/**预览模式槽态（R36：valVals 试填态 → slotStateOf 三态口径，喂统一件 stateOf）*/
const previewSlotState = (g: GitemNode, valuekey: string, _ri: number) => {
  const v = g.values.find((x) => x.valuekey === valuekey);
  if (!v) { return { filled: false, err: false, text: '' }; }
  return slotStateOf(v, valVals[slotKey(g, v)],
    (opt) => parseOptions(v.options).find((o) => o.value === opt)?.label || '');
};

const openSlot = (g: GitemNode, v: GitemValueView) => {
  const cur = valVals[slotKey(g, v)] || { num: null, opt: '', txt: '' };
  //槽位键经暂存位带进录入窗，confirm 时按它回写（录入窗只回传 valuekey）
  pendingSlotKey.value = slotKey(g, v);
  valueWinRef.value?.openWin(toValueForm(g, v), { ...cur });
};
/**当前开槽的复合键（onSlotConfirm 回写定位用）*/
const pendingSlotKey = ref('');
const onSlotConfirm = (_valuekey: string, v: SlotVal) => {
  valVals[pendingSlotKey.value] = { num: v.num, opt: v.opt, txt: v.txt };
};
/**行内直录回写（数字/日期/短文本/少选项；patch 合并入复合键草稿）*/
const onInlineInput = (g: GitemNode, valuekey: string, patch: Partial<SlotVal>) => {
  const v = g.values.find((x) => x.valuekey === valuekey);
  if (!v) { return; }
  const k = slotKey(g, v);
  valVals[k] = { ...(valVals[k] || { num: null, opt: '', txt: '' }), ...patch };
};

const openWin = (name: string, items: GitemNode[], aggr: string) => {
  groupName.value = name;
  gitems.value = [...items].sort((a, b) => a.sortcode - b.sortcode);
  itemagg.value = aggr || 'weighted_sum';
  Object.keys(valVals).forEach((k) => delete valVals[k]);
  loadIndContents(gitems.value);//指标说明补拉（卡头问号气泡，不阻塞开窗）
  isOpen.value = true;
};
defineExpose({ openWin });

/*指标说明（content 不在 /design 快照，按 indid 补拉；reactive Map 拉到即出现问号）*/
const indContentMap = reactive(new Map<string, string>());
const indContent = (indid: string): string => indContentMap.get(indid) || '';
const loadIndContents = async (items: GitemNode[]): Promise<void> => {
  const indids = [...new Set(items.map((g) => g.indid).filter(Boolean))]
    .filter((id) => !indContentMap.has(id));
  await Promise.all(indids.map(async (id) => {
    try {
      const resp = await farm2Request.submit('api/perfindicator/' + id,
        RequestTypeEnum.get, undefined) as { data?: { content?: string | null } };
      indContentMap.set(id, resp.data?.content || '');
    } catch {
      indContentMap.set(id, '');
    }
  }));
};
</script>
<style scoped>
/*指标卡片样式全在统一件 perf_row_form（2026-11-04 起唯一卡片形态），宿主只留权重后缀与脚注*/
.gp-empty {
  margin: 8px 0;
}
/*权重后缀：卡头内灰药丸（排在动态行标签之后）*/
.gp-weight {
  flex: none;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-radius: 999px;
  padding: 1px 8px;
}
.gp-footer-note {
  margin-top: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
