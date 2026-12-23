<template>
  <div class="same-knows-container">
    <!-- 同类推荐（同一分类） -->
    <div v-if="sameTypeKnowsInitial.length > 0" class="recommend-section">
      <div class="section-header">
        <div class="header-left">
          <span>分类推荐</span>
          <span class="count">({{ expandMap.sameType ? sameTypeKnowsFull.length : sameTypeKnowsInitial.length }})</span>
        </div>
        <div class="header-right" v-if="hasMore('sameType')">
          <el-button link size="small" @click="toggleExpand('sameType')" :loading="loadingMore.sameType">
            {{ expandMap.sameType ? '收起' : '展示更多' }}
            <el-icon>
              <ArrowDown v-if="!expandMap.sameType" />
              <ArrowUp v-else />
            </el-icon>
          </el-button>
        </div>
      </div>
      <ul class="know-list">
        <li v-for="item in displayedSameType" :key="item.id" class="know-item" @click="openKnowViewSide(item.id!)">
          <span class="know-title" v-html="farmHtmlUtils.sanitizeHtml(item.title || '')"></span>
        </li>
      </ul>
    </div>

    <!-- 同标签推荐 -->
    <div v-if="sameTagKnowsInitial.length > 0" class="recommend-section">
      <div class="section-header">
        <div class="header-left">
          <span>标签推荐</span>
          <span class="count">({{ expandMap.sameTag ? sameTagKnowsFull.length : sameTagKnowsInitial.length }})</span>
        </div>
        <div class="header-right" v-if="hasMore('sameTag')">
          <el-button link size="small" @click="toggleExpand('sameTag')" :loading="loadingMore.sameTag">
            {{ expandMap.sameTag ? '收起' : '展示更多' }}
            <el-icon>
              <ArrowDown v-if="!expandMap.sameTag" />
              <ArrowUp v-else />
            </el-icon>
          </el-button>
        </div>
      </div>
      <ul class="know-list">
        <li v-for="item in displayedSameTag" :key="item.id" class="know-item" @click="openKnowViewSide(item.id!)">
          <span class="know-title" v-html="farmHtmlUtils.sanitizeHtml(item.title || '')"></span>
        </li>
      </ul>
    </div>

    <!-- 语义相似推荐 -->
    <div v-if="similarKnowsInitial.length > 0" class="recommend-section">
      <div class="section-header">
        <div class="header-left">
          <span>内容推荐</span>
          <span class="count">({{ expandMap.similar ? similarKnowsFull.length : similarKnowsInitial.length }})</span>
        </div>
        <div class="header-right" v-if="hasMore('similar')">
          <el-button link size="small" @click="toggleExpand('similar')" :loading="loadingMore.similar">
            {{ expandMap.similar ? '收起' : '展示更多' }}
            <el-icon>
              <ArrowDown v-if="!expandMap.similar" />
              <ArrowUp v-else />
            </el-icon>
          </el-button>
        </div>
      </div>
      <ul class="know-list">
        <li v-for="item in displayedSimilar" :key="item.id" class="know-item" @click="openKnowViewSide(item.id!)">
          <span class="know-title" v-html="farmHtmlUtils.sanitizeHtml(item.title || '')"></span>
        </li>
      </ul>
    </div>

    <!-- 加载状态 -->
    <div v-if="loading" class="loading-container">
      <div class="loading-item" v-for="i in 3" :key="i">
        <el-skeleton :rows="2" animated />
      </div>
    </div>

    <!-- 空状态 -->
    <div v-if="!loading && sameTypeKnowsInitial.length === 0 && sameTagKnowsInitial.length === 0 && similarKnowsInitial.length === 0"
      class="empty-state">
      <el-icon>
        <InfoFilled />
      </el-icon>
      <span>暂无相关推荐</span>
    </div>

    <know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
  </div>
</template>

<script setup lang="ts">
import type { DataResponse } from '@/types/commons/DataResponse';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import know_view_side from '../../know/components/know_view_side.vue';
import { ref, onMounted, computed } from 'vue';

// 知识数据类型
interface SkcKnowDto {
  id?: string;
  title?: string;
  docdescribe?: string;
  etime?: string;
  userName?: string;
  author?: string;
  text?: string;
}

const props = defineProps({
  knowId: {
    type: String,
    required: true,
  },
});

