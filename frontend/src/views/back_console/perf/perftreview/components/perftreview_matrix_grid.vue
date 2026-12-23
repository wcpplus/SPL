<template>
  <!-- 通用人才矩阵网格：数据/筛选/保存由宿主负责；本件负责布局、分区、配额显示与拖拽事件 -->
  <div class="mx-grid" :style="gridStyle">
    <div class="mx-axis-corner" :style="{ gridColumn: 1, gridRow: 1 }">纵轴 ＼ 横轴</div>
    <div v-for="(bx, xi) in axisX.bins" :key="'hx' + bx.binId" class="mx-axis-x"
      :style="{ gridColumn: xi + 2, gridRow: 1 }">{{ bx.binName }}</div>
    <div class="mx-axis-x is-edge" :style="{ gridColumn: axisX.bins.length + 2, gridRow: 1 }">待选列</div>

    <template v-for="(by, yi) in axisY.bins" :key="'row' + by.binId">
      <div class="mx-axis-y" :style="{ gridColumn: 1, gridRow: yi + 2 }">{{ by.binName }}</div>
      <div v-for="(bx, xi) in axisX.bins" :key="by.binId + bx.binId"
        class="mx-cell" :data-zone="zk(bx.binId, by.binId)"
        :style="{ gridColumn: xi + 2, gridRow: yi + 2, background: cellBg(xi, yi) }">
        <div class="mx-cell__head">
          <span class="mx-cell__count" :class="{ over: isOver(bx, by) }">
            {{ cnt(zk(bx.binId, by.binId)) }}/{{ quotaText(bx, by) }}<template v-if="isOver(bx, by)"> 超编</template>
          </span>
        </div>
        <draggable :list="zoneOf(zk(bx.binId, by.binId))" group="treview" item-key="memberkey"
          class="mx-cell__body" ghost-class="mx-ghost" animation="150" :disabled="!canCalibrate" @end="onDragEnd">
          <template #item="{ element }">
            <div :data-member-key="element.memberkey" v-show="matchFilter(element)"
              class="mx-card-wrap" @click.stop="emit('openDetail', element)">
              <PersonCard :person="element" />
            </div>
          </template>
        </draggable>
      </div>
      <div class="mx-edge" :data-zone="zk(NONE, by.binId)"
        :style="{ gridColumn: axisX.bins.length + 2, gridRow: yi + 2 }">
        <draggable :list="zoneOf(zk(NONE, by.binId))" group="treview" item-key="memberkey"
          class="mx-cell__body" ghost-class="mx-ghost" animation="150" :disabled="!canCalibrate" @end="onDragEnd">
          <template #item="{ element }">
            <div :data-member-key="element.memberkey" v-show="matchFilter(element)"
              class="mx-card-wrap" @click.stop="emit('openDetail', element)">
              <PersonCard :person="element" />
            </div>
          </template>
        </draggable>
      </div>
    </template>

    <div class="mx-axis-y is-edge" :style="{ gridColumn: 1, gridRow: axisY.bins.length + 2 }">待选行</div>
    <div v-for="(bx, xi) in axisX.bins" :key="'er' + bx.binId"
      class="mx-edge" :data-zone="zk(bx.binId, NONE)"
      :style="{ gridColumn: xi + 2, gridRow: axisY.bins.length + 2 }">
      <draggable :list="zoneOf(zk(bx.binId, NONE))" group="treview" item-key="memberkey"
        class="mx-cell__body" ghost-class="mx-ghost" animation="150" :disabled="!canCalibrate" @end="onDragEnd">
        <template #item="{ element }">
          <div :data-member-key="element.memberkey" v-show="matchFilter(element)"
            class="mx-card-wrap" @click.stop="emit('openDetail', element)">
            <PersonCard :person="element" />
          </div>
        </template>
      </draggable>
    </div>

    <div class="mx-pool" :data-zone="zk(NONE, NONE)"
      :style="{ gridColumn: axisX.bins.length + 2, gridRow: axisY.bins.length + 2 }">
      <draggable :list="zoneOf(zk(NONE, NONE))" group="treview" item-key="memberkey"
        class="mx-cell__body" ghost-class="mx-ghost" animation="150" :disabled="!canCalibrate" @end="onDragEnd">
        <template #item="{ element }">
          <div :data-member-key="element.memberkey" v-show="matchFilter(element)"
            class="mx-card-wrap" @click.stop="emit('openDetail', element)">
            <PersonCard :person="element" />
          </div>
        </template>
      </draggable>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, watch } from 'vue';
import draggable from 'vuedraggable';
import PersonCard from './perftreview_person_card.vue';
import { NONE } from '../utils/perftreview';
import type { AxisBin, AxisConfig, MatrixMemberRow, QuotaMap } from '../utils/perftreview';

const props = defineProps<{
  axisX: AxisConfig;
  axisY: AxisConfig;
  members: MatrixMemberRow[];
  canCalibrate: boolean;
  quotaMap: QuotaMap;
  zoom: number;
  /** 只控卡片显隐，不改各分母与落库数据；不传则全员显示 */
  filterMember?: (member: MatrixMemberRow) => boolean;
}>();

const emit = defineEmits<{
  (e: 'move', payload: { memberKey: string; targetX: string; targetY: string }): void;
  (e: 'openDetail', member: MatrixMemberRow): void;
}>();

