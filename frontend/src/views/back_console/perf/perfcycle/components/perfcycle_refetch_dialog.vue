<template>
  <!--F6-5 重新采集（点码 116 perfSheet.refetch）：看板 7 型行入口，框定考核对象后逐人串行重采。
      后端接口是单考核表+可选单评价组粒度，批量=前端循环独立事务，失败隔离+汇总点名。-->
  <Farm_section_dialog :model-value="modelValue" title="立即取数 · 选择考核对象"
    width="min(860px, 100vw - 16px)" :show-save="false" body-max-height="62vh"
    :close-on-click-modal="false" @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <Farm_dialog_section>
      <template #title>
        <span>提取单元：{{ unitName }}</span>
        <span class="rf-subtitle">仅重采本评价组下的数据提取单元；未开窗的人也可提前取数，正式开窗时系统自动幂等对齐</span>
      </template>

      <el-alert type="warning" :closable="false" show-icon class="rf-alert">
        <template #title>
          立即取数会破除定格（关窗锁）后按当前数据池重新取数，每人一次独立事务并留 SCORE_REFETCH 审计；
          缺采补齐、默认值替换、来源作废纠错都走这个通道。共评组中曾被人工修正的系统槽，本次将以数据池当前值全量覆盖。
        </template>
      </el-alert>

      <div class="rf-toolbar">
        <el-input v-model="keyword" placeholder="姓名/登录名" clearable class="rf-search" />
        <span class="rf-sel-tip">已选 {{ selection.length }} 人</span>
      </div>

      <el-table ref="tableRef" v-loading="loading || currentLoading" :data="filteredRows" stripe size="small"
        class="rf-table" max-height="340px" row-key="ID"
        @selection-change="(rows: SheetRow[]) => (selection = rows)">
        <el-table-column type="selection" width="52" reserve-selection />
        <el-table-column label="姓名" min-width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.OBJNAME || row.OBJKEY }}</template>
        </el-table-column>
        <el-table-column prop="OBJKEY" label="登录名" min-width="110" show-overflow-tooltip />
        <el-table-column label="机构" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">{{ row.ORGNAME ?? '—' }}</template>
        </el-table-column>
        <!--F7-S4-6：按提取单元接管槽渲染动态列，值+来源标签，缺采灰色兜底；槽多时表格横向滚动-->
        <el-table-column v-for="meta in currentView?.slots ?? []" :key="meta.gitemId + '|' + meta.valuekey"
          :min-width="170">
          <template #header>
            <div class="rf-slot-head">
              <div class="rf-slot-ind">{{ meta.indname }}</div>
              <div class="rf-slot-name">{{ meta.valuename }}</div>
            </div>
          </template>
          <template #default="{ row }">
            <el-tooltip v-if="markOf(row, meta)" placement="top" :show-after="200">
              <template #content>
                <div v-for="(line, i) in markTipLines(row, meta)" :key="i">{{ line }}</div>
              </template>
              <div class="rf-slot-cell">
                <span class="rf-slot-val">{{ formatSlotValue(meta, markOf(row, meta)!) }}</span>
                <el-tag size="small" effect="plain" :type="STATE_TAG[markOf(row, meta)!.state].type">
                  {{ STATE_TAG[markOf(row, meta)!.state].label }}
                </el-tag>
              </div>
            </el-tooltip>
            <span v-else class="rf-slot-missing">— 缺采</span>
          </template>
        </el-table-column>
        <el-table-column label="表态" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="SSTATE_DICT[row.SSTATE]?.type ?? 'info'">
              {{ SSTATE_DICT[row.SSTATE]?.label ?? row.SSTATE }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>

      <!--批量结果汇总：失败点名+后端原文原因，便于逐个排查-->
      <el-alert v-if="finished" :closable="false" show-icon class="rf-alert"
        :type="failures.length ? 'warning' : 'success'">
        <template #title>
          重采完成：成功 {{ successCount }} 人<span v-if="failures.length">，失败 {{ failures.length }} 人</span>
        </template>
        <div v-if="failures.length" class="rf-fails">
          <div v-for="f in failures" :key="f.sheetId" class="rf-fail-line">
            「{{ f.name }}」：{{ f.reason }}
          </div>
        </div>
      </el-alert>
    </Farm_dialog_section>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)" :disabled="running">关闭</el-button>
      <el-button type="primary" :loading="running" :disabled="!selection.length"
        @click="confirmRun()">
        <span v-if="running">正在重采 {{ doneCount }}/{{ selection.length }}</span>
        <span v-else>开始重采（{{ selection.length }} 人）</span>
      </el-button>
    </template>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