const loading = ref(true);
// 初始加载 5 条
const sameTypeKnowsInitial = ref<SkcKnowDto[]>([]);
const sameTagKnowsInitial = ref<SkcKnowDto[]>([]);
const similarKnowsInitial = ref<SkcKnowDto[]>([]);
// 展开后完整数据（最多 10 条）
const sameTypeKnowsFull = ref<SkcKnowDto[]>([]);
const sameTagKnowsFull = ref<SkcKnowDto[]>([]);
const similarKnowsFull = ref<SkcKnowDto[]>([]);
// 展开状态
const expandMap = ref<Record<string, boolean>>({
  sameType: false,
  sameTag: false,
  similar: false,
});
// 加载更多状态
const loadingMore = ref<Record<string, boolean>>({
  sameType: false,
  sameTag: false,
  similar: false,
});
const sideKnowViewRef = ref();

// 知识预览
const openKnowViewSide = (knowId: string | undefined) => {
  if (knowId) {
    sideKnowViewRef.value.openWin(true, knowId);
  }
};

// 加载同类知识
const loadSameTypeKnows = (num: number = INITIAL_NUM) => {
  return new Promise<SkcKnowDto[]>((resolve) => {
    farm2Request
      .submit('api/wknow/sameTypeKnows', RequestTypeEnum.post, null, { id: props.knowId, num })
      .then((response: DataResponse) => {
        if (Array.isArray(response.data)) {
          resolve(response.data as SkcKnowDto[]);
        } else {
          resolve([]);
        }
      })
      .catch(() => {
        resolve([]);
      });
  });
};

// 加载同标签知识
const loadSameTagKnows = (num: number = INITIAL_NUM) => {
  return new Promise<SkcKnowDto[]>((resolve) => {
    farm2Request
      .submit('api/wknow/sameTagKnows', RequestTypeEnum.post, null, { id: props.knowId, num })
      .then((response: DataResponse) => {
        if (Array.isArray(response.data)) {
          resolve(response.data as SkcKnowDto[]);
        } else {
          resolve([]);
        }
      })
      .catch(() => {
        resolve([]);
      });
  });
};

// 加载语义相似知识
const loadSimilarKnows = (num: number = INITIAL_NUM) => {
  return new Promise<SkcKnowDto[]>((resolve) => {
    farm2Request
      .submit('api/wknow/similarKnows', RequestTypeEnum.post, null, { id: props.knowId, num })
      .then((response: DataResponse) => {
        if (Array.isArray(response.data)) {
          resolve(response.data as SkcKnowDto[]);
        } else {
          resolve([]);
        }
      })
      .catch(() => {
        resolve([]);
      });
  });
};

// 常量配置
const INITIAL_NUM = 3;  // 默认初始加载条数
const MAX_NUM = 10;     // 点击更多后最多加载条数

// 初始加载
const loadInitialRecommendations = async () => {
  loading.value = true;
  const [typeResult, tagResult, similarResult] = await Promise.all([
    loadSameTypeKnows(INITIAL_NUM),
    loadSameTagKnows(INITIAL_NUM),
    loadSimilarKnows(INITIAL_NUM),
  ]);
  sameTypeKnowsInitial.value = typeResult;
  sameTagKnowsInitial.value = tagResult;
  similarKnowsInitial.value = similarResult;
  loading.value = false;
};

// 切换展开/收起
const toggleExpand = async (type: 'sameType' | 'sameTag' | 'similar') => {
  // 如果已经展开，直接收起
  if (expandMap.value[type]) {
    expandMap.value[type] = false;
    return;
  }

  // 如果已经加载过完整数据，直接展开
  if (type === 'sameType' && sameTypeKnowsFull.value.length > 0) {
    expandMap.value[type] = true;
    return;
  }
  if (type === 'sameTag' && sameTagKnowsFull.value.length > 0) {
    expandMap.value[type] = true;
    return;
  }
  if (type === 'similar' && similarKnowsFull.value.length > 0) {
    expandMap.value[type] = true;
    return;
  }

  // 否则从后台加载更多
  loadingMore.value[type] = true;
  let fullResult: SkcKnowDto[] = [];
  if (type === 'sameType') {
    fullResult = await loadSameTypeKnows(MAX_NUM);
    sameTypeKnowsFull.value = fullResult;
  } else if (type === 'sameTag') {
    fullResult = await loadSameTagKnows(MAX_NUM);
    sameTagKnowsFull.value = fullResult;
  } else if (type === 'similar') {
    fullResult = await loadSimilarKnows(MAX_NUM);
    similarKnowsFull.value = fullResult;
  }
  loadingMore.value[type] = false;
  expandMap.value[type] = true;
};

