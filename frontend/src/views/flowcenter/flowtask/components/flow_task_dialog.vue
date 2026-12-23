<template>
  <el-dialog v-model="visible" :title="dialogTitle" width="min(600px, calc(100vw - 16px))" top="6vh"
    :close-on-click-modal="false" append-to-body class="fc-task-dialog"
    @close="emit('closed')">
    <!--会签进度：已办/待办/结论一览-->
    <div v-if="formData.countersign" class="fc-cs-summary">
      <div class="fc-cs-summary__head">
        <span class="fc-cs-summary__title">会签进度</span>
        <el-tag size="small" type="info" effect="plain">
          {{ formData.countersign.approveCount }} 同意 /
          {{ formData.countersign.rejectCount }} 拒绝 /
          {{ formData.countersign.pending }} 待办（共 {{ formData.countersign.total }}）
        </el-tag>
      </div>
      <div class="fc-cs-votes">
        <div v-for="v in formData.countersign.votes" :key="v.assigneekey + v.state"
          class="fc-cs-vote">
          <span class="fc-cs-vote__name">{{ v.assigneename }}</span>
          <el-tag size="small" :type="voteTagType(v.decision)" effect="plain">
            {{ voteLabel(v) }}
          </el-tag>
          <span v-if="v.donetime" class="fc-cs-vote__time">{{ formatTime(v.donetime) }}</span>
        </div>
      </div>
    </div>
    <div class="fc-dialog-body" v-loading="loadingFlag">
      <Profile_fields_render ref="renderRef" :groups="formData.formTree?.groups || []"
        :model-value="model" :file-metas="formData.fileMetas || {}"></Profile_fields_render>
    </div>
    <template #footer>
      <div class="fc-footer">
        <!--转交（左侧；代位模式不开放：转交仍走归属校验的本人端点）-->
        <el-button v-if="formData.allowTransfer === '1' && !isProxy" type="warning" plain
          icon="Switch" @click="openUserChoose">转交</el-button>
        <!--办理按钮（右侧：逐个渲染，点击带各自 value）-->
        <div class="fc-actions">
          <el-button v-for="(action, index) in formData.actions" :key="action.value"
            :type="index === 0 ? 'primary' : 'default'" :loading="submitting"
            @click="completeTask(action)">{{ action.label }}</el-button>
        </div>
      </div>
    </template>

    <!--选人（转交）-->
    <Localuser_choose ref="userChooseRef" :chooseHandle="onUserChosen"></Localuser_choose>

    <!--转交确认（可选备注）-->
    <el-dialog v-model="transferConfirm" title="转交确认" width="min(420px, calc(100vw - 24px))" append-to-body
      :close-on-click-modal="false">
      <el-form label-position="top">
        <el-form-item label="受让人">
          <el-input :model-value="transferUserName" readonly />
        </el-form-item>
        <el-form-item label="备注（可选）">
          <el-input v-model="transferComment" type="textarea" :rows="3" maxlength="500"
            show-word-limit placeholder="转交说明……" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferConfirm = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="doTransfer">确认转交</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>

<script setup lang="ts">
import Profile_fields_render from '@/views/system/empprofile/components/profile_fields_render.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import { computed, reactive, ref } from 'vue';
import { ElMessageBox } from 'element-plus';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { NodeAction, TaskFormData } from '@/views/flowcenter/types';

const emit = defineEmits<{ (e: 'saved'): void; (e: 'closed'): void }>();

/**
 * 端点前缀：默认 api/flowtask（本人待办，归属校验）；
 * 实例管理代位办理传 'api/flowinstance'（taskform→/taskform、complete→/proxy，无归属校验）。
 */
const props = withDefaults(defineProps<{ apiBase?: string }>(), { apiBase: 'api/flowtask' });
/**代位模式（apiBase 非默认）：隐藏转交按钮 */
const isProxy = computed(() => props.apiBase !== 'api/flowtask');

const visible = ref(false);
const loadingFlag = ref(false);
const submitting = ref(false);
const renderRef = ref();

const formData = reactive<Partial<TaskFormData>>({});
/**表单值：渲染组件原地读写；每次打开清空重建 */
const model = reactive<Record<string, unknown>>({});

const dialogTitle = computed(() =>
  '办理：' + (formData.nodename || '') + (formData.instanceTitle ? ' — ' + formData.instanceTitle : ''));

const resetModel = () => {
  Object.keys(model).forEach(k => delete model[k]);
};

const openWin = (taskid: string) => {
  visible.value = true;
  loadingFlag.value = true;
  resetModel();
  Object.keys(formData).forEach(k => delete formData[k as keyof TaskFormData]);
  farm2Request.submit(props.apiBase + '/taskform?taskid=' + encodeURIComponent(taskid),
    RequestTypeEnum.get, null)
    .then(response => {
      Object.assign(formData, response.data);
      Object.assign(model, (response.data as TaskFormData).model || {});
    })
    .catch((msg: string) => {
      notice.byError(msg);
      visible.value = false;
    }).finally(() => {
      loadingFlag.value = false;
    });
};

//---------------- 办理 ----------------

