/**
 * HR 视图四个门户列表弹窗的全局开关与查询条件（模块级单例）。
 * KPI/生命周期/待办组/到期提醒等任意子组件调用 openXxx，hr_cockpit 统一挂载弹窗。
 */
import { reactive } from 'vue';
import type {
  ContractQuery,
  FlowInstanceQuery,
  HrTodoQuery,
  PerfCycleQuery,
  RosterQuery,
} from '../../types/portal';

interface DialogState<Q> {
  visible: boolean;
  query: Q;
}

interface HrDialogsState {
  roster: DialogState<RosterQuery>;
  todo: DialogState<HrTodoQuery>;
  instance: DialogState<FlowInstanceQuery>;
  contract: DialogState<ContractQuery>;
  /** P6-4 第二刀：进行中绩效周期列表（环图下钻/绩效考核待办组共用） */
  perfCycle: DialogState<PerfCycleQuery>;
}

const state = reactive<HrDialogsState>({
  roster: { visible: false, query: {} },
  todo: { visible: false, query: {} },
  instance: { visible: false, query: {} },
  contract: { visible: false, query: {} },
  perfCycle: { visible: false, query: {} },
});

export function useHrDialogs() {
  const openRoster = (query: RosterQuery = {}) => {
    state.roster.query = { page: 1, ...query };
    state.roster.visible = true;
  };
  const openTodo = (query: HrTodoQuery = {}) => {
    state.todo.query = { page: 1, ...query };
    state.todo.visible = true;
  };
  const openInstance = (query: FlowInstanceQuery = {}) => {
    state.instance.query = { page: 1, ...query };
    state.instance.visible = true;
  };
  const openContract = (query: ContractQuery = {}) => {
    state.contract.query = { page: 1, hrStatus: ['1', '2'], ...query };
    state.contract.visible = true;
  };
  /** cstate 给值=环图单档下钻；不给=六档全量（"绩效考核"待办组入口） */
  const openPerfCycle = (query: PerfCycleQuery = {}) => {
    state.perfCycle.query = { page: 1, ...query };
    state.perfCycle.visible = true;
  };
  return { state, openRoster, openTodo, openInstance, openContract, openPerfCycle };
}
