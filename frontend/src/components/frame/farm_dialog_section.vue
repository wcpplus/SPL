<template>
  <!--大弹窗内白色分区卡：与 farm_section_dialog 配套，灰画布上的承托容器即分区视觉分隔-->
  <div class="farm-dialog-section"
    :class="{ 'is-collapsible': collapsible, 'is-closed': collapsible && !open }">
    <div v-if="hasHead" class="fds-head"
      :class="{ 'is-collapse-head': collapsible }"
      @click="onHeadClick">
      <span class="fds-bar"></span>
      <slot name="title">{{ title }}</slot>
      <el-icon v-if="collapsible && !hideArrow" class="fds-collapse-icon" :class="{ 'is-open': open }">
        <ArrowRight />
      </el-icon>
    </div>
    <!--折叠卡：首次展开才挂载（避免 display:none 内 el-form label-width=auto 测宽为 NaN 的 EP 告警）；
        展开过后随 open 挂载/卸载，表单值在宿主响应式状态中，不受卸载影响-->
    <div v-if="!collapsible || everOpened" v-show="!collapsible || open" class="fds-body">
      <slot></slot>
    </div>
  </div>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//SPL 大弹窗分区卡（2026-10-26 立规，设计器右面板三分区亦复用），规范见同 md
//2026-11-03：增 collapsible 折叠能力（标题/图标点击；#title 内操作按钮自行 stop 冒泡）
import { computed, ref, useSlots, watch } from 'vue';
import { ArrowRight } from '@element-plus/icons-vue';

const props = withDefaults(defineProps<{
  /**分区标题（空串=无标题分区；用 #title 插槽可放标题+右侧操作）*/
  title?: string;
  /**可折叠：标题点击切换展开态*/
  collapsible?: boolean;
  /**展开态（v-model:open）；非折叠模式恒 true*/
  open?: boolean;
  /**隐藏内置箭头：宿主在 #title 槽自行放"展开/收起"文字链接（配合 .fds-toggle 样式）*/
  hideArrow?: boolean;
}>(), {
  title: '',
  collapsible: false,
  open: true,
  hideArrow: false,
});
const emit = defineEmits<{ (e: 'update:open', v: boolean): void }>();
const slots = useSlots();
/**无标题 prop 且未提供 #title 插槽时不渲染头部*/
const hasHead = computed(() => !!props.title || !!slots.title);
/**是否曾展开过（首次展开后才渲染卡体；初始 open=true 直接具备）*/
const everOpened = ref(!props.collapsible || props.open);
watch(() => props.open, (v) => { if (v) { everOpened.value = true; } });
const onHeadClick = () => {
  if (!props.collapsible) { return; }
  emit('update:open', !props.open);
};
</script>

<style scoped>
.farm-dialog-section {
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  padding: 16px 20px 2px;
  margin-bottom: 14px;
  padding-bottom: 14px;
}
.farm-dialog-section:last-child {
  margin-bottom: 0;
}
/*折叠态：卡体未渲染（v-if），去掉头部下边距与 body 残留缝隙，只留卡内均匀留白*/
.farm-dialog-section.is-closed {
  padding-bottom: 14px;
}
.farm-dialog-section.is-closed .fds-head {
  margin-bottom: 0;
}
.farm-dialog-section.is-closed .fds-body {
  display: none;
}
.fds-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.fds-head.is-collapse-head {
  margin-bottom: 16px;
  cursor: pointer;
  user-select: none;
}
/*折叠头箭头（hide-arrow=false 时）恒贴最右*/
.fds-collapse-icon {
  margin-left: auto;
  transition: transform .2s;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
/*文字型开合链接（宿主放在 #title 槽，hide-arrow 模式）：默认贴最右；
 *  前面有操作按钮（.fds-title-action 自带 margin-left:auto）时退为 12px 间距*/
.fds-head.is-collapse-head :deep(.fds-toggle) {
  margin-left: auto;
  font-weight: 400;
}
.fds-head.is-collapse-head :deep(.fds-title-action ~ .fds-toggle) {
  margin-left: 12px;
}
/*非折叠头同样：第一个 action 推靠右，后续 action 仅留 8px 间距（避免两个 auto 平分空白使按钮跑到中间）*/
.fds-head:not(.is-collapse-head) :deep(.fds-title-action ~ .fds-title-action) {
  margin-left: 8px;
}
.fds-collapse-icon.is-open {
  transform: rotate(90deg);
}
/*窄屏（手机门户）：标题区允许换行，长标题不被右侧按钮压碎（如“评价任务信息”挤成两字一行）*/
@media (max-width: 639px) {
  .fds-head {
    flex-wrap: wrap;
    row-gap: 6px;
  }
}
.fds-bar {
  display: inline-block;
  width: 3px;
  height: 14px;
  border-radius: 2px;
  background: var(--el-color-primary);
}
</style>