const completeTask = async (action: NodeAction) => {
  const result = await renderRef.value?.validate();
  if (!result?.valid) {
    //普通字段下方有内联错误；明细组错误挂分组卡片头，这里 toast 保证必有反馈
    if (result.message) notice.byError(result.message);
    return;
  }
  //防误触：全部决策按钮统一确认（先校验后确认，避免确认完又报校验错的双重打断；2026-10-16 拍板）
  try {
    await ElMessageBox.confirm(
      `确认提交【${action.label}】？提交后流程将继续流转，不可撤回。`,
      '提交确认',
      { type: 'warning', confirmButtonText: '确认提交', cancelButtonText: '再想想' });
  } catch {
    return;//用户取消
  }
  submitting.value = true;
  farm2Request.submit(isProxy.value ? props.apiBase + '/proxy' : props.apiBase + '/complete',
    RequestTypeEnum.post, null, {
    taskid: formData.taskid,
    actionValue: action.value,
    formData: model,
  }).then((response) => {
    notice.bySuccess('提交成功，后台处理中');
    //会签 CUSTOM：完成条件求值异常（节点未收口）时轻提示，避免办理人无感
    const csExprError = (response as unknown as { csExprError?: string })?.csExprError;
    if (csExprError) {
      notice.byInfo('完成条件求值异常，本次未收口：' + csExprError);
    }
    visible.value = false;
    emit('saved');
  }).catch((msg: unknown) => {
    //submit reject 的是 Error 对象：取 message；服务端校验失败（如登录名验重）
    //能匹配字段的在控件下方显红字，未匹配的仍 toast
    const text = msg instanceof Error ? msg.message : String(msg ?? '');
    if (!text || !renderRef.value?.applyServerErrors(text)) notice.byError(text || (msg as string));
  }).finally(() => {
    submitting.value = false;
  });
};

//---------------- 转交 ----------------

const userChooseRef = ref();
const transferConfirm = ref(false);
const transferTarget = ref('');
const transferUserName = ref('');
const transferComment = ref('');

const openUserChoose = () => {
  //localuser_choose 内部自带 openWin 触发不便（无 ref 方法也可），通过其暴露方法打开
  userChooseRef.value?.openWin(true);
};

/**选人回调（登录名数组；取第一个） */
const onUserChosen = (loginnames: string[], rows?: Array<{ NAME?: string }>) => {
  if (!loginnames || loginnames.length === 0) return;
  transferTarget.value = loginnames[0];
  //受让人框显示姓名（选人弹窗第二参数顺带带出），缺名兜底登录名；转交凭据仍用登录名
  transferUserName.value = rows?.[0]?.NAME || loginnames[0];
  transferComment.value = '';
  transferConfirm.value = true;
};

const doTransfer = () => {
  submitting.value = true;
  farm2Request.submit('api/flowtask/transfer', RequestTypeEnum.post, null, {
    taskid: formData.taskid,
    targetUserKey: transferTarget.value,
    comment: transferComment.value || null,
  }).then(() => {
    notice.bySuccess('已转交');
    transferConfirm.value = false;
    visible.value = false;
    emit('saved');
  }).catch((msg: string) => {
    notice.byError(msg);
  }).finally(() => {
    submitting.value = false;
  });
};

//---------------- 会签进度展示 ----------------

import type { CsVoteRowData } from '@/views/flowcenter/types';

/**投票标签：已同意/已拒绝/转交/待办/作废*/
const voteLabel = (v: CsVoteRowData): string => {
  if (v.state === '1') return '待办';
  if (v.decision === 'TRANSFER') return '已转交';
  const action = (formData.actions || []).find(a => a.value === v.decision);
  return action ? action.label : (v.state === '9' ? '已作废' : '已办理');
};
const voteTagType = (decision: string | null): 'success' | 'danger' | 'info' | 'warning' => {
  const action = (formData.actions || []).find(a => a.value === decision);
  if (action?.vote === 'approve') return 'success';
  if (action?.vote === 'reject') return 'danger';
  if (decision === 'TRANSFER') return 'warning';
  return 'info';
};
/**14 位时间 → yyyy-MM-dd HH:mm*/
const formatTime = (t: string): string =>
  `${t.slice(0, 4)}-${t.slice(4, 6)}-${t.slice(6, 8)} ${t.slice(8, 10)}:${t.slice(10, 12)}`;

defineExpose({ openWin });
</script>

<style scoped>
.fc-dialog-body {
  max-height: 56vh;
  overflow-y: auto;
  padding-right: 6px;
}

/*会签进度区*/
.fc-cs-summary {
  margin-bottom: 12px;
  padding: 10px 12px;
  background-color: var(--el-fill-color-light);
  border-radius: 6px;
}
.fc-cs-summary__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.fc-cs-summary__title {
  font-weight: 600;
  font-size: 13px;
}
.fc-cs-votes {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.fc-cs-vote {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}
.fc-cs-vote__name {
  min-width: 70px;
  color: var(--el-text-color-regular);
}
.fc-cs-vote__time {
  color: var(--el-text-color-secondary);
}
.fc-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.fc-actions {
  display: flex;
  gap: 10px;
}

/*窄屏适配（移动专项 D2：min() 近满宽弹窗；宽度已由 min() 原生自适应，此处只管布局）：
  body 不限高不内滚（随页面整条滚动，与门户弹窗同规则）；footer 纵排——办理按钮组整行均分在上、转交整行在下*/
@media (max-width: 640px) {
  .fc-dialog-body {
    max-height: none;
    overflow-y: visible;
    padding-right: 0;
  }
  .fc-footer {
    flex-direction: column-reverse;
    align-items: stretch;
    gap: 8px;
  }
  .fc-actions {
    width: 100%;
    gap: 8px;
  }
  .fc-actions .el-button {
    flex: 1;
    margin-left: 0;
  }
  .fc-footer > .el-button {
    width: 100%;
    margin-left: 0;
  }
}
</style>
