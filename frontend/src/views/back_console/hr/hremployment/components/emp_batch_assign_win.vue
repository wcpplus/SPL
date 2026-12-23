<template>
  <el-dialog v-model="isOpenWin" :title="'批量定岗/调岗（' + results.length + ' 人）'" width="640px" append-to-body
    :close-on-click-modal="!submitting" :show-close="!submitting">
    <!--目标表单（提交后锁定）-->
    <el-form :model="form" label-width="90px" ref="ruleFormRef" :disabled="submitting">
      <el-form-item label="目标岗位" prop="positionid" :rules="v.getRules(true)">
        <el-select v-model="form.positionid" placeholder="所有人将定岗/调岗到该岗位" filterable style="width: 100%;">
          <el-option v-for="node in positionOptions" :key="node.ID"
            :label="node.NAME + '（' + (node.ORGNAME || node.CODE) + '）'" :value="node.ID" />
        </el-select>
      </el-form-item>
      <el-form-item label="变动类型" prop="changetype" :rules="v.getRules(true)">
        <el-select v-model="form.changetype" style="width: 100%;">
          <el-option value="2" label="调岗" />
          <el-option value="4" label="晋升/降级" />
        </el-select>
        <div class="form-tip">对已有主岗的人按所选类型调岗；无主岗的人自动按"入职"定岗</div>
      </el-form-item>
      <el-form-item label="生效日期" prop="startdate" :rules="v.getRules(true)">
        <el-date-picker v-model="form.startdate" type="date" value-format="YYYYMMDD" style="width: 100%;" />
        <div class="form-tip">有主岗的人，旧岗位任职将自动结束于生效日前一天</div>
      </el-form-item>
      <el-form-item label="备注" prop="note" :rules="v.getRules(false, 0, 512)">
        <el-input v-model="form.note" autosize type="textarea" placeholder="如：组织架构调整批量划入" />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="submitting"
          :disabled="started && failCount === 0"
          @click="onSubmitForm(startOrRetry)">
          {{ !started ? '开始执行（逐人提交）' : (failCount > 0 ? '重试失败行（' + failCount + '）' : '已执行') }}
        </el-button>
        <span v-if="submitting" class="progress-tip">执行中 {{ doneCount }}/{{ runTotal }}，请勿关闭…</span>
      </el-form-item>
    </el-form>
    <!--逐人结果-->
    <div class="result-title">人员与结果</div>
    <el-table :data="results" size="small" max-height="280" :stripe="true">
      <el-table-column label="姓名" min-width="110">
        <template #default="scope">{{ scope.row.username || scope.row.userkey }}</template>
      </el-table-column>
      <el-table-column label="登录名" min-width="100" prop="userkey" />
      <el-table-column label="方式" width="80">
        <template #default="scope">
          <el-tag size="small" :type="scope.row.hasMain ? 'warning' : 'success'" effect="plain">
            {{ scope.row.hasMain ? '调岗' : '定岗' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="结果" min-width="180">
        <template #default="scope">
          <span v-if="scope.row.status === 'wait'" class="st-wait">待执行</span>
          <span v-else-if="scope.row.status === 'ok'" class="st-ok">✓ 成功</span>
          <span v-else class="st-fail" :title="scope.row.msg">✗ {{ scope.row.msg }}</span>
        </template>
      </el-table-column>
    </el-table>
    <template #footer>
      <el-button :disabled="submitting" @click="closeWin">关闭</el-button>
    </template>
  </el-dialog>
</template>
<script lang="ts" setup>
//------------------------------------------------------------------------------------
//批量定岗/调岗弹窗：选中多人调到同一岗位（逐人事务提交，逐人结果回报，失败不中断）
import { computed, reactive, ref } from 'vue';
import v from '@/hook/farmFormValids';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import type { DataResult } from '@/types/commons/DataResult';
import { ElMessageBox } from 'element-plus';
import dic from '../utils/dictinarys';

interface BatchUser {
  userkey: string; username?: string; hasMain: boolean;
}
interface ResultRow extends BatchUser {
  status: 'wait' | 'ok' | 'fail'; msg?: string;
}

const ruleFormRef = ref();
const isOpenWin = ref(false);
const submitting = ref(false);
const doneCount = ref(0);
const started = ref(false);//是否已执行过（首轮 vs 重试）
const runTotal = ref(0);//本轮待执行数（进度分母）
const results = ref<ResultRow[]>([]);
const failCount = computed(() => results.value.filter(r => r.status === 'fail').length);
const positionOptions = ref<{ ID: string, NAME: string, CODE: string, ORGNAME: string }[]>([]);
let onDone: (() => void) | undefined;//执行完毕回调（调用方刷新列表）

const form = reactive({
  positionid: '',
  changetype: '2',
  startdate: dic.today(),
  note: '',
});

/**
 * 打开窗口
 */
const openWin = (users: BatchUser[], doneCallback?: () => void) => {
  results.value = users.map(u => ({ ...u, status: 'wait' as const }));
  onDone = doneCallback;
  submitting.value = false;
  doneCount.value = 0;
  started.value = false;
  runTotal.value = users.length;
  form.positionid = '';
  form.changetype = '2';
  form.startdate = dic.today();
  form.note = '';
  isOpenWin.value = true;
  loadPositions();
}

/**
 * 加载开放岗位选项
 */
const loadPositions = () => {
  farm2Request.search('api/hrposition/query', { page: 1, pageSize: 500, rules: [{ key: 'STATE', value: '1', compara: '=' }], sorts: [{ field: 'SORTCODE', sort_type: 'ASC' }] }, ref(false))
    .then((result: DataResult) => {
      positionOptions.value = result.data as { ID: string, NAME: string, CODE: string, ORGNAME: string }[];
    }).catch((msg: string) => { notice.byError(msg); });
}

/**
 * 首轮执行 / 失败行重试：
 * 首轮=全部待执行，先做一次简要确认；重试=仅上轮失败的人，各自独立事务，失败不中断
 */
const startOrRetry = async () => {
  const isFirst = !started.value;
  const targets = isFirst
    ? results.value.filter(r => r.status === 'wait')
    : results.value.filter(r => r.status === 'fail');
  if (isFirst) {
    try {
      await ElMessageBox.confirm(
        '将对 ' + targets.length + ' 人逐人办理：目标岗位「' + form.positionid + '」，生效日 ' + form.startdate
          + '。\n有主岗者调岗、无主岗者入职定岗。确认开始？',
        '执行确认', { icon: 'QuestionFilled', confirmButtonText: '开始执行', cancelButtonText: '取消' });
    } catch { return; }
  }
  started.value = true;
  runTotal.value = targets.length;
  submitting.value = true;
  doneCount.value = 0;
  for (const row of targets) {
    row.status = 'wait';
    row.msg = '';
    try {
      await farm2Request.submit('api/hrempposition/' + (row.hasMain ? 'transfer' : 'assign'), RequestTypeEnum.post, ref(false), {
        userkey: row.userkey,
        positionid: form.positionid,
        changetype: row.hasMain ? form.changetype : '1',
        startdate: form.startdate,
        managerkey: '',
        note: form.note,
      });
      row.status = 'ok';
    } catch (msg) {
      row.status = 'fail';
      row.msg = String(msg);
    }
    doneCount.value++;
  }
  submitting.value = false;
  const okNum = results.value.filter(r => r.status === 'ok').length;
  const failNum = results.value.filter(r => r.status === 'fail').length;
  if (failNum === 0) {
    notice.bySuccess('全部成功：' + okNum + ' 人');
  } else {
    notice.byInfo('完成：成功 ' + okNum + ' 人，失败 ' + failNum + ' 人（可重试失败行，原因见列表）');
  }
  onDone?.();
}

/**
 * 关闭（执行完毕时回调已触发，直接关）
 */
const closeWin = () => {
  isOpenWin.value = false;
}

/**
 * 校验表单，准备提交
 */
const onSubmitForm = async (func: () => void) => {
  await ruleFormRef.value.validate((valid: boolean) => { if (valid) { func() } });
}

defineExpose({ openWin });
</script>
<style scoped>
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 18px;
}

.progress-tip {
  margin-left: 10px;
  font-size: 12px;
  color: var(--el-color-warning);
}

.result-title {
  font-size: 13px;
  font-weight: 600;
  margin: 4px 0 8px;
}

.st-wait {
  color: var(--el-text-color-secondary);
}

.st-ok {
  color: var(--el-color-success);
}

.st-fail {
  color: var(--el-color-danger);
  font-size: 12px;
}
</style>
