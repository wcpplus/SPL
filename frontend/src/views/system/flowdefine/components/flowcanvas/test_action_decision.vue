<template>
  <el-dialog v-model="visible" :title="'业务动作决策 · ' + (action?.actionTitle || action?.nodeTitle)"
    width="660px" append-to-body :close-on-click-modal="false" class="decision-dialog">
    <el-form label-width="118px" v-loading="submitting" class="decision-form">
      <el-form-item label="处理方式">
        <el-radio-group v-model="outcome">
          <el-radio value="SUCCESS">模拟成功（回写输出）</el-radio>
          <el-radio value="FAIL">模拟失败（走失败分支）</el-radio>
          <el-radio value="PASS">直接通过（不回写）</el-radio>
        </el-radio-group>
      </el-form-item>

      <!--模拟成功：按输出声明逐行填值；左标签=中文说明（悬停看变量key/类型）-->
      <template v-if="outcome === 'SUCCESS'">
        <el-form-item v-if="!outputRows.length" label="输出">
          <span class="tip">该动作未声明输出，将不回写变量</span>
        </el-form-item>
        <el-form-item v-for="row in outputRows" :key="row.name"
          :label="row.note || row.name">
          <!--岗位编码：统一 pick_field（显示岗位名、值取编码）-->
          <Pick_field v-if="row.vtype === 'P'"
            :model-value="row.value" :display-text="positionNames[row.name] || ''"
            placeholder="未选择" choose-text="选择岗位"
            @choose="openPositionPick(row)" @clear="clearPosition(row)" />
          <!--人员登录名：统一 pick_field（显示姓名、值取登录名）-->
          <Pick_field v-else-if="row.vtype === 'U'"
            :model-value="row.value" :display-text="userNames[row.name] || ''"
            placeholder="未选择" choose-text="选择人员"
            @choose="openUserPick(row)" @clear="clearUser(row)" />
          <!--其余类型（S/N/B）：文本输入 + 类型后缀-->
          <el-input v-else v-model="row.value" :placeholder="valueHint(row.vtype)">
            <template #append>
              <span class="vtype-tag" :title="row.name + '｜' + vtypeNote(row.vtype)">
                {{ row.vtype }}
              </span>
            </template>
          </el-input>
        </el-form-item>
        <el-form-item label="留痕备注">
          <el-input v-model="message" placeholder="可空" />
        </el-form-item>
      </template>

      <!--模拟失败：填失败原因（同一种 左标签/右控件 版式）-->
      <el-form-item v-if="outcome === 'FAIL'" label="失败原因">
        <el-input v-model="errorReason" type="textarea" :rows="2"
          placeholder="如：员工当前无有效主岗" />
      </el-form-item>

      <el-form-item v-if="outcome === 'FAIL' && !hasErrorEdge" label=" ">
        <span class="warn">当前节点未配置失败分支，模拟失败将使实例置为异常态。</span>
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="confirm">提交决策</el-button>
    </template>

    <!--岗位选择（单选；显示名称、值取岗位编码）-->
    <Hrposition_choose_win ref="positionChooseRef" :choosehandle="onPositionChosen" />
    <!--人员选择（单选；显示姓名、值取登录名）-->
    <Localuser_choose ref="userChooseRef" :single="true" :chooseHandle="onUserChosen" />
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue';
import type { AwaitingAction } from '@/views/flowcenter/types';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import notice from '@/components/msg/FarmNotice';
import Pick_field from '@/components/datas/pick_field.vue';
import Hrposition_choose_win from '@/views/back_console/hr/hrposition/components/hrposition_choose_win.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';

/**单行输出（声明 + 用户输入值） */
interface OutputRow {
  name: string;
  vtype: string;
  note: string;
  value: string;
}

const emit = defineEmits<{
  (e: 'decided'): void;
}>();

const visible = ref(false);
const submitting = ref(false);
const instanceId = ref('');
const action = ref<AwaitingAction | null>(null);
const hasErrorEdge = ref(false);

const outcome = ref<'SUCCESS' | 'FAIL' | 'PASS'>('SUCCESS');
const outputRows = ref<OutputRow[]>([]);
const message = ref('');
const errorReason = ref('');

const openWin = (id: string, awaiting: AwaitingAction, errorEdge: boolean) => {
  instanceId.value = id;
  action.value = awaiting;
  hasErrorEdge.value = errorEdge;
  outcome.value = 'SUCCESS';
  message.value = '';
  errorReason.value = '';
  outputRows.value = awaiting.outputs.map(o => ({
    name: o.name, vtype: o.vtype, note: o.note, value: '',
  }));
  //清空上一次的岗位/人员名称显示
  for (const key of Object.keys(positionNames)) delete positionNames[key];
  for (const key of Object.keys(userNames)) delete userNames[key];
  visible.value = true;
};
//暴露 openWin 供父组件（flow_test_panel）通过 ref 调用
defineExpose({ openWin });

