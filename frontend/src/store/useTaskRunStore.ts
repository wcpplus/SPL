// store/useTaskRunStore.ts
import { defineStore } from 'pinia';

/**
 * 任务执行弹窗（Task Run Dialog）状态管理 Store
 *
 * 全局控制"任务办理弹窗"的唤起：消息、门户待办卡（v0.19）等任意界面调
 * open(taskid) 即在当前页面浮起办理窗（不跳转、原地办理，关闭后回到原界面）。
 * 仿 useAiDrawerStore 模式：App.vue 挂载一次全局组件
 * （components/frame/task_run_dialog.vue），store 驱动，避免多处各挂一份。
 */
export const useTaskRunStore = defineStore('task-run', {
  state: () => ({
    /** 弹窗开关态（预留：当前无消费方，全局组件由 triggerId+taskid 驱动；门户待办卡将来可读此态判断已打开） */
    isOpen: false,
    taskid: '',
    /** 自增计数器，每次 open() 都变化，确保 watch 总能触发（含同任务重复唤起） */
    triggerId: 0,
    /** 办理完成信号：每次 saved 自增，供打开方（门户列表等）watch 后刷新自身数据 */
    savedTick: 0,
  }),
  actions: {
    open(taskid: string) {
      this.taskid = taskid;
      this.isOpen = true;
      this.triggerId++;
    },
    /** 办理完成广播（由全局组件 saved 事件回调）：打开方据此重查，不复位唤起计数 */
    markSaved() {
      this.savedTick++;
    },
    /** 弹窗关闭/办理完成复位（由全局组件的 closed/saved 事件回调） */
    close() {
      this.isOpen = false;
      this.taskid = '';
    },
  },
});
