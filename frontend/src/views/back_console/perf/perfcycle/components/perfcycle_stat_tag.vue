<template>
  <!--规模统计标签+说明图标（启动向导第四步"规模与门槛"专用）-->
  <span class="cw-stat">
    <el-tag :type="type" effect="plain">{{ text }}</el-tag>
    <el-tooltip placement="top" effect="light">
      <template #content>
        <div class="cw-stat-tip-content">{{ tip }}</div>
      </template>
      <el-icon class="cw-stat-icon"><InfoFilled /></el-icon>
    </el-tooltip>
  </span>
</template>

<script setup lang="ts">
import { InfoFilled } from '@element-plus/icons-vue';

defineProps<{
  text: string;
  type?: 'info' | 'warning' | 'danger' | 'success' | 'primary';
  tip: string;
}>();
</script>

<style scoped>
.cw-stat {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.cw-stat-icon {
  color: var(--el-text-color-secondary);
  cursor: help;
  font-size: 15px;
}
.cw-stat-icon:hover {
  color: var(--el-color-primary);
}
.cw-stat-tip-content {
  max-width: 300px;
  line-height: 1.7;
}
</style>
