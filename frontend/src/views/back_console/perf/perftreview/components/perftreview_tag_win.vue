<template>
  <!-- 人才标签小编辑窗：字典启用项 + 当前历史停用项并集；保存的是目标标签全集 -->
  <el-dialog v-model="visible" :title="`编辑人才标签${memberName ? ' - ' + memberName : ''}`"
    width="520px" append-to-body :close-on-click-modal="false" :close-on-press-escape="!saving">
    <div v-loading="loading" class="tt-body">
      <el-checkbox-group v-model="selected" class="tt-options">
        <el-checkbox v-for="option in options" :key="option.keyid" :value="option.keyid" class="tt-option">
          {{ option.name }}<span v-if="option.inactive" class="tt-inactive">（已停用，保留或撤销）</span>
        </el-checkbox>
      </el-checkbox-group>
      <div v-if="!loading && options.length === 0" class="tt-empty">暂无可用人才标签，请先在数据字典中配置</div>
    </div>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import { ElMessage } from 'element-plus';
import { loadTalentTagOptions, saveTags } from '../utils/perftreview';
import type { TreviewTag } from '../utils/perftreview';

interface TagOptionView {
  keyid: string;
  name: string;
  inactive: boolean;
}

const emit = defineEmits<{ (e: 'saved', tags: TreviewTag[]): void }>();
const visible = ref(false);
const loading = ref(false);
const saving = ref(false);
const selected = ref<string[]>([]);
const options = ref<TagOptionView[]>([]);
const memberName = ref('');
const treviewId = ref('');
const memberKey = ref('');

async function openWin(id: string, key: string, name: string, current: TreviewTag[]) {
  treviewId.value = id;
  memberKey.value = key;
  memberName.value = name;
  selected.value = current.map((tag) => tag.tagkey);
  options.value = [];
  visible.value = true;
  loading.value = true;
  try {
    const dict = await loadTalentTagOptions();
    const activeKeys = new Set(dict.map((item) => item.keyid));
    options.value = dict.map((item) => ({ keyid: item.keyid, name: item.name, inactive: false }));
    // 已删除/停用的历史标签仍展示名称快照，允许保留或撤销，但不能从字典新增同类项。
    for (const tag of current) {
      if (!activeKeys.has(tag.tagkey)) {
        options.value.push({ keyid: tag.tagkey, name: tag.tagnamesnap, inactive: true });
      }
    }
  } catch (e) {
    // 父字典停用时不能新增选择，但历史标签仍需可保留或撤销；同时避免残留上一次打开的字典项。
    options.value = current.map((tag) => ({ keyid: tag.tagkey, name: tag.tagnamesnap, inactive: true }));
    ElMessage.error((e as Error).message);
  } finally {
    loading.value = false;
  }
}

async function save() {
  saving.value = true;
  try {
    const rows = await saveTags(treviewId.value, memberKey.value, selected.value);
    ElMessage.success('人才标签已保存');
    emit('saved', rows);
    visible.value = false;
  } catch (e) {
    ElMessage.error((e as Error).message);
  } finally {
    saving.value = false;
  }
}

defineExpose({ openWin });
</script>

<style scoped>
.tt-body { min-height: 100px; max-height: 420px; overflow-y: auto; }
.tt-options { display: flex; flex-direction: column; gap: 4px; }
.tt-option { height: 34px; margin-right: 0; }
.tt-inactive { color: var(--el-text-color-secondary); font-size: 12px; }
.tt-empty { color: var(--el-text-color-secondary); padding: 24px 0; text-align: center; }
</style>
