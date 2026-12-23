<template>
  <!--我的绩效·过程沟通独立窗（F4 拆分：与目标确认知情卡分离，员工高频回访入口）-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="640px" :show-save="false">
    <template #footer>
      <el-button @click="visible = false">关 闭</el-button>
    </template>
    <Farm_dialog_section title="过程沟通（本人登记）">
      <el-alert v-if="readonly" type="info" :closable="false" show-icon class="cw-readonly"
        title="当前周期阶段不允许登记过程沟通，内容仅可查看（仅确认中/执行中/评价中可写）" />
      <!--self 模式：mine 端点强制属主；只读由后端写门禁双保险；周期区间限日期选择器-->
      <Perfcheckin_timeline v-if="row" mode="self" :sheet-id="row.ID" :readonly="readonly"
        :cycle-begin="row.BEGINDATE ?? null" :cycle-end="row.ENDDATE ?? null" />
    </Farm_dialog_section>
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import Farm_dialog_section from '@/components/frame/farm_dialog_section.vue';
import Perfcheckin_timeline from '@/views/back_console/perf/perfprocess/components/perfcheckin_timeline.vue';
import { isProcessReadonlyCycle, type ConfirmRow } from '../utils/perfconfirm';

const props = defineProps<{
  modelValue: boolean;
  row: ConfirmRow | null;
}>();
const emit = defineEmits<{ 'update:modelValue': [boolean] }>();

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
});

/** 仅 2/3/4 态可写过程沟通，其余周期态（含校准中 5、公示中 6、终态 7/8）只读；
 *  缺周期态富化时按可写处理，后端写门禁另有硬校验 */
const readonly = computed(() => (props.row ? isProcessReadonlyCycle(props.row) : false));

const winTitle = computed(() => {
  if (!props.row) {
    return '过程沟通';
  }
  const person = props.row.OBJNAME ?? props.row.OBJKEY ?? '';
  const cycle = props.row.CYCLENAME ?? '';
  return `过程沟通：${person}${cycle ? ` · ${cycle}` : ''}`;
});
</script>

<style scoped>
.cw-readonly {
  margin-bottom: 10px;
}
</style>
