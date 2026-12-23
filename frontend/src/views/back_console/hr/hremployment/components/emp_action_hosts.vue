<template>
  <!--人事变动动作表单宿主：一个页面挂本组件即可获得全部 HR 办理弹窗，触发走 expose 方法或页面总线 detail_action 事件-->
  <Emp_position_win ref="positionWinRef"></Emp_position_win>
  <!--批量定岗/调岗：员工管理等无批量入口的页面为休眠挂载（不调用即零请求，仅组件体积）-->
  <Emp_batch_assign_win ref="batchWinRef"></Emp_batch_assign_win>
  <Lifecycle_onboard_form ref="onboardFormRef"></Lifecycle_onboard_form>
  <Lifecycle_regularize_form ref="regularizeFormRef"></Lifecycle_regularize_form>
  <!--离职/退休：仅用户管理工具栏触发；详情窗永不推举离职，员工管理内为休眠挂载-->
  <Lifecycle_leave_form ref="leaveFormRef"></Lifecycle_leave_form>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue';
import type { Emitter } from 'mitt';
import Emp_position_win from './emp_position_win.vue';
import Emp_batch_assign_win from './emp_batch_assign_win.vue';
import Lifecycle_onboard_form from './lifecycle_onboard_form.vue';
import Lifecycle_regularize_form from './lifecycle_regularize_form.vue';
import Lifecycle_leave_form from './lifecycle_leave_form.vue';

/** 行对象：列表行（大写列）与 detail_action 载荷（小写键）两种来源，openXxx 内部归一 */
interface ActionUser {
  LOGINNAME?: string; NAME?: string;
  userkey?: string; username?: string;
}
/** 批量定岗入参（hasMain 由调用方按行 POSITIONID 预算好，保持批量窗原有逐人路由口径） */
interface BatchActionUser {
  userkey: string; username?: string; hasMain: boolean;
}
type DetailAction = 'onboard' | 'regularize' | 'transfer';

const props = defineProps<{
  /** 页面事件总线：监听 detail_action（user_detail_win 推举办理） */
  eventBus: Emitter<Record<string, unknown>>;
}>();
const emit = defineEmits<{
  /** 任一动作办理成功：宿主刷新列表并重载详情 */
  (e: 'changed'): void;
}>();

const positionWinRef = ref();
const batchWinRef = ref();
const onboardFormRef = ref();
const regularizeFormRef = ref();
const leaveFormRef = ref();

const onChanged = () => emit('changed');
const userkeyOf = (u: ActionUser) => u.LOGINNAME ?? u.userkey ?? '';
const usernameOf = (u: ActionUser) => u.NAME ?? u.username;

/** 定岗/调岗大弹窗（自动识别模式） */
const openPosition = (user: ActionUser) => {
  positionWinRef.value.openWin({ userkey: userkeyOf(user), username: usernameOf(user), onSubmitted: onChanged });
};
const openOnboard = (user: ActionUser) => {
  onboardFormRef.value.openWin({ userkey: userkeyOf(user), username: usernameOf(user), onSubmitted: onChanged });
};
const openRegularize = (user: ActionUser) => {
  regularizeFormRef.value.openWin({ userkey: userkeyOf(user), username: usernameOf(user), onSubmitted: onChanged });
};
const openLeave = (user: ActionUser) => {
  leaveFormRef.value.openWin({ userkey: userkeyOf(user), username: usernameOf(user), onSubmitted: onChanged });
};
/** 批量定岗/调岗（多人调到同一岗位，逐人路由定岗/调岗） */
const batchAssign = (users: BatchActionUser[]) => {
  batchWinRef.value.openWin(users, onChanged);
};

/** 详情窗推举办理：载荷自带用户（{type,userkey,username}），宿主无需再持有当前行 */
const onDetailAction = (payload: unknown) => {
  const p = payload as { type?: DetailAction; userkey?: string; username?: string };
  if (!p || !p.userkey) return;
  const user = { userkey: p.userkey, username: p.username };
  if (p.type === 'onboard') {
    openOnboard(user);
  } else if (p.type === 'regularize') {
    openRegularize(user);
  } else if (p.type === 'transfer') {
    openPosition(user);
  }
};

onMounted(() => {
  props.eventBus.on('detail_action', onDetailAction);
});
onUnmounted(() => {
  props.eventBus.off('detail_action', onDetailAction);
});

defineExpose({ openPosition, openOnboard, openRegularize, openLeave, batchAssign });
</script>