// 判断是否还有更多可展示
const hasMore = (type: 'sameType' | 'sameTag' | 'similar') => {
  if (type === 'sameType') {
    // 如果完整数据已加载，判断长度是否大于初始条数
    if (sameTypeKnowsFull.value.length > 0) {
      return sameTypeKnowsFull.value.length > INITIAL_NUM;
    }
    // 如果未加载，初始条数等于请求的初始条数，说明可能还有更多
    return sameTypeKnowsInitial.value.length >= INITIAL_NUM;
  }
  if (type === 'sameTag') {
    if (sameTagKnowsFull.value.length > 0) {
      return sameTagKnowsFull.value.length > INITIAL_NUM;
    }
    return sameTagKnowsInitial.value.length >= INITIAL_NUM;
  }
  if (type === 'similar') {
    if (similarKnowsFull.value.length > 0) {
      return similarKnowsFull.value.length > INITIAL_NUM;
    }
    return similarKnowsInitial.value.length >= INITIAL_NUM;
  }
  return false;
};

// 计算当前显示的列表
const displayedSameType = computed(() => {
  return expandMap.value.sameType && sameTypeKnowsFull.value.length > 0
    ? sameTypeKnowsFull.value
    : sameTypeKnowsInitial.value;
});

const displayedSameTag = computed(() => {
  return expandMap.value.sameTag && sameTagKnowsFull.value.length > 0
    ? sameTagKnowsFull.value
    : sameTagKnowsInitial.value;
});

const displayedSimilar = computed(() => {
  return expandMap.value.similar && similarKnowsFull.value.length > 0
    ? similarKnowsFull.value
    : similarKnowsInitial.value;
});

onMounted(() => {
  loadInitialRecommendations();
});
</script>

<style scoped>
.same-knows-container {
  padding: 12px;
}

.recommend-section {
  margin-bottom: 20px;

  &:last-child {
    margin-bottom: 0;
  }
}

.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  font-weight: 600;
  color: #333;
  padding: 0 4px 8px;
  margin-bottom: 8px;
  border-bottom: 1px solid #f0f0f0;

  .header-left {
    display: flex;
    align-items: center;
    position: relative;
    padding-left: 10px;

    &::before {
      content: "";
      position: absolute;
      left: 0;
      top: 50%;
      transform: translateY(-50%);
      width: 3px;
      height: 14px;
      border-radius: 2px;
      background-color: var(--el-color-primary);
    }

    :deep(.el-icon) {
      margin-right: 5px;
      font-size: 15px;
      color: var(--el-color-primary);
    }

    .count {
      margin-left: 6px;
      font-size: 12px;
      font-weight: normal;
      color: #b0b0b0;
    }
  }

  .header-right {
    :deep(.el-button) {
      font-size: 12px;
      color: #909399;
      padding: 2px 6px;

      &:hover {
        color: var(--el-color-primary);
      }

      .el-icon {
        margin-left: 2px;
        vertical-align: middle;
      }
    }
  }
}

.know-list {
  list-style: none;
  padding: 0 6px;
  margin: 0;
}

.know-item {
  position: relative;
  padding: 7px 8px 7px 20px;
  line-height: 1.3;
  cursor: pointer;
  transition: color 0.2s ease;

  &::before {
    content: "";
    position: absolute;
    left: 6px;
    top: 50%;
    transform: translateY(-50%);
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background-color: var(--el-color-primary);
    opacity: 0.6;
    transition: opacity 0.2s ease;
  }

  &:hover {
    .know-title {
      color: var(--el-color-primary);
    }

    &::before {
      opacity: 1;
    }
  }
}

.know-title {
  display: block;
  font-size: 14px;
  color: #666;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.2s ease;
}

.loading-container {
  padding: 10px;
}

.loading-item {
  margin-bottom: 16px;

  &:last-child {
    margin-bottom: 0;
  }
}

.empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  color: #999;
  padding: 30px;
  font-size: 14px;

  :deep(.el-icon) {
    margin-right: 6px;
  }
}
</style>
