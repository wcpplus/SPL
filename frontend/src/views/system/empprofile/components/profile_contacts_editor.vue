<template>
  <!--视觉与动态表单明细分组（pf-group/pf-detail）完全对齐：卡片头+浅灰表头+整宽虚线添加按钮-->
  <div class="pf-group">
    <div class="pf-group-title">联系方式</div>
    <div class="pf-detail">
      <el-table :data="rows" size="small" border class="pf-detail-table">
        <el-table-column label="类型" min-width="130">
          <template #default="scope">
            <el-select v-if="!readonly" v-model="scope.row.model" placeholder="类型"
              @change="onModelChange(scope.row)">
              <el-option v-for="o in dic.CONTACT_MODEL_OPTIONS" :key="o.value" :label="o.label" :value="o.value" />
            </el-select>
            <span v-else class="pf-readonly">{{ dic.modelLabel(scope.row.model) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="号码/地址" min-width="200">
          <template #default="scope">
            <el-input v-if="!readonly" v-model="scope.row.contact" @input="sync"
              :class="{ 'cell-invalid': !isRowValid(scope.row) }"
              :placeholder="dic.modelOption(scope.row.model)?.placeholder || '先选类型'" />
            <span v-else>
              <span v-if="scope.row.contact" class="pf-readonly">{{ scope.row.contact }}</span>
              <span v-else class="pf-empty-val">—</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="首选" width="72" align="center">
          <template #default="scope">
            <el-radio v-if="!readonly" :model-value="primaryOf(scope.row.model)" :value="scope.row._k"
              title="设为该类型首选联系方式" @change="() => setPrimary(scope.row)">&nbsp;</el-radio>
            <el-icon v-else-if="scope.row.isprimary === '1'" color="#e6a23c"><StarFilled /></el-icon>
            <span v-else class="pf-empty-val">—</span>
          </template>
        </el-table-column>
        <el-table-column v-if="!readonly" width="56" align="center">
          <template #default="scope">
            <el-button text type="danger" size="small" icon="Delete" @click="removeRow(scope.$index)" />
          </template>
        </el-table-column>
        <template #empty><span class="pf-empty-val">暂无联系方式，点击下方按钮添加</span></template>
      </el-table>
      <el-button v-if="!readonly" class="pf-detail-add" size="small" type="primary" plain icon="Plus"
        @click="addRow">添加一行</el-button>
    </div>
  </div>
</template>
<script lang="ts">
/** 对外草稿行（随档案保存提交；与后端 LocalContactDto 小写口径一致） */
export interface ContactDraft {
  id?: string;
  model: string;
  contact: string;
  isprimary?: string;
  note?: string;
}
export default { name: 'ProfileContactsEditor' };
</script>
<script setup lang="ts">
import { reactive, watch } from 'vue';
//注意：不要用 deep watch(rows) 自动 emit——父组件回写 prop 会触发本组件重建 rows，
//重建又触发 emit，形成无限更新递归（Maximum recursive updates exceeded）。仅在用户操作点显式 sync。
import dic from '@/views/system/localcontacts/utils/dictinarys';

/** 内部编辑行（_k 仅前端 radio 区分用） */
interface ContactRow extends ContactDraft {
  _k: number;
}

const props = defineProps<{
  modelValue: ContactDraft[];
  readonly?: boolean;
}>();
const emit = defineEmits<{ (e: 'update:modelValue', v: ContactDraft[]): void }>();

const rows = reactive<ContactRow[]>([]);
let seq = 0;

/** 对外形态（不含前端 _k），用于判断父组件回写是否只是本地 emit 的回声 */
const shapeOf = (list: ContactDraft[]) => list.map(r =>
  `${r.id || ''}|${r.model}|${r.contact}|${r.isprimary || '0'}|${r.note || ''}`).join(';;');

watch(() => props.modelValue, (val) => {
  //外部数据（开窗加载）整体替换为草稿；编辑期组件内闭环，不被父级重渲染打断
  const incoming = (val || []).map(item => ({
    //服务端有效行必带 model；本地"添加一行"未选类型时保留空串（validate 时整行丢弃）
    id: item.id, model: item.model || '', contact: item.contact || '',
    isprimary: item.isprimary || '0', note: item.note || '',
  }));
  //本地 emit 的回声内容一致：不重建（避免逐字输入时表格行重建导致失焦）
  if (shapeOf(incoming) === shapeOf(rows)) return;
  rows.length = 0;
  for (const item of incoming) {
    rows.push({ ...item, _k: seq++ });
  }
}, { immediate: true });

const sync = () => {
  emit('update:modelValue', rows.map(r => ({
    id: r.id, model: r.model, contact: r.contact, isprimary: r.isprimary, note: r.note,
  })));
};

const addRow = () => {
  //不默认类型：误点"添加一行"后未触碰的行（类型值都空）validate 时自动丢弃，与明细组口径一致
  rows.push({ model: '', contact: '', isprimary: '0', note: '', _k: seq++ });
  sync();
};

/** 类型改投：本行若是首选，新类型组他行降格，避免同组双首选导致整单被后端拒绝 */
const onModelChange = (row: ContactRow) => {
  if (row.isprimary === '1') {
    for (const r of rows) {
      if (r._k !== row._k && r.model === row.model) r.isprimary = '0';
    }
  }
  sync();
};
const removeRow = (index: number) => {
  rows.splice(index, 1);
  sync();
};

/** 该类型当前首选行的 _k（radio v-model） */
const primaryOf = (model: string) => rows.find(r => r.model === model && r.isprimary === '1')?._k;

const setPrimary = (row: ContactRow) => {
  for (const r of rows) {
    if (r.model === row.model) r.isprimary = r._k === row._k ? '1' : '0';
  }
  sync();
};

/** 半填行（有类型或有值但不完整/格式错）；值按 trim 后判定，与后端/提交口径一致 */
const isRowValid = (row: ContactRow): boolean => {
  const contact = (row.contact || '').trim();
  if (!row.model && !contact) return true;
  if (!row.model || !contact) return false;
  const opt = dic.modelOption(row.model);
  return !!opt && opt.pattern.test(contact);
};

/** 父窗保存前调用：返回剔除空行后的有效行；有半填/非法行返回 null 阻止保存 */
const validate = (): ContactDraft[] | null => {
  for (const row of rows) {
    if (!isRowValid(row)) return null;
  }
  return rows.filter(r => r.model && (r.contact || '').trim()).map(r => ({
    id: r.id, model: r.model, contact: (r.contact || '').trim(),
    isprimary: r.isprimary, note: r.note,
  }));
};

defineExpose({ validate });
</script>
<style scoped>
/*以下 .pf-* 与 profile_fields_render.vue 明细分组同一视觉语言（卡片头/表头/虚线添加按钮），
  两处各自 scoped 复制（只读档案面板亦同），未抽公共样式文件*/
.pf-group {
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: var(--el-bg-color);
  margin-bottom: 14px;
  overflow: hidden;/*卡片头底色不溢出圆角*/
}
.pf-group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  padding: 9px 12px;
  background: var(--el-fill-color-light);
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.pf-group-title::before {
  content: '';
  width: 3px;
  height: 12px;
  border-radius: 2px;
  background: var(--el-color-primary);
  flex-shrink: 0;
}
.pf-detail {
  padding: 12px;
}
.pf-detail-table {
  width: 100%;
}
/*明细表头：浅灰底+半粗体深色字*/
:deep(.pf-detail-table .el-table__header th.el-table__cell) {
  background: var(--el-fill-color-light);
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}
.pf-detail-add {
  margin-top: 8px;
  width: 100%;
  border-style: dashed;
}
.pf-readonly {
  font-size: 13px;
  line-height: 22px;
  color: var(--el-text-color-primary);
}
.pf-empty-val {
  color: var(--el-text-color-placeholder);
}
/*半填/格式错的行内输入框红框提示*/
.cell-invalid :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
</style>
