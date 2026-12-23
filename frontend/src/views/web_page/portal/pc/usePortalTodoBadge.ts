/**
 * 门户顶栏"员工视图"切换钮待办角标（模块级单例，PC 顶栏/移动头栏共用）。
 *
 * 口径与员工视图"我的待办"卡头胶囊完全一致：流程待办总数（flowtask/todo 的 totalSize）
 * ＋绩效待办四计数（E1 perf-todos：待我确认/待我复核/待评价/待点评面谈）
 * ＋申诉待办两计数（待受理＋当前处理人待处理）；
 * 0 时由挂载组件隐藏，>99 由 el-badge 自身封顶 99+。
 *
 * 为什么做单例：顶栏在三个视图都挂着，员工视图的待办卡也拉同一组接口，
 * 计数收口到模块级状态后全应用只发一组请求，顶栏角标与卡头胶囊数字天然一致。
 * 刷新：start() 首拉一次；流程办结广播 savedTick 重拉流程段、绩效/申诉办结广播 changedTick
 * 重拉绩效与申诉段；各视图手动/定时刷新显式调 reload()。各段故障隔离：失败按 0，不弹错不互拖。
 */
import { computed, effectScope, ref, watch } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import portalPerfService from '../service/portalPerfService';
import { usePerfDialogs } from './perf/usePerfDialogs';
import { usePortalAppealTodos } from './usePortalAppealTodos';

const flowTotal = ref(0);
const perfTotal = ref(0);
let started = false;
/** 广播监听放模块级 scope：脱离组件生命周期，顶栏随路由卸载/重建后监听不丢 */
const scope = effectScope();

/** 流程待办总数：列表只取 1 条，数字用 totalSize（与待办卡同接口同口径） */
const loadFlow = () => {
  farm2Request
    .search('api/flowtask/todo/query', { page: 1, pageSize: 1 })
    .then((res) => { flowTotal.value = res.totalSize ?? 0; })
    .catch(() => { flowTotal.value = 0; });
};

/** 绩效待办：E1 四计数合计（条目不下发，角标只要数；P6-9 起含待点评面谈） */
const loadPerf = () => {
  portalPerfService
    .perfTodos()
    .then((dto) => {
      perfTotal.value = dto
        ? dto.selfConfirmCount + dto.mgrConfirmCount + dto.etaskCount + dto.interviewCount
        : 0;
    })
    .catch(() => { perfTotal.value = 0; });
};

export function usePortalTodoBadge() {
  const appealTodos = usePortalAppealTodos();
  const { start: startAppealTodos } = appealTodos;
  /** 绩效或申诉办结：两类计数一起对账，卡片共享申诉状态随响应自动更新 */
  const loadPerfAndAppeals = () => {
    loadPerf();
    appealTodos.reload();
  };

  /** 各段一起重拉（各视图手动/定时刷新入口调用） */
  const reload = () => {
    loadFlow();
    loadPerf();
    appealTodos.reload();
  };

  /** 首挂启动：拉首屏计数并接线两个办结广播，模块级只执行一次 */
  const start = () => {
    if (started) return;
    started = true;
    loadFlow();
    loadPerf();
    startAppealTodos();
    scope.run(() => {
      const taskRunStore = useTaskRunStore();
      const perfDialogs = usePerfDialogs();
      watch(() => taskRunStore.savedTick, loadFlow);
      watch(() => perfDialogs.state.changedTick, loadPerfAndAppeals);
    });
  };
  return {
    /** 流程＋绩效＋申诉合计（与员工视图待办卡头胶囊同口径） */
    total: computed(() => flowTotal.value + perfTotal.value + appealTodos.total.value),
    start,
    reload,
  };
}
