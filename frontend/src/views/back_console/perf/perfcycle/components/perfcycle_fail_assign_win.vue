<template>
  <!--F2a-3 失败台账指派小窗（嵌套白底 el-dialog；人员选择复用系统 localuser 选择器，回传 loginname）-->
  <el-dialog :model-value="modelValue" :title="isAppend ? '追加指派评价人' : '指派评价人'"
    width="min(520px, 100vw - 16px)" append-to-body :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <el-form label-width="92px" @submit.prevent>
      <el-form-item label="被评人">
        <span>{{ failRow?.OBJNAME || failRow?.SHEETID }}</span>
      </el-form-item>
      <el-form-item label="评价人单元">
        <span>{{ unitName }}</span>
      </el-form-item>
      <el-form-item label="指派评价人" required>
        <div class="faw-tags">
          <el-tag v-for="login in selected" :key="login" closable disable-transitions
            @close="removeLogin(login)">
            {{ userNameMap[login] ? `${userNameMap[login]}（${login}）` : login }}
          </el-tag>
          <el-button type="primary" plain icon="Plus" @click="userRef?.openWin(true)">选择人员</el-button>
        </div>
      </el-form-item>
    </el-form>
    <div class="faw-hint">
      <template v-if="isAppend">下方标签为该单元当前已指派的全部评价人，可继续追加；重复提交不产生新任务。</template>
      <template v-else>指派后立即物化评价任务（待评价态）；可多次追加指派，停用/离职/接口账号服务端硬拒。</template>
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!selected.length"
        @click="submit">确认指派</el-button>
    </template>
    <Localuser_choose ref="userRef" :choose-handle="onUsersChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
//F2a-3 台账指派：POST api/perfcycle/fails/assign；姓名反查与 postscope_editor 同通道。
import { ref, reactive, watch, computed } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import type { FailRow, FailHandleResult } from '../utils/perfcycle';

const props = defineProps<{
  modelValue: boolean;
  failRow?: FailRow;
  unitName: string;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'saved', result: FailHandleResult): void;
}>();

const userRef = ref<InstanceType<typeof Localuser_choose>>();
const selected = ref<string[]>([]);
const saving = ref(false);
const userNameMap = reactive<Record<string, string>>({});

/** 已指派台账（FSTATE=2）走追加语义：全量回显当前在评评价人 */
const isAppend = computed(() => props.failRow?.FSTATE === '2');

//每次开窗清空上一轮选择；已指派行回显完整 ASSIGNEES（ASSIGNKEY 仅首个，作老数据兜底）
watch(() => props.modelValue, (open) => {
  if (!open) { return; }
  selected.value = [];
  const assignees = props.failRow?.ASSIGNEES ?? [];
  if (assignees.length) {
    for (const a of assignees) {
      selected.value.push(a.login);
      userNameMap[a.login] = a.name || a.login;
    }
  } else if (props.failRow?.ASSIGNKEY && props.failRow.ASSIGNKEY !== 'NONE') {
    selected.value = [props.failRow.ASSIGNKEY];
    loadUserName(props.failRow.ASSIGNKEY);
  }
});

function onUsersChosen(logins: string[]) {
  for (const login of logins) {
    if (!selected.value.includes(login)) {
      selected.value.push(login);
      loadUserName(login);
    }
  }
}

function removeLogin(login: string) {
  selected.value = selected.value.filter((x) => x !== login);
}

function loadUserName(login: string) {
  if (userNameMap[login]) { return; }
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: login, compara: '=' }] } as unknown as DataQuery)
    .then((result: DataResult) => {
      const row = (result.data as { NAME?: string }[])[0];
      if (row?.NAME) { userNameMap[login] = row.NAME; }
    }).catch(() => { /*回退登录名*/ });
}

function submit() {
  if (!props.failRow || !selected.value.length) { return; }
  saving.value = true;
  farm2Request.submit('api/perfcycle/fails/assign', RequestTypeEnum.post, saving,
    { failid: props.failRow.ID, raterkeys: selected.value }, 0)
    .then((resp: unknown) => {
      const r = (resp as { data?: FailHandleResult }).data;
      //零新增（所选人员均已在评）给明确 info 提示，区别于真正建任务的成功反馈
      if (r && r.etaskAdded === 0 && r.etaskReopened === 0) {
        notice.byInfo('所选评价人均已指派，未产生新任务');
      } else {
        notice.bySuccess(r
          ? `指派完成：新增任务 ${r.etaskAdded}、重开任务 ${r.etaskReopened}`
          : '指派完成');
      }
      emit('update:modelValue', false);
      if (r) { emit('saved', r); }
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { saving.value = false; });
}
</script>

<style scoped>
.faw-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}
.faw-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  padding-left: 92px;
}
</style>
