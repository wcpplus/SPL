<template>
  <!--结果规则窗（R34 三窗分立）：原项目抽屉第③页签迁入设计页。
      PerfRrulePanel 整组件复用（即改即存独立端点），窗内无本地态→无保存钮/脏检查；
      等次选项吃设计页已落库的等次清单（等次窗未保存的修改不混入）-->
  <Farm_section_dialog v-model="isOpen" title="结果规则" width="880px" :show-save="false">
    <PerfRrulePanel ref="panelRef" :project-id="projectId" :nograde="nograde" :grades="grades"
      @changed="$emit('saved')" />
  </Farm_section_dialog>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//结果规则窗（R34）：PerfRrulePanel 的弹窗外壳。每次开窗鲜活重查（规则可能被校验报告
//或上次会话改动）；nograde/grades 由设计页传入（等次窗保存后父页刷新即联动）。
import { nextTick, ref } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import PerfRrulePanel from './perfrrule_panel.vue';
import type { GradeItem } from '../utils/perfproject';

defineProps<{
  /**已保存项目 ID（设计页当前项目）*/
  projectId: string;
  /**不定档标志 '1' 整页禁用*/
  nograde: string;
  /**已落库的等次清单（服务端信封）*/
  grades: GradeItem[];
}>();

/**面板内规则增删改后透传给设计器，刷新项目发布状态签（PUB-2）*/
defineEmits<{ (e: 'saved'): void }>();

const isOpen = ref(false);
const panelRef = ref<InstanceType<typeof PerfRrulePanel> | null>(null);

const openWin = () => {
  isOpen.value = true;
  nextTick(() => panelRef.value?.reload());
};

defineExpose({ openWin });
</script>
