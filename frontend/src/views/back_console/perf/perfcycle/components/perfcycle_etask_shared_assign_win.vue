<template>
  <!--F7-S3 刀7 共评单人指派小窗（嵌套白底 el-dialog，蓝本=任务改派窗）：
      只选人+确认，不录原因；POST /api/perfetask/shared-assign（复用 086 点码）。
      与环评"指定/改派"集合编辑的本质差异：共评值在 perf_shared_score 无评价人维度，
      本窗只过户本 etask 责任人两列，不迁值、不动动态行；仅待评且窗口开放中可受理。-->
  <el-dialog :model-value="modelValue" title="共评单人指派" width="min(520px, 100vw - 16px)"
    append-to-body :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <el-form label-width="92px" @submit.prevent>
      <el-form-item label="被评人">
        <span>{{ objName || row?.SHEETID || '—' }}</span>
      </el-form-item>
      <el-form-item label="评价组">
        <span>{{ groupName || row?.GROUPID || '—' }}</span>
      </el-form-item>
      <el-form-item label="评价人通道">
        <span>{{ unitName || row?.UNITID || '—' }}</span>
      </el-form-item>
      <el-form-item label="当前责任人">
        <span>{{ row ? raterText(row) : '—' }}</span>
      </el-form-item>
      <el-form-item label="新责任人" required>
        <div class="saw-tags">
          <el-tag v-if="target" closable disable-transitions @close="clearTarget">
            {{ targetName ? `${targetName}（${target}）` : target }}
          </el-tag>
          <el-button type="primary" plain icon="Plus" @click="userRef?.openWin(true)">选择人员</el-button>
        </div>
      </el-form-item>
    </el-form>
    <div class="saw-hint">
      共评组全组合填一张当前值表：指派只把本任务的责任人过户给所选人员，已填共评内容与动态行原样保留、不迁移。
      仅待评且窗口开放中的任务可指派，已提交/已关闭请先重开。
    </div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!target || !row" @click="submit">确认指派</el-button>
    </template>
    <!--单选模式：隐藏勾选列，点行即选，回调仍返数组取首元素-->
    <Localuser_choose ref="userRef" single :choose-handle="onUserChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
//F7-S3 刀7 共评单人指派：POST api/perfetask/shared-assign（086，仅 4 型）；
//撞键/账号启用/任务态与窗口态闸由服务端点名。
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
  /** 管理面 /query 不富化组名，由宿主用冻结映射解析后传入 */
  groupName: string;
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

/** 共评匿名恒为中性 0，此函数实际走实名分支，保留同构兜底防数据异常 */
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
  farm2Request.submit(ETASK_API.sharedAssign, RequestTypeEnum.post, saving, body)
    .then(() => {
      notice.bySuccess('已指派，任务转由新责任人填写（记入审计）');
      emit('update:modelValue', false);
      emit('saved');
    })
    .catch((msg: Error) => notice.byError(msg.message))
    .finally(() => { saving.value = false; });
}
</script>

<style scoped>
.saw-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.saw-hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  padding-left: 92px;
}
</style>
