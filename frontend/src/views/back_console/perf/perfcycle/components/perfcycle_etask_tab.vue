<template>
  <!--F3-2b M4：028 周期详情窗·评价任务 tab（无标题卡，工具条/表格/分页在核心件内，随窗内 flex 链内滚）-->
  <div class="pd-pane-card et-tab-card">
    <PerfcycleEtaskList ref="listRef" fill-height :cycle-id="cycleId" :cycle-name="cycleName"
      :group-names="groupNames"
      :unit-names="unitNames" :windows="windows" @changed="emit('changed')" />
  </div>
</template>

<script setup lang="ts">
/**
 * 评价任务 tab 外壳（D-52 起仅留白卡与懒加载闸门）。
 * 懒加载/复位闸门下沉在核心件，本壳透传 activate/reset 供详情窗 onTabChange 与 openWin 调用；
 * 无预设=全量模式，与钻取窗（组/单元锁定+状态预设）共用同一份列表实现。
 */
import { ref } from 'vue';
import PerfcycleEtaskList from './perfcycle_etask_list.vue';
import type { DetailWindowRow } from '../utils/perfcycle';

defineProps<{
  cycleId: string;
  /** 周期名：透传给核心件，供管理员查看窗覆盖裸周期 ID */
  cycleName?: string;
  /** 详情窗冻结的组名映射（键缺失退化为显示 ID） */
  groupNames: Record<string, string>;
  /** 详情窗冻结的单元名映射 */
  unitNames: Record<string, string>;
  /** 窗口行：开窗态判定的唯一数据源 */
  windows: DetailWindowRow[];
}>();
const emit = defineEmits<{ (e: 'changed'): void }>();

const listRef = ref<InstanceType<typeof PerfcycleEtaskList>>();

defineExpose({
  activate: () => listRef.value?.activate(),
  reset: () => listRef.value?.reset(),
  //M1（D-52 单审）：钻取窗写操作后由宿主调它刷新本 tab 的常驻实例，未激活过不发请求
  reloadIfLoaded: () => listRef.value?.reloadIfLoaded(),
});
</script>

<style scoped>
/*核心件自带白卡内边距需求：这里只承托高度，留白交给列表工具条与表格*/
.et-tab-card {
  padding: 14px 16px;
}
</style>
