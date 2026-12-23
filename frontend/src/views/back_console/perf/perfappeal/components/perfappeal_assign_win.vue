<template>
  <!--分派/改派（点码 130；候选人=启用且持 perfAppeal.handle，空态红色告警＋授权指引）-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="min(560px, calc(100vw - 16px))" :show-save="false"
    :before-close="onBeforeClose">
    <template #footer>
      <el-button @click="visible = false">取 消</el-button>
      <el-button type="primary" :loading="submitting" :disabled="candidates.length === 0"
        @click="onConfirm">确认分派</el-button>
    </template>
    <div v-loading="loading">
      <el-alert v-if="!loading && candidates.length === 0" type="error" :closable="false" show-icon
        class="aw-alert"
        title="当前没有可选处理人：没有启用账号持有「申诉处理（perfAppeal.handle）」权限"
        description="请先到角色管理为相应角色勾选申诉处理菜单，或启用被停用的处理账号后再试。" />
      <el-descriptions v-if="current" :column="1" border size="small" class="aw-desc">
        <el-descriptions-item label="被考核人">{{ current.objname }}</el-descriptions-item>
        <el-descriptions-item label="考核周期">{{ current.cycleName ?? current.cycleId }}</el-descriptions-item>
        <el-descriptions-item label="当前状态">{{ current.astateName }}</el-descriptions-item>
        <el-descriptions-item v-if="current.resolverName" label="现处理人">
          {{ current.resolverName }}（改派后由新处理人接手）
        </el-descriptions-item>
        <el-descriptions-item v-if="versionCount > 0" label="结果变更">
          <el-tag size="small" type="warning" effect="plain">本考核表结果已变更 {{ versionCount }} 次</el-tag>
        </el-descriptions-item>
      </el-descriptions>
      <el-form label-position="top" class="aw-form">
        <el-form-item required>
          <template #label>
            <span class="aw-label-text">
              分派处理人
              <!--候选人来源说明：悬浮气泡，范式同校准页帮助问号（灰→主色、help 光标）-->
              <el-tooltip effect="light" placement="top"
                content="候选人为账号启用、且拥有「申诉处理」菜单的账号，管理员默认在列；停用账号和接口账号不显示。需要新增人选时，到角色管理为对应角色勾选权限。">
                <el-icon class="aw-label-help"><QuestionFilled /></el-icon>
              </el-tooltip>
            </span>
            <span v-if="fieldError" class="aw-error">{{ fieldError }}</span>
          </template>
          <el-select v-model="resolverKey" filterable placeholder="请选择处理人" class="aw-select"
            :disabled="candidates.length === 0">
            <el-option v-for="c in candidates" :key="c.userKey" :label="`${c.name}（${c.userKey}）`"
              :value="c.userKey" />
          </el-select>
        </el-form-item>
      </el-form>
    </div>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { QuestionFilled } from '@element-plus/icons-vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import { appealApi, type HandlerCandidate, type ReceiptRow } from '../utils/perfappeal';

const emit = defineEmits<{ (e: 'changed'): void; (e: 'closed'): void }>();

const visible = ref(false);
const loading = ref(false);
const submitting = ref(false);
const candidates = ref<HandlerCandidate[]>([]);
const resolverKey = ref('');
const fieldError = ref('');
const versionCount = ref(0);
const current = ref<ReceiptRow | null>(null);

const winTitle = computed(() =>
  current.value?.astate === '1' ? '分派申诉处理人' : '改派申诉处理人');

async function openWin(row: ReceiptRow): Promise<void> {
  current.value = row;
  visible.value = true;
  resolverKey.value = '';
  fieldError.value = '';
  versionCount.value = 0;
  candidates.value = [];
  loading.value = true;
  try {
    //候选人与总台详情并行：详情提供结果变更次数提示
    const [people, detail] = await Promise.all([
      appealApi.handlerCandidates(),
      appealApi.receiptView(row.appealId),
    ]);
    candidates.value = people;
    versionCount.value = detail.sheetVersionCount;
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    loading.value = false;
  }
}

function onBeforeClose(done: () => void): void {
  if (submitting.value) {
    return;
  }
  done();
}

async function onConfirm(): Promise<void> {
  if (!current.value) {
    return;
  }
  if (!resolverKey.value) {
    fieldError.value = '请选择处理人';
    return;
  }
  fieldError.value = '';
  submitting.value = true;
  try {
    await appealApi.assign(current.value.appealId, { resolverKey: resolverKey.value });
    notice.bySuccess(current.value.astate === '1' ? '申诉已分派' : '申诉已改派');
    visible.value = false;
    emit('changed');
  } catch (e) {
    notice.byError((e as Error).message);
  } finally {
    submitting.value = false;
  }
}

function closeWin(): void {
  visible.value = false;
}

/**门户 singleton 关闭回写；后台原页面不监听 closed，行为不变 */
watch(visible, (value) => {
  if (!value) emit('closed');
});

defineExpose({ openWin, closeWin });
</script>

<style scoped>
.aw-alert {
  margin-bottom: 14px;
}
.aw-desc {
  margin-bottom: 12px;
}
.aw-form {
  margin-top: 4px;
}
.aw-select {
  width: 100%;
}
.aw-label-text {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.aw-label-help {
  color: var(--el-text-color-placeholder);
  font-size: 15px;
  cursor: help;
}
.aw-label-help:hover {
  color: var(--el-color-primary);
}
.aw-error {
  margin-left: 10px;
  color: var(--el-color-danger);
  font-size: 12px;
  font-weight: normal;
}
</style>
