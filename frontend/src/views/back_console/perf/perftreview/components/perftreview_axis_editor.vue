<template>
  <!-- 轴配置编辑器（P6-1）：导入绩效周期自动生成轴档 / 纯手动添加 两形态自由混合 -->
  <div class="tax">
    <div class="tax-top">
      <el-button type="primary" plain icon="Download" :disabled="disabled || locked"
        @click="() => cycleRef?.openWin()">导入绩效周期</el-button>
      <template v-if="hasCycle">
        <span class="tax-cycle">当前周期：<b>{{ cycleLabel }}</b></span>
        <el-button v-if="!disabled && !locked" link type="danger" size="small" @click="clearCycle">清除</el-button>
      </template>
      <span v-else class="tax-tip">未导入周期时为纯命名档（人工定位），可直接手动添加轴档</span>
    </div>

    <div class="tax-bins">
      <div v-for="(bin, i) in cfg.bins" :key="bin.binId" class="tax-bin">
        <span class="tax-bin__sort">{{ i + 1 }}</span>
        <el-input v-model="bin.binName" placeholder="档名" size="small" :disabled="disabled"
          style="width: 130px;" />
        <el-select v-if="hasCycle" v-model="bin.bindGrades" multiple
          placeholder="绑定等次（空=空筐档）" size="small" :disabled="disabled" style="min-width: 280px;">
          <el-option v-for="g in cfg.gradePool" :key="g.gradeKey" :value="g.gradeKey"
            :label="`${g.gradeName}（${g.gradeKey}）`" />
        </el-select>
        <span v-else class="tax-bin__manual">纯命名档（人工定位）</span>
        <el-button v-if="!disabled && !locked" link type="danger" size="small" @click="removeBin(i)">删除</el-button>
      </div>
      <div v-if="cfg.bins.length === 0" class="tax-empty">暂无轴档，点下方"新增轴档"或从周期导入生成</div>
    </div>

    <div v-if="!disabled && !locked" class="tax-add">
      <el-button size="small" icon="Plus" :disabled="cfg.bins.length >= 6" @click="addBin">新增轴档</el-button>
      <span class="tax-add__tip">轴档 2~6 个；同一等次同轴最多绑一个轴档；导入后仍可手动增删改</span>
    </div>

    <CycleChooseWin ref="cycleRef" :choosehandle="onCycleChosen" />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import CycleChooseWin from './perftreview_cycle_choose_win.vue';
import { listCycleGrades, NONE } from '../utils/perftreview';
import type { AxisConfig, AxisBin, CycleOption } from '../utils/perftreview';

const props = withDefaults(defineProps<{
  config: AxisConfig;
  cycleOptions?: CycleOption[];
  disabled?: boolean;
  /** 矩阵生成后锁定：档数/身份不可变，只允许改绑定与档名 */
  locked?: boolean;
}>(), { cycleOptions: () => [] });
const emit = defineEmits<{ (e: 'change', v: AxisConfig): void }>();

const cycleRef = ref();
const cfg = computed({
  get: () => props.config,
  set: (v) => emit('change', v),
});

const hasCycle = computed(() => !!cfg.value.cycleId && cfg.value.cycleId !== NONE);
const cycleLabel = computed(() => {
  const snap = (cfg.value as unknown as { cycleName?: string }).cycleName;
  if (snap) { return snap; }
  const opt = props.cycleOptions.find((c) => c.id === cfg.value.cycleId);
  return opt ? `${opt.projectname} / ${opt.name}` : cfg.value.cycleId;
});

function commit() { emit('change', { ...cfg.value }); }

function newBinId(): string {
  return 'b' + Math.random().toString(36).slice(2, 10) + Date.now().toString(36);
}

/** 选中周期：自动拉等次、一对一生成轴档（已有轴档先确认覆盖） */
async function onCycleChosen(cycle: CycleOption) {
  if (cfg.value.bins.length > 0) {
    try {
      await ElMessageBox.confirm(
        `将按周期「${cycle.projectname} / ${cycle.name}」的等次重新生成轴档，现有轴档配置会被覆盖。是否继续？`,
        '导入绩效周期', { type: 'warning' });
    } catch { return; }
  }
  try {
    const grades = await listCycleGrades(cycle.id);
    if (!grades || grades.length === 0) { ElMessage.warning('该周期等次配置为空'); return; }
    if (grades.length > 6) { ElMessage.warning(`该周期等次 ${grades.length} 个，超过轴档上限 6，请手工合并`); return; }
    cfg.value.cycleId = cycle.id;
    cfg.value.bindCycle = true;
    (cfg.value as unknown as { cycleName?: string }).cycleName = `${cycle.projectname} / ${cycle.name}`;
    cfg.value.gradePool = grades;
    cfg.value.bins = grades.map((g, i) => ({
      binId: newBinId(),
      binName: g.gradeName || g.gradeKey,
      sortCode: i + 1,
      bindGrades: [g.gradeKey],
      quotaType: '0',
      quotaValue: null,
    }));
    commit();
    ElMessage.success(`已按等次生成 ${grades.length} 个轴档，可继续手动调整`);
  } catch { /* 请求层兜底 */ }
}

/** 清除周期：回到纯命名档，保留档名、清空等次绑定 */
function clearCycle() {
  cfg.value.cycleId = NONE;
  cfg.value.bindCycle = false;
  cfg.value.gradePool = [];
  cfg.value.bins.forEach((b) => { b.bindGrades = []; });
  commit();
}

function addBin() {
  const bin: AxisBin = {
    binId: newBinId(), binName: `档${cfg.value.bins.length + 1}`,
    sortCode: cfg.value.bins.length + 1, bindGrades: [], quotaType: '0', quotaValue: null,
  };
  cfg.value.bins.push(bin);
  commit();
}

function removeBin(i: number) {
  cfg.value.bins.splice(i, 1);
  commit();
}
</script>

<style scoped>
.tax {
  padding: 6px 0;
}
.tax-top {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.tax-cycle {
  color: var(--el-text-color-regular);
  font-size: 13px;
}
.tax-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.tax-bins {
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 60px;
}
.tax-bin {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border: 1px solid #e4e9f2;
  border-radius: 6px;
  background: #fafbfd;
}
.tax-bin__sort {
  width: 20px;
  text-align: center;
  color: var(--el-text-color-secondary);
}
.tax-bin__manual {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.tax-empty {
  color: #b3bccb;
  font-size: 13px;
  text-align: center;
  padding: 20px 0;
}
.tax-add {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 8px;
}
.tax-add__tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
