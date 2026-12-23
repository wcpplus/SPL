<template><!--在知识页面展示知识的标签-->
  <div class="tags" style="padding-left: 20px;">
    <tag_info_popover :tags="props.tags" size="default"></tag_info_popover>
  </div>
</template>
<script setup lang="ts">
import tag_info_popover from './tag_info_popover.vue';
import type { SkcTag } from '@/types/knows/SkcTag';
const props = defineProps({
  tags: {
    type: Array as () => SkcTag[] | undefined, // 允许 tags 为 undefined
    required: true,
    default: () => [] // 设置默认值为空数组
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>

//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
.tags {
  padding-left: 10px;

  .tag {
    margin: 8px;
    cursor: pointer;
  }

  .tag:hover {
    opacity: 0.7;
  }

}
</style>