//---------------- 岗位选择（P 类型） ----------------
const positionChooseRef = ref();
/**正在选岗位的输出行 name */
let positionPickingFor = '';
/**输出行 name→选中岗位名称（输入框显示名称、value 存编码） */
const positionNames = reactive<Record<string, string>>({});

const openPositionPick = (row: OutputRow) => {
  positionPickingFor = row.name;
  positionChooseRef.value?.openWin(true);
};

const onPositionChosen = (rows: { ID: string; NAME: string; CODE: string }[]) => {
  const chosen = rows[0];
  if (!chosen) return;
  const target = outputRows.value.find(r => r.name === positionPickingFor);
  if (target) {
    target.value = chosen.CODE;//提交值=岗位编码
    positionNames[target.name] = chosen.NAME;
  }
};

const clearPosition = (row: OutputRow) => {
  row.value = '';
  delete positionNames[row.name];
};

//---------------- 人员选择（U 类型） ----------------
const userChooseRef = ref();
let userPickingFor = '';
/**输出行 name→选中人员姓名（显示姓名、value 存登录名） */
const userNames = reactive<Record<string, string>>({});

const openUserPick = (row: OutputRow) => {
  userPickingFor = row.name;
  userChooseRef.value?.openWin(true);
};

const onUserChosen = (loginnames: string[]) => {
  const loginname = loginnames[0];
  if (!loginname) return;
  const target = outputRows.value.find(r => r.name === userPickingFor);
  if (target) {
    target.value = loginname;//提交值=登录名
    userNames[target.name] = loginname;//先退显登录名，查到姓名后替换
    resolveUserName(loginname, target.name);
  }
};

const clearUser = (row: OutputRow) => {
  row.value = '';
  delete userNames[row.name];
};

/**选人后按登录名单查姓名（查不到保留登录名退显；不预载全量人员） */
const resolveUserName = (loginname: string, rowName: string) => {
  farm2Request.search('api/localuser/query',
    { page: 1, pageSize: 1, rules: [{ key: 'LOGINNAME', value: loginname, compara: '=' }] },
    ref(false))
    .then((result) => {
      const rows = result.data as { LOGINNAME: string; NAME: string }[];
      //仅当该行仍选中同一登录名时替换（防止查询期间已改选/清除）
      const row = outputRows.value.find(o => o.name === rowName);
      if (rows.length > 0 && row?.value === loginname) {
        userNames[rowName] = rows[0].NAME;
      }
    }).catch(() => { });
};

const vtypeNote = (vtype: string): string => ({
  S: '文本', N: '数字', B: '布尔', U: '用户（登录名）', P: '岗位（编码）',
} as Record<string, string>)[vtype] || vtype;

const valueHint = (vtype: string): string => `请输入${vtypeNote(vtype)}值`;

const confirm = () => {
  const outputs: Record<string, string> = {};
  if (outcome.value === 'SUCCESS') {
    for (const row of outputRows.value) {
      //空行不提交（未填=该输出不赋值；避免后端把空串转成 false/报错）
      if (row.value.trim() !== '') outputs[row.name] = row.value;
    }
  }
  submitting.value = true;
  farm2Request.submit(
    'api/flowstart/test/action-decision',
    RequestTypeEnum.post, submitting,
    {
      instanceId: instanceId.value,
      //v0.10.0 F2：支路节点定位（并行时实例游标停在 fork，必须显式传）
      nodeid: action.value?.nodeId,
      outcome: outcome.value,
      ...(outcome.value === 'SUCCESS'
        ? { outputs, message: message.value }
        : outcome.value === 'FAIL'
          ? { errorReason: errorReason.value }
          : {}),
    },
  ).then(() => {
    notice.bySuccess('决策已提交');
    visible.value = false;
    emit('decided');
  }).catch((msg: string) => notice.byError(msg));
};
</script>

<style scoped>
/*加大弹窗左右内边距（整窗更舒展，输入框占满内容区）*/
:deep(.el-dialog__body) {
  padding: 12px 28px 20px;
}
/*各表单项行距统一*/
.decision-form :deep(.el-form-item) {
  margin-bottom: 18px;
}
.decision-form :deep(.el-form-item__label) {
  line-height: 32px;
}
/*类型后缀（悬停显示 变量key｜类型含义）*/
.vtype-tag {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.warn {
  font-size: 12px;
  color: var(--el-color-warning);
}
</style>
