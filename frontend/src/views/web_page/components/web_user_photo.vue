<template>
  <img :style="'height: ' + props.width + 'px;width: ' + props.width + 'px;max-width: none;'" style="border-radius: 32px;"
    :src="farmFileUtils.getUserIcon(props.photoId)" />
</template>
<script setup lang="ts">
import farmFileUtils from '@/hook/farmFileUtils';


const props = defineProps({
  userKey: {
    type: String,
    required: false
  },
  photoId: {
    type: String,
    required: true
  },
  width: {
    type: Number,
    required: true
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