//F6-5：GET api/perfsheet/query 拉周期名单（与花名册同源），POST api/perfsheet/refetch 逐人串行。
//默认勾选=看板行缺采明细涉及的考核对象（异常驱动，防止手滑全选无谓破定格）。
//未开窗（SSTATE 1/2）的人也允许重采：数据常先于开窗到位，提前取的系统票在正式开窗时由 uk 幂等对齐；
//零行+跳过策略提前落的 FAILTYPE=7 台账，开窗链按 FSTATE=3 键防重不重复插。
import { computed, nextTick, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import type { TableInstance } from 'element-plus';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { SSTATE_DICT, fmtDateTime14, type SheetRow } from '../utils/perfcycle';

/** F7-S4-6 当前值预览（契约 perfsheet.openapi.yaml PerfExtractCurrentView） */
interface ExtractOptionMeta { label: string; value: string }
interface ExtractSlotMeta {
  gitemId: string; indkey: string; indname: string; valuekey: string;
  valuename: string; valuetype: string; unit?: string | null; options: ExtractOptionMeta[];
}
interface ExtractSlotMark {
  gitemId: string; valuekey: string; state: 'collected' | 'defval' | 'manual';
  value: unknown; srcCount: number; time?: string | null; loginname?: string | null; name?: string | null;
}
interface ExtractSheetCurrent { sheetId: string; marks: ExtractSlotMark[] }
interface ExtractCurrentView {
  unitId: string; unitName: string; slots: ExtractSlotMeta[]; sheets: ExtractSheetCurrent[];
}

/** 槽态标签：系统已采/系统默认值/人工修正（缺采不出 mark，模板单独兜底） */
const STATE_TAG: Record<ExtractSlotMark['state'], { label: string; type: 'primary' | 'info' | 'warning' }> = {
  collected: { label: '系统', type: 'primary' },
  defval: { label: '默认值', type: 'info' },
  manual: { label: '人工', type: 'warning' },
};

const props = defineProps<{
  modelValue: boolean;
  cycleId: string;
  /** 看板行所属评价组（重采只动该组下的提取单元） */
  groupId: string;
  /** F7-S4：看板行所属提取单元（单单元「立即取数」；空=组内全部 7 型单元） */
  unitId?: string;
  unitName: string;
  /** 缺采明细涉及的考核表 ID（默认勾选集） */
  abnormalSheetIds: string[];
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'refetched'): void;
}>();

const tableRef = ref<TableInstance>();
const loading = ref(false);
const running = ref(false);
const keyword = ref('');
const rows = ref<SheetRow[]>([]);
const selection = ref<SheetRow[]>([]);
const doneCount = ref(0);
const successCount = ref(0);
const failures = ref<{ sheetId: string; name: string; reason: string }[]>([]);
const finished = ref(false);
/** F7-S4-6 当前值预览（unitId 空=组内全单元旧模式，不加载不显示动态列） */
const currentView = ref<ExtractCurrentView | null>(null);
const currentLoading = ref(false);
/** sheetId|gitemId|valuekey → 槽痕迹，模板 O(1) 关联花名册行 */
const markIndex = computed(() => {
  const map = new Map<string, ExtractSlotMark>();
  for (const sh of currentView.value?.sheets ?? []) {
    for (const m of sh.marks) {
      map.set(`${sh.sheetId}|${m.gitemId}|${m.valuekey}`, m);
    }
  }
  return map;
});

function markOf(row: SheetRow, meta: ExtractSlotMeta): ExtractSlotMark | undefined {
  return markIndex.value.get(`${row.ID}|${meta.gitemId}|${meta.valuekey}`);
}

/** 原值人话：选项型映射 label、数字型追加单位，其余原样 */
function formatSlotValue(meta: ExtractSlotMeta, mark: ExtractSlotMark): string {
  const raw = mark.value;
  if (raw === null || raw === undefined || raw === '') {
    return '—';
  }
  if (meta.valuetype === '11') {
    const opt = meta.options.find((o) => o.value === String(raw));
    return opt ? opt.label : String(raw);
  }
  const text = String(raw);
  return meta.valuetype === '3' && meta.unit ? `${text} ${meta.unit}` : text;
}

/** 悬浮痕迹：修改人/时间，系统槽再给来源池行数（人工槽无池行语义） */
function markTipLines(row: SheetRow, meta: ExtractSlotMeta): string[] {
  const mark = markOf(row, meta);
  if (!mark) {
    return [];
  }
  const lines = [`${mark.name ?? '—'}（${mark.loginname ?? '—'}）`,
    fmtDateTime14(mark.time ?? undefined) || '—'];
  if (mark.state !== 'manual') {
    lines.push(`来源池行 ${mark.srcCount} 条`);
  }
  return lines;
}

