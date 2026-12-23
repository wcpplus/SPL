<template>
  <div v-if="!isLoadResultRef" class="skc_types_know_result">
    <div v-for="data, index in result.data" :key="(data as IndexDoc).id" class="result-item">
      <div v-if="(data as IndexDoc).model != 'TAG'">
        <div class="result-title">
          <span class="result-title__text" @click="doKnowView((data as IndexDoc).knowId!)"
            v-html="farmHtmlUtils.sanitizeHtml((data as IndexDoc).title || '')"></span>
        </div>
        <div class="info" v-if="searchParas.showMeta">
          <span class="info-author">
            <el-icon>
              <User />
            </el-icon>{{ (data as IndexDoc).userName }}
          </span>
          <span class="info-time">
            <el-icon>
              <Clock />
            </el-icon>{{ farmViewUtils.formatDateTimeToNew((data as IndexDoc).etime as string) }}
          </span>
        </div>
        <div class="tags" v-if="searchParas.showTag">
          <Tag_info_popover :tags="(data as IndexDoc).tags" size="default"></Tag_info_popover>
        </div>
        <div class="result-text" v-if="searchParas.showDesc"
          v-html="farmHtmlUtils.sanitizeHtml((data as IndexDoc).text || '')"></div>
        <div class="result-imgs" v-if="searchParas.showImgs">
          <div v-for="url in farmKnowViewUtils.getImgFileUrls((data as IndexDoc).imgs!, true)" :key="url">
            <img :src="url">
          </div>
          <div v-for="url in getFileIconsUrls((data as IndexDoc).fileIcons)" :key="url">
            <img :src="url">
          </div>
        </div>
      </div>
      <div v-if="index != (result.data!.length - 1)" class="item-divider"></div>
    </div>
  </div>
  <el-skeleton v-if="isLoadResultRef" :rows="5" animated />
  <div v-if="((!isLoadResultRef) && props.result.totalSize == 0)">
    <Web_null_know tip="当前分类下暂无知识，请选择其他分类"></Web_null_know>
  </div>
</template>
<script setup lang="ts">
import { User, Clock } from '@element-plus/icons-vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmViewUtils from '@/hook/farmViewUtils';
import farmKnowViewUtils from '@/hook/farmKnowViewUtils';
import Tag_info_popover from '../../tag/tag_info_popover.vue';
import Web_null_know from '../../components/web_null_know.vue';
import type { IndexDoc } from '@/types/commons/IndexDoc';
import type { DataResult } from '@/types/commons/DataResult';
import type { SearchParas } from '../types/SearchParas';

// 获取附件预览图URL
const getFileIconsUrls = (fileIcons?: string): string[] => {
  if (!fileIcons) return [];
  return farmKnowViewUtils.getFileIconsUrls(fileIcons);
};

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
/* ===== 知识条目 ===== */
.result-item {
  padding: 4px 0;
}

/* 标题行 */
.result-title {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.result-title__text {
  flex: 1;
  font-size: 16px;
  font-weight: 600;
  color: #1a2340;
  cursor: pointer;
  line-height: 1.5;
  word-break: break-word;
  transition: color 0.2s;
}

.result-title__text:hover {
  color: var(--el-skc-theme-h-color);
}

.preview-btn {
  flex-shrink: 0;
  margin-top: 2px;
}

/* 元信息行 */
.info {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 8px;
  flex-wrap: wrap;
}

.info-author,
.info-time {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;

  .el-icon {
    font-size: 13px;
  }
}

.info-author {
  color: #9aa3b3;
}

.info-time {
  color: var(--el-color-success);
}

/* 标签 */
.tags {
  margin-top: 10px;
}

/* 摘要文本 */
.result-text {
  font-size: 13.5px;
  color: #6b7691;
  line-height: 1.85;
  margin-top: 10px;
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 图片组 */
.result-imgs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  max-height: 108px;
  margin-top: 14px;
  overflow: hidden;

  img {
    height: 100px;
    border-radius: 8px;
    object-fit: cover;
    transition: transform 0.2s;
  }

  img:hover {
    transform: scale(1.02);
  }
}

/* 分隔线（渐变淡出） */
.item-divider {
  height: 1px;
  margin: 20px 0 16px;
  background: linear-gradient(to right, transparent, #e4eaf5 20%, #e4eaf5 80%, transparent);
}

.skc_types_know_result {
  padding: 24px 28px;
  background-color: #ffffff;
  border-radius: 8px;
  padding-top: 10px;
  padding-bottom: 20px;
}
</style>
