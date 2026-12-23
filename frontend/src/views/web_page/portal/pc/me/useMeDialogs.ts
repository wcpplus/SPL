/**
 * 员工视图快捷流程弹窗的全局开关（模块级单例）。
 * hero 指标砖 / 申请卡等任意子组件调用 openApply，me_workbench 统一挂载弹窗。
 * P6-9：原 todo 槽（me_todo_dialog 二级待办弹窗）已废止——待办全量清单改由
 * 待办卡右上角"来源入口"直跳后台各原始菜单，门户不再复制后台列表页。
 */
import { reactive } from 'vue';

interface MeDialogsState {
  apply: { visible: boolean };
}

const state = reactive<MeDialogsState>({
  apply: { visible: false },
});

export function useMeDialogs() {
  const openApply = () => { state.apply.visible = true; };
  return { state, openApply };
}
