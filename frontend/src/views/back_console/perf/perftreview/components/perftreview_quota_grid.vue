<template>
  <!-- 格子配额预览（第二步）：按两轴档数渲染 N×M 格子，点格子在下方展开配额编辑条 -->
  <div class="qg">
    <div class="qg-title">格子配额<span class="qg-tip">（点击格子设置人数/比例上限，不设=不限；按格子位次存储，复制自动跟随）</span></div>
    <div v-if="axisX.bins.length === 0 || axisY.bins.length === 0" class="qg-empty">请先配好两轴轴档，即可在此设置各格配额</div>
    <template v-else>
      <div class="qg-grid" :style="gridStyle">
        <template v-for="by in axisY.bins" :key="by.binId">
          <div v-for="bx in axisX.bins" :key="bx.binId" class="qg-cell"
            :class="{ 'is-set': hasQuota(bx, by), 'is-readonly': readonly, 'is-editing': editingKey === keyOf(bx, by) }"
            @click="openEdit(bx, by)">
            <div class="qg-cell__name">{{ bx.binName }} × {{ by.binName }}</div>
            <div class="qg-cell__quota" :class="{ 'has-quota': hasQuota(bx, by) }">{{ quotaText(bx, by) }}</div>
          </div>
        </template>
      </div>

      <!-- 内联配额编辑条（避免嵌套弹窗层级遮挡） -->
      <div v-if="editingKey" class="qg-editor">
        <span class="qg-editor__name">{{ editName }}</span>
        <el-radio-group v-model="editType" size="small" :disabled="readonly">
          <el-radio value="0">不限</el-radio>
          <el-radio value="1">按人数</el-radio>
          <el-radio value="2">按比例(%)</el-radio>
        </el-radio-group>
        <el-input-number v-if="editType !== '0'" v-model="editValue" :min="1"
          :max="editType === '2' ? 100 : 99999" size="small" style="width: 120px;" />
        <el-button size="small" type="primary" :disabled="readonly" @click="saveEdit">确定</el-button>
        <el-button size="small" @click="editingKey = ''">取消</el-button>
        <span v-if="editType === '2'" class="qg-ratio-tip">比例分母=成员总数</span>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import type { AxisConfig, AxisBin, QuotaMap } from '../utils/perftreview';

const props = defineProps<{
  axisX: AxisConfig;
  axisY: AxisConfig;
  modelValue: QuotaMap;
  readonly?: boolean;
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: QuotaMap): void }>();

const editingKey = ref('');
const editName = ref('');
const editType = ref('0');
const editValue = ref<number>(1);

const gridStyle = computed(() => ({ gridTemplateColumns: `repeat(${props.axisX.bins.length}, minmax(120px, 1fr))` }));

const keyOf = (bx: AxisBin, by: AxisBin) => `${bx.sortCode},${by.sortCode}`;
const hasQuota = (bx: AxisBin, by: AxisBin) => {
  const q = props.modelValue[keyOf(bx, by)];
  return !!q && q.quotaType !== '0' && q.quotaValue != null;
};

function quotaText(bx: AxisBin, by: AxisBin): string {
  const q = props.modelValue[keyOf(bx, by)];
  if (!q || q.quotaType === '0' || q.quotaValue == null) { return '不限'; }
  return q.quotaType === '1' ? `≤ ${q.quotaValue} 人` : `≤ ${q.quotaValue}%`;
}

function openEdit(bx: AxisBin, by: AxisBin) {
  if (props.readonly) { return; }
  const key = keyOf(bx, by);
  editingKey.value = key;
  editName.value = `${bx.binName} × ${by.binName}`;
  const q = props.modelValue[key];
  editType.value = q?.quotaType || '0';
  editValue.value = q?.quotaValue ?? 1;
}

function saveEdit() {
  const next = { ...props.modelValue };
  if (editType.value === '0') {
    delete next[editingKey.value];
  } else {
    next[editingKey.value] = { quotaType: editType.value, quotaValue: editValue.value };
  }
  emit('update:modelValue', next);
  editingKey.value = '';
}
</script>

<style scoped>
.qg-title {
  font-weight: 600;
  margin-bottom: 8px;
  color: var(--el-text-color-primary);
}
.qg-tip {
  font-weight: 400;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.qg-empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 16px 0;
  text-align: center;
}
.qg-grid {
  display: grid;
  gap: 8px;
}
.qg-cell {
  border: 1px solid #d9e0ec;
  border-radius: 6px;
  background: #fff;
  padding: 8px 10px;
  cursor: pointer;
  transition: border-color 0.12s;
}
.qg-cell:hover {
  border-color: #4d70ce;
}
.qg-cell.is-set {
  border-color: #4d70ce;
  background: #f2f6ff;
}
.qg-cell.is-editing {
  border-color: #4d70ce;
  box-shadow: 0 0 0 2px rgba(77, 112, 206, 0.2);
}
.qg-cell.is-readonly {
  cursor: default;
}
.qg-cell__name {
  font-size: 13px;
  color: #3a4456;
}
.qg-cell__quota {
  font-size: 12px;
  color: #9aa3b5;
  margin-top: 2px;
}
.qg-cell__quota.has-quota {
  color: #4d70ce;
  font-weight: 600;
}
.qg-editor {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 10px;
  padding: 10px 12px;
  background: #f2f6ff;
  border: 1px solid #c8d6f5;
  border-radius: 6px;
}
.qg-editor__name {
  font-weight: 600;
  color: #2f3b52;
}
.qg-ratio-tip {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
