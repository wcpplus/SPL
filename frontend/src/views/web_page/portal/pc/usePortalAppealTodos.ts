/**
 * 门户申诉待办共享数据：受理队列＋当前处理人任务。
 *
 * PC/移动待办卡与顶栏角标共用模块级状态，保证明细、卡头合计、hero 砖和角标同口径。
 * 直接复用申诉总台/处理台原接口：受理为持权共享队列，处理由后端硬过滤当前处理人；
 * 每类只取前 5 条明细，totalSize 保留全量计数。无权限不请求，失败静默清空且不互拖。
 */
import { computed, ref } from 'vue';
import { usePermission } from '@/hook/usePermission';
import {
  appealApi, handlerApi,
  type HandlerTaskRow, type ReceiptRow,
} from '@/views/back_console/perf/perfappeal/utils/perfappeal';

export const PORTAL_APPEAL_TODO_LIMIT = 5;

const receiptItems = ref<ReceiptRow[]>([]);
const taskItems = ref<HandlerTaskRow[]>([]);
const receiptCount = ref(0);
const taskCount = ref(0);
const receiptLoading = ref(false);
const taskLoading = ref(false);
let receiptSeq = 0;
let taskSeq = 0;
let started = false;

const clearReceipts = () => {
  receiptItems.value = [];
  receiptCount.value = 0;
};
const clearTasks = () => {
  taskItems.value = [];
  taskCount.value = 0;
};

export function usePortalAppealTodos() {
  const { hasPerm } = usePermission();

  const loadReceipts = () => {
    const seq = ++receiptSeq;
    if (!hasPerm('perfAppeal.receive')) {
      clearReceipts();
      receiptLoading.value = false;
      return;
    }
    receiptLoading.value = true;
    appealApi.receipts({ scope: 'pending', page: 1, pagesize: PORTAL_APPEAL_TODO_LIMIT })
      .then((page) => {
        if (seq !== receiptSeq) return;
        receiptItems.value = page.rows ?? [];
        receiptCount.value = page.totalSize ?? 0;
      })
      .catch(() => {
        if (seq === receiptSeq) clearReceipts();
      })
      .finally(() => {
        if (seq === receiptSeq) receiptLoading.value = false;
      });
  };

  const loadTasks = () => {
    const seq = ++taskSeq;
    if (!hasPerm('perfAppeal.handle')) {
      clearTasks();
      taskLoading.value = false;
      return;
    }
    taskLoading.value = true;
    handlerApi.tasks({ scope: 'todo', page: 1, pageSize: PORTAL_APPEAL_TODO_LIMIT })
      .then((page) => {
        if (seq !== taskSeq) return;
        taskItems.value = page.rows ?? [];
        taskCount.value = page.totalSize ?? 0;
      })
      .catch(() => {
        if (seq === taskSeq) clearTasks();
      })
      .finally(() => {
        if (seq === taskSeq) taskLoading.value = false;
      });
  };

  const reload = () => {
    loadReceipts();
    loadTasks();
  };

  /**首挂只拉一次；顶栏角标与待办卡同时挂载时不重复发请求*/
  const start = () => {
    if (started) return;
    started = true;
    reload();
  };

  return {
    receiptItems,
    taskItems,
    receiptCount,
    taskCount,
    loading: computed(() => receiptLoading.value || taskLoading.value),
    total: computed(() => receiptCount.value + taskCount.value),
    canAssignReceipt: computed(() => hasPerm('perfAppeal.assign')),
    hasTodo: computed(() => receiptItems.value.length > 0 || taskItems.value.length > 0),
    hiddenReceiptCount: computed(() => Math.max(0, receiptCount.value - receiptItems.value.length)),
    hiddenTaskCount: computed(() => Math.max(0, taskCount.value - taskItems.value.length)),
    start,
    reload,
  };
}
