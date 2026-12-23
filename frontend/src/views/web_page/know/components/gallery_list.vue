<template>
  <div v-if="!isLoadResultRef" class="skc_types_know_result">
    <div class="gallery-masonry">
      <div v-for="item in galleryItems" :key="item.key" class="gallery-item" @click="openKnow(item.knowId)">
        <div class="gallery-card">
          <img :src="item.url" loading="lazy" />
          <div class="gallery-caption">
            <span class="gallery-title" v-html="farmHtmlUtils.sanitizeHtml(item.title || '')"></span>
            <span v-if="searchParas.showMeta" class="gallery-meta">{{ item.userName }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
  <el-skeleton v-if="isLoadResultRef" :rows="5" animated />
  <div v-if="((!isLoadResultRef) && result.totalSize == 0)">
    <web_null_know tip="当前分类下暂无知识，请选择其他分类"></web_null_know>
  </div>
</template>
<script setup lang="ts">
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import farmKnowViewUtils from '@/hook/farmKnowViewUtils';
import web_null_know from '../../components/web_null_know.vue';
import type { IndexDoc } from '@/types/commons/IndexDoc';
import type { DataResult } from '@/types/commons/DataResult';
import type { SearchParas } from '../types/SearchParas';
import { computed } from 'vue';

interface GalleryItem {
  key: string;
  url: string;
  title: string;
  userName: string;
  knowId: string;
}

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

// 将所有图片展开为独立卡片
const galleryItems = computed(() => {
  const items: GalleryItem[] = [];
  if (!props.result.data) return items;

  (props.result.data as IndexDoc[]).forEach(data => {
    if (data.model === 'TAG') return;
    if (!data.knowId) return;

    const urls: string[] = [];
    if (data.imgs) {
      urls.push(...farmKnowViewUtils.getImgFileUrls(data.imgs, true,1));
    }
    if (data.fileIcons) {
      urls.push(...farmKnowViewUtils.getFileIconsUrls(data.fileIcons));
    }

    urls.forEach(url => {
      items.push({
        key: `${data.id}-${url}`,
        url,
        title: data.title || '',
        userName: data.userName || '',
        knowId: data.knowId as string,
      });
    });
  });

  return items;
});

const openKnow = (knowId: string) => {
  props.openKnowViewSide(knowId);
};
</script>
<style scoped>
.skc_types_know_result {
  padding: 10px;
  background-color: #ffffff;
  border-radius: 8px;
}

.gallery-masonry {
  column-count: 4;
  column-gap: 12px;
}

.gallery-item {
  break-inside: avoid;
  margin-bottom: 12px;
}

.gallery-card {
  position: relative;
  border-radius: 8px;
  overflow: hidden;
  cursor: pointer;
  background: #f5f5f5;
  transition: all 0.2s;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.08);
}

.gallery-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 16px rgba(0, 0, 0, 0.15);
}

.gallery-card img {
  width: 100%;
  height: auto;
  display: block;
  object-fit: contain;
  background: #f0f0f0;
  transition: transform 0.3s;
}

.gallery-card:hover img {
  transform: scale(1.02);
}

.gallery-caption {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  background: linear-gradient(to top, rgba(0, 0, 0, 0.6), transparent);
  padding: 40px 10px 10px;
  color: #fff;
  opacity: 0;
  transition: opacity 0.2s;
}

.gallery-card:hover .gallery-caption {
  opacity: 1;
}

.gallery-title {
  display: block;
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.4;
}

.gallery-meta {
  display: block;
  font-size: 12px;
  opacity: 0.8;
  margin-top: 4px;
}

/* 响应式 */
@media (max-width: 1400px) {
  .gallery-masonry {
    column-count: 3;
  }
}

@media (max-width: 992px) {
  .gallery-masonry {
    column-count: 2;
  }
}

@media (max-width: 640px) {
  .gallery-masonry {
    column-count: 1;
  }
}
</style>
