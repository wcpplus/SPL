<template>
  <div class="skc_title" :class="props.node.data.type ? ('skc_' + props.node.data.className.toLowerCase()) : ''">
    <el-icon v-if="props.node.data.iconName" :size="18" style="vertical-align: middle; ">
      <component :is="props.node.data.iconName" />
    </el-icon> {{ props.node.data.title }}
  </div>
  <div class="skc_node_info" v-if="props.node.data.type">
    <div v-if="props.node.data.type" class="skc_node_type"> {{ props.node.data.type }}</div>
    <div v-if="props.node.data.type" class="skc_node_type"> {{ props.node.data.appId }}</div>
    <div v-if="props.node.data.note" class="skc_node"> {{ props.node.data.note }}</div>
  </div>
</template>
<script setup lang="ts">
import type { PropType } from 'vue';
import type { AiflowNodeComponent } from '../type/AiflowNodeComponent';
const props = defineProps({
  node: {
    type: Object as PropType<{ data: AiflowNodeComponent }>,
    required: true,
  }
});
</script>
<style scoped>
.skc_node_info {
  background-color: #ffffff;
  max-width: 200px;
  text-align: left;
  padding: 10px;
  padding-bottom: 20px;
  color: #666666;
}

.skc_info {
  background-color: var(--el-color-info);
  color: white;
}

.skc_title {
  padding: 16px 10px;
  max-width: 200px;
  font-size: 20px;
  font-weight: 300;
}

.skc_node_type {
  color: #999999;
  font-size: 10px;
}

.skc_primary {
  background-color: var(--el-color-primary);
  color: white;
}

.skc_success {
  background-color: var(--el-color-success);
  color: white;
}

/* Dify 等外部平台调用节点：用低饱和度精致紫区分内部 LLM（success 绿）与开始节点（warning 橙），且不刺眼 */
.skc_warning {
  background-color: #7C6DBA;
  color: white;
}

/* Agent 智能体节点：墨绿色，区分内部 LLM（success 亮绿）与 Dify 外部平台（紫） */
.skc_agent {
  background-color: #1F7A5C;
  color: white;
}

.skc_node {
  padding-top: 10px;
}
</style>