const zoneMap = reactive<Record<string, MatrixMemberRow[]>>({});
const zk = (x: string, y: string) => `${x},${y}`;
const zoneOf = (key: string) => zoneMap[key] || (zoneMap[key] = []);
const cnt = (key: string) => zoneOf(key).length;
const matchFilter = (member: MatrixMemberRow) => props.filterMember?.(member) ?? true;

function buildZones() {
  Object.keys(zoneMap).forEach((key) => delete zoneMap[key]);
  for (const by of props.axisY.bins) {
    for (const bx of props.axisX.bins) { zoneMap[zk(bx.binId, by.binId)] = []; }
    zoneMap[zk(NONE, by.binId)] = [];
  }
  for (const bx of props.axisX.bins) { zoneMap[zk(bx.binId, NONE)] = []; }
  zoneMap[zk(NONE, NONE)] = [];
  for (const member of props.members) {
    zoneOf(zk(member.curx || NONE, member.cury || NONE)).push(member);
  }
}
watch(() => [props.members, props.axisX, props.axisY], buildZones, { deep: true, immediate: true });

const gridStyle = computed(() => ({
  gridTemplateColumns: `110px repeat(${props.axisX.bins.length}, 240px) 240px`,
  zoom: props.zoom,
}));

function cellBg(xi: number, yi: number): string {
  const maxX = props.axisX.bins.length - 1;
  const maxY = props.axisY.bins.length - 1;
  const sum = maxX + maxY;
  const ratio = sum > 0 ? (xi + yi) / sum : 0;
  const c1 = [176, 194, 233];
  const c2 = [245, 248, 255];
  const r = Math.round(c1[0] + (c2[0] - c1[0]) * ratio);
  const g = Math.round(c1[1] + (c2[1] - c1[1]) * ratio);
  const b = Math.round(c1[2] + (c2[2] - c1[2]) * ratio);
  return `rgb(${r},${g},${b})`;
}

function quotaText(bx: AxisBin, by: AxisBin): string {
  const quota = props.quotaMap[`${bx.sortCode},${by.sortCode}`];
  if (!quota || quota.quotaType === '0' || quota.quotaValue == null) { return '∞'; }
  return quota.quotaType === '1' ? `≤${quota.quotaValue}` : `≤${quota.quotaValue}%`;
}
function isOver(bx: AxisBin, by: AxisBin): boolean {
  const quota = props.quotaMap[`${bx.sortCode},${by.sortCode}`];
  if (!quota || quota.quotaType === '0' || quota.quotaValue == null) { return false; }
  const count = cnt(zk(bx.binId, by.binId));
  if (quota.quotaType === '1') { return count > quota.quotaValue; }
  return props.members.length > 0 && (count / props.members.length * 100) > quota.quotaValue;
}

function onDragEnd(evt: { from: HTMLElement; to: HTMLElement; item: HTMLElement }) {
  const from = evt.from.closest('[data-zone]') as HTMLElement | null;
  const to = evt.to.closest('[data-zone]') as HTMLElement | null;
  if (!from || !to) { return; }
  const fromZone = from.dataset.zone!;
  const toZone = to.dataset.zone!;
  if (fromZone === toZone) { return; }
  const memberKey = evt.item.dataset.memberKey;
  if (!memberKey || !props.members.some((member) => member.memberkey === memberKey)) { return; }
  const [targetX, targetY] = toZone.split(',');
  emit('move', { memberKey, targetX, targetY });
}
</script>

<style scoped>
.mx-grid { display: grid; gap: 8px; align-items: stretch; }
.mx-axis-corner { display: flex; align-items: center; justify-content: center; color: #9aa3b5; font-size: 12px; padding: 6px 4px; }
.mx-axis-x, .mx-axis-y { display: flex; align-items: center; justify-content: center; font-weight: 600; color: #3a4456; font-size: 13px; background: #e9eefb; border-radius: 6px; padding: 6px 8px; text-align: center; }
.mx-cell { border: 1px solid #d9e0ec; border-radius: 8px; display: flex; flex-direction: column; min-height: 150px; }
.mx-edge { border: 1px dashed #b6bdd0; border-radius: 8px; background: rgba(244, 246, 250, 0.55); display: flex; flex-direction: column; min-height: 150px; }
.mx-axis-x.is-edge, .mx-axis-y.is-edge { background: #eceef2; color: #9aa3b5; font-weight: 500; }
.mx-pool { border: 2px dashed #c0c6d2; border-radius: 8px; background: rgba(250, 251, 253, 0.6); min-height: 120px; }
.mx-cell__head { display: flex; justify-content: flex-end; align-items: center; padding: 4px 10px; border-bottom: 1px solid #eef1f6; font-size: 12px; }
.mx-cell__count { color: #7a869c; font-size: 12px; }
.mx-cell__count.over { color: #d83931; font-weight: 700; }
.mx-cell__body { flex: 1; padding: 6px; display: flex; flex-direction: column; gap: 4px; max-height: 40vh; overflow-y: auto; min-height: 90px; }
.mx-card-wrap { cursor: pointer; width: 100%; display: block; box-sizing: border-box; }
.mx-ghost { opacity: 0.45; background: #d6e4ff; border: 1px dashed #4d70ce; border-radius: 6px; }
</style>
