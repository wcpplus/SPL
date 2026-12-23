<template>
  <div class="card">
    <div v-if="title || $slots.head" class="card-head">
      <h3>
        <span v-if="icon" class="h-ico"><el-icon class="hi"><component :is="icon" /></el-icon></span>
        <slot name="head">{{ title }}</slot>
      </h3>
      <span v-if="moreText || $slots.more" class="more" @click="$emit('moreClick')">
        <slot name="more">{{ moreText }}</slot>
        <el-icon class="hi" v-if="moreText || !$slots.more"><ArrowRight /></el-icon>
      </span>
    </div>
    <slot></slot>
  </div>
</template>
<script setup lang="ts">
defineOptions({ name: 'PortalCard' });
defineProps<{ icon?: string; title?: string; moreText?: string }>();
defineEmits<{ (e: 'moreClick'): void }>();
</script>