/** 拉取单元接管槽的每人当前值；重采成功后同样调它刷新动态列 */
async function loadCurrent() {
  if (!props.unitId) {
    currentView.value = null;
    return;
  }
  //对象型 POST 按项目惯例走 submit（search 只用于 DataResult 包装的分页查询），
  //返回完整 FarmResponse，payload 在 resp.data
  try {
    const resp = await farm2Request.submit('api/perfsheet/extract-current',
      RequestTypeEnum.post, currentLoading, {
        cycleId: props.cycleId,
        groupId: props.groupId,
        unitId: props.unitId,
      });
    currentView.value = (resp.data as ExtractCurrentView | null) ?? null;
  } catch (e) {
    notice.byError((e as Error).message);
  }
}

const filteredRows = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) {
    return rows.value;
  }
  return rows.value.filter((r) =>
    (r.OBJNAME || '').toLowerCase().includes(kw) || (r.OBJKEY || '').toLowerCase().includes(kw));
});

//每次开窗重新拉名单并恢复默认勾选（reserve-selection 跨过滤保留，关窗统一清空）
watch(() => props.modelValue, (open) => {
  if (!open) {
    return;
  }
  keyword.value = '';
  selection.value = [];
  failures.value = [];
  successCount.value = 0;
  finished.value = false;
  doneCount.value = 0;
  //el-dialog 不销毁内容，表格跨开窗复用：先清上一轮 reserve-selection 残留，
  //否则旧勾选视觉残留但 selection-change 不再补发，出现"打勾却 0 人"的假选中
  tableRef.value?.clearSelection();
  currentView.value = null;
  loadSheets();
  loadCurrent();
});

function loadSheets() {
  loading.value = true;
  farm2Request.search('api/perfsheet/query', {
    cycleid: props.cycleId,
    page: 1,
    pagesize: 500,
  } as unknown as DataQuery, loading)
    .then(async (remote: DataResult) => {
      rows.value = (remote.data as SheetRow[]) ?? [];
      //必须等 el-table 把新 data 灌进内部 store 再勾选：同步 tick 内 toggleRowSelection
      //命中的还是旧 data，勾选只进 reserve 映射而不发 selection-change，计数停在 0
      await nextTick();
      tableRef.value?.clearSelection();
      //默认勾选缺采对象（abnormalSheetIds 有界；未开窗人同样可提前重采，不再做可选性过滤）
      const preset = new Set(props.abnormalSheetIds);
      if (preset.size > 0) {
        rows.value.forEach((r) => {
          if (preset.has(r.ID)) {
            tableRef.value?.toggleRowSelection(r, true);
          }
        });
      }
    })
    .catch((msg: Error) => notice.byError(msg.message));
}

function confirmRun() {
  const targets = [...selection.value];
  if (!targets.length) {
    return;
  }
  ElMessageBox.confirm(
    `将对 ${targets.length} 人重新采集并破除其定格数据，确认继续？`,
    '重新采集确认',
    { type: 'warning', confirmButtonText: '确认重采' },
  ).then(() => run(targets)).catch(() => { /*取消*/ });
}

async function run(targets: SheetRow[]) {
  running.value = true;
  doneCount.value = 0;
  successCount.value = 0;
  failures.value = [];
  //串行：每人独立事务，后端逐单元审计；并发压后端无收益（重采是低频纠错动作）
  for (const sheet of targets) {
    try {
      await farm2Request.submit('api/perfsheet/refetch', RequestTypeEnum.post, undefined,
        { sheetId: sheet.ID, groupId: props.groupId, unitId: props.unitId || undefined });
      successCount.value += 1;
    } catch (e) {
      failures.value.push({
        sheetId: sheet.ID,
        name: sheet.OBJNAME || sheet.OBJKEY,
        reason: (e as Error).message || '重采失败',
      });
    } finally {
      doneCount.value += 1;
    }
  }
  running.value = false;
  finished.value = true;
  if (successCount.value > 0) {
    notice.bySuccess(`重采完成：成功 ${successCount.value} 人`);
    //重采已落库，动态列即时刷新（失败的人保留旧值，与汇总点名一致）
    loadCurrent();
    emit('refetched');
  }
}
</script>

<style scoped>
.rf-subtitle {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  font-weight: normal;
}

.rf-alert {
  margin-bottom: 12px;
}

.rf-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.rf-search {
  width: 240px;
}

.rf-sel-tip {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.rf-table {
  width: 100%;
}

.rf-slot-head {
  display: flex;
  flex-direction: column;
  line-height: 1.35;
}

.rf-slot-ind {
  font-weight: 600;
}

.rf-slot-name {
  font-size: 12px;
  font-weight: normal;
  color: var(--el-text-color-secondary);
}

.rf-slot-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.rf-slot-val {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rf-slot-missing {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  white-space: nowrap;
}

.rf-fails {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.7;
}

.rf-fail-line {
  color: var(--el-color-danger);
}
</style>
