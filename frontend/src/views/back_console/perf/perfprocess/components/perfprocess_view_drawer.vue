<template>
  <!--员工评分窗共用·过程数据只读抽屉（2026-11-19 拍板：环评/共评两窗统一入口，替代评分窗内联分区）。
      数据走评价人只读端点（103/104，etaskId 反查被评人考核表），与原评分窗内联时间线同一数据源；
      匿名任务/管理员查看由宿主决定是否给入口（后端 requireViewEtask 同尺硬拦纵深防御）。
      蓝本=管理面 perfprocess_person_drawer（那条按 sheetId 走 admin 端点，本抽屉按 etaskId 走 view 端点）。-->
  <el-drawer v-model="visible" :title="drawerTitle" :size="deviceStore.isMobile ? '100%' : '620px'"
    append-to-body destroy-on-close
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="pvd-body">
      <Farm_dialog_section title="过程沟通（员工本人登记，评价人只读）">
        <Perfcheckin_timeline v-if="etaskId" mode="view" :etask-id="etaskId" />
      </Farm_dialog_section>
      <Farm_dialog_section title="关键事件（管理员登记的功过账，评价人只读）">
        <Perfkeyevent_timeline v-if="etaskId" mode="view" :etask-id="etaskId" />
      </Farm_dialog_section>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perfcheckin_timeline from './perfcheckin_timeline.vue';
import Perfkeyevent_timeline from './perfkeyevent_timeline.vue';
import { useDeviceStore } from '@/store/useDeviceStore';

/**移动门户窄屏：抽屉全屏化（PC 保持 620px，与消息中心抽屉同套路）*/
const deviceStore = useDeviceStore();

const props = defineProps<{
  modelValue: boolean;
  /** 评价任务 ID（view 端点据此反查被评人考核表数据） */
  etaskId: string;
  /** 被评人姓名（仅用于抽屉标题，缺失时退化为通用标题） */
  personName?: string | null;
}>();
const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void;
}>();

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

const drawerTitle = computed(() =>
  props.personName ? `过程数据：${props.personName}` : '过程数据');
</script>

<style scoped>
.pvd-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 0 4px;
}
</style>
