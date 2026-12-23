<template>
  <!--F3-4 任务改派单人小窗（嵌套白底 el-dialog，范式同 fail_assign_win）：
      只选人+确认，不录原因（D-59）；任务连同票/动态行整体过户，服务端归一待评态-->
  <el-dialog :model-value="modelValue" title="任务改派" width="min(520px, 100vw - 16px)" append-to-body
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <el-form label-width="92px" @submit.prevent>
      <el-form-item label="被评人">
        <span>{{ objName || row?.SHEETID || '—' }}</span>
      </el-form-item>
      <el-form-item label="评分单元">
        <span>{{ unitName || row?.UNITID || '—' }}</span>
      </el-form-item>
      <el-form-item label="当前评价人">
        <span>{{ row ? raterText(row) : '—' }}</span>
      </el-form-item>
      <el-form-item label="新评价人" required>
        <div class="erw-tags">
          <el-tag v-if="target" closable disable-transitions @close="clearTarget">
            {{ targetName ? `${targetName}（${target}）` : target }}
          </el-tag>
          <el-button type="primary" plain icon="Plus" @click="userRef?.openWin(true)">选择人员</el-button>
        </div>
      </el-form-item>
    </el-form>
    <div class="erw-hint">
      改派后任务连同已填评分、动态行整体转交给新评价人并转回待评价；窗口已关时新评价人凭特许标记仍可交票。
      同组其他单元还有该评价人在途任务时服务端将拦截，请先逐单元处理。
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!target || !row" @click="submit">确认改派</el-button>
    </template>
    <!--单选模式：隐藏勾选列，点行即选，回调仍返数组取首元素-->
    <Localuser_choose ref="userRef" single :choose-handle="onUserChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
//F3-4 任务改派：POST api/perfetask/reassign；撞键/兄弟任务/账号闸错误由服务端点名。
import { ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { ETASK_API, anonymousRaterLabel, type EtaskRow, type ReassignBody }
  from '../../perfetask/utils/perfetask';

const props = defineProps<{
  modelValue: boolean;
  /** 源任务行（关窗时保留旧值仅为退出动画不闪空） */
  row: EtaskRow | null;
  objName: string;
  unitName: string;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'saved'): void;
}>();

const userRef = ref<InstanceType<typeof Localuser_choose>>();
const target = ref('');
const targetName = ref('');
const saving = ref(false);

//每次开窗清空上一轮选择，防对陈旧行误提交
watch(() => props.modelValue, (open) => {
  if (open) {
    target.value = '';
    targetName.value = '';
  }
});

/** 匿名单元管理处置显真名（本窗仅 090 管理员可达，不过匿名器）；raterText 与列表件同口径 */
function raterText(row: EtaskRow): string {
  if (row.ANONYMOUS === '1') {
    return anonymousRaterLabel(row.ID);
  }
  return row.RATERNAME || row.RATERKEY;
}

function onUserChosen(logins: string[]) {
  const login = logins[0];
  if (!login) {
    return;
  }
  target.value = login;
  loadUserName(login);
}

function clearTarget() {
  target.value = '';
  targetName.value = '';
}

/** 姓名反查（蓝本 fail_assign_win.loadUserName），查询失败回退登录名 */
function loadUserName(login: string) {
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: login, compara: '=' }] } as unknown as DataQuery)
    .then((result: DataResult) => {
      const row = (result.data as { NAME?: string }[])[0];
      if (row?.NAME) {
        targetName.value = row.NAME;
      }
    }).catch(() => { /*回退登录名*/ });
}

function submit() {
  if (!props.row || !target.value) {
    return;
  }
  const body: ReassignBody = { id: props.row.ID, targetRaterKey: target.value };
  saving.value = true;
  farm2Request.submit(ETASK_API.reassign, RequestTypeEnum.post, saving, body)
    .then(() => {
      notice.bySuccess('已改派，任务转由新评价人填写（记入审计）');
      emit('update:modelValue', false);
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { saving.value = false; });
}
</script>

<style scoped>
.erw-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.erw-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  padding-left: 92px;
}
</style>
