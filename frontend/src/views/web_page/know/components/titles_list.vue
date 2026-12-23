<template>
  <div v-if="!isLoadResultRef" class="skc_types_know_result">
    <el-row>
      <el-col v-for="data in result.data" :key="(data as IndexDoc).id" class="result-item" :span="12">
        <div @click="doKnowView((data as IndexDoc).knowId!)" class="skc-content-node"
          v-if="(data as IndexDoc).model != 'TAG'">
          <div class="result-title" :title="farmHtmlUtils.getTitle((data as IndexDoc).title!)"
            v-html="farmHtmlUtils.sanitizeHtml((data as IndexDoc).title || '')">
          </div>
          <div class="info" v-if="searchParas.showMeta">
            {{ (data as IndexDoc).userName }}
            <span class="time">{{ farmViewUtils.formatDateTimeToNew((data as IndexDoc).etime as string) }}</span>
          </div>
        </div>
      </el-col>
    </el-row>
  </div>
  <el-skeleton v-if="isLoadResultRef" :rows="5" animated />
  <div v-if="((!isLoadResultRef) && props.result.totalSize == 0)">
    <web_null_know tip="当前分类下暂无知识，请选择其他分类"></web_null_know>
  </div>
</template>
<script setup lang="ts">
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmViewUtils from '@/hook/farmViewUtils';
import web_null_know from '../../components/web_null_know.vue';
import type { IndexDoc } from '@/types/commons/IndexDoc';
import type { DataResult } from '@/types/commons/DataResult';
import type { SearchParas } from '../types/SearchParas';

const props = defineProps({
  result: {
    type: Object as () => DataResult,
    required: true,
  },
  searchParas: {
    type: Object as () => SearchParas,
    required: true,
  },
  isLoadResultRef: {
    type: Boolean,
    required: true,
  },
  doKnowView: {
    type: Function as unknown as () => (knowId: string) => void,
    required: true,
  },
  openKnowViewSide: {
    type: Function as unknown as () => (knowId: string) => void,
    required: true,
  },
});
</script>
<style scoped>
.skc_types_know_result {
  background-color: #ffffff;
  border-radius: 10px;
  padding: 10px 0;
  margin: 10px;
}

.skc-content-node {
  background-color: rgb(248, 248, 250);
  padding: 10px;
  margin: 10px;
  margin-top: 10px;
  border-radius: 10px;
  cursor: pointer;

  .info {
    color: #999999;
    font-size: 12px;
    margin-top: 8px;
    margin-left: 4px;
    display: flex;
    align-items: center;

    .time {
      color: #999999;
      margin-left: 8px;
    }
  }
}

.skc-content-node:hover {
  background-color: #e9ebf1;
}

.result-item {
  margin-top: 0;
}

.result-title {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 14px;
  color: var(--el-menu-text-color);
}
</style>
