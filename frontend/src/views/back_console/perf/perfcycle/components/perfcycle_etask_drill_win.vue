<template>
  <!--D-52 进度看板数字下钻窗：≥720px 大窗走灰底白卡规范件（farm_section_dialog+farm_dialog_section），
      与周期详情大窗同源边距；核心列表件按组/单元锁定+状态预设装载-->
  <Farm_section_dialog :model-value="modelValue" :title="drillTitle"
    width="min(1080px, calc(100vw - 16px))" :show-save="false" body-max-height="74vh"
    :close-on-click-modal="false"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)">
    <!--无标题白卡：锁定范围由核心件工具栏首行只读 tag 表达，避免与弹窗标题重复-->
    <Farm_dialog_section>
      <!--v-if 随开窗重建：每次钻取都是全新核心件，预设/分页/勾选零残留，autoLoad 挂载即查-->
      <PerfcycleEtaskList v-if="modelValue && scope" auto-load :cycle-id="cycleId"
        :cycle-name="cycleName"
        :group-names="groupNames" :unit-names="unitNames" :windows="windows"
        :preset-group-id="scope.groupId" :preset-unit-id="scope.unitId"
        :preset-tstate="scope.tstate" :preset-tstates="scope.tstates"
        :preset-reopen-flag="scope.reopenFlag"
        @changed="emit('changed')" @state-change="onStateChange" />
    </Farm_dialog_section>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
/**
 * D-52 评价进度看板下钻窗。
 *  scope 携带看板格子的锁定范围：组/单元固定不可改；单态列（待评/已交/关闭/跳过）走 presetTstate，
 *  应评列走 presetTstates=['1','2','4']（跳过票 3 不入应评，与看板 expected 口径严格一致）。
 *  N1（单审）：窗内状态下拉可改选/清空，标题随实际查询口径联动而非死守入口 metric——
 *  选具体态显该态名；清空时应评钻取回三态合集（仍称应评），单态钻取放宽为单元全态。
 *  窗内写操作（退回/强制放行/指定改派）由核心件自持，changed 上抛后宿主刷新看板计数。
 */
import { computed, ref } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import PerfcycleEtaskList from './perfcycle_etask_list.vue';
import type { DetailWindowRow } from '../utils/perfcycle';
import { ETASK_STATE_DICT, type EtaskDrillScope } from '../../perfetask/utils/perfetask';

const props = defineProps<{
  modelValue: boolean;
  /** 当前钻取范围（关窗时保留旧值仅为退出动画不闪空，v-if 保证关闭态不装载） */
  scope: EtaskDrillScope | null;
  cycleId: string;
  /** 周期名：透传给核心件，供管理员查看窗覆盖裸周期 ID */
  cycleName?: string;
  groupNames: Record<string, string>;
  unitNames: Record<string, string>;
  windows: DetailWindowRow[];
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
  (e: 'changed'): void;
}>();

/** 标题口径：组件随每次开窗 v-if 重建，初值直接取入口 metric，无需 watch 复位 */
const activeMetric = ref(props.scope?.metric ?? '');

function onStateChange(state: string) {
  if (state) {
    activeMetric.value = ETASK_STATE_DICT[state]?.label ?? state;
  } else {
    //清空：多态合集预设（应评）恢复合集口径；单态预设放宽为组/单元内全态
    activeMetric.value = props.scope?.tstates?.length ? '应评' : '全部状态';
  }
}

const drillTitle = computed(() => `评价任务钻取·${activeMetric.value}`);
</script>
