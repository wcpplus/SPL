<template>
  <div class="farm2-data-page">
    <!-- 档位与 farm2config.xml 枚举 options、farmConfig.PAGE_SIZE_OPTIONS 三处联动；初始默认值取参数 farm2.config.system.list.pagesize（经 getDefaultResult/search 出口），勿在此写死默认条数 -->
    <el-pagination v-model:current-page="currentPage4" :page-size="props.remoteData.pageSize"
      :page-sizes="[10, 20, 30, 50, 100, 200]" :size="size" :disabled="disabled" :background="background"
      layout="total, sizes, prev, pager, next, jumper" :total="props.remoteData.totalSize"
      @size-change="handleSizeChange" @current-change="handleCurrentChange" />
  </div>
</template>
<script setup lang="ts">
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { PageEvent } from '@/types/commons/PageEvent';
import type { ComponentSize } from 'element-plus'
import type { Emitter, EventType } from 'mitt';
import { inject, ref, watch } from 'vue';
const eventBus = inject('eventBus') as Emitter<Record<EventType, unknown>>;
const props = defineProps<{ remoteData: DataResult }>();
const currentPage4 = ref(1)
const size = ref<ComponentSize>('default')
const background = ref(false)
const disabled = ref(false)

const handleSizeChange = (val: number) => {
  const query: DataQuery = {};
  query.pageSize = val;
  //改每页条数时回第一页：否则当前页码可能超过新的总页数（列表空白）
  query.page = 1;
  eventBus.emit(PageEvent.data_do_query, query);
}
const handleCurrentChange = (val: number) => {
  const query: DataQuery = {};
  query.page = val;
  eventBus.emit(PageEvent.data_do_query, query);
}
//服务端返回的页码回流到组件：条件/排序变化时页面会把 page 重置为 1，避免页码与列表不一致
watch(() => props.remoteData.page, (page) => {
  if (page && page > 0) {
    currentPage4.value = page;
  }
});
//>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>
</script>
<style scoped>
/* 样式可以根据需要添加 */
</style>
