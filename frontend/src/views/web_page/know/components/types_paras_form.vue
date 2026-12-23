<template>
  <div class="filter-bar" style="margin-top: 0px;">
    <!-- 排序切换 -->
    <div class="filter-group">
      <span class="filter-label">排序</span>
      <div class="sort-tabs">
        <span class="sort-tab" :class="{ active: queryParas.sortModel === 'ETIME' }"
          @click="queryParas.sortModel = 'ETIME'">最新</span>
        <span class="sort-tab" :class="{ active: queryParas.sortModel === 'TITLE' }"
          @click="queryParas.sortModel = 'TITLE'">标题</span>
      </div>
    </div>
    <!-- 分页数量 -->
    <div class="filter-group">
      <span class="filter-label">每页</span>
      <el-select size="small" v-model="queryParas.pagesize" style="width: 64px;">
        <el-option label="5条" :value="5" />
        <el-option label="10条" :value="10" />
        <el-option label="20条" :value="20" />
        <el-option label="50条" :value="50" />
      </el-select>
    </div>
    <!-- 视图模式 -->
    <div class="filter-group">
      <span class="filter-label">样式</span>
      <el-select size="small" v-model="queryParas.viewModel" style="width: 94px;">
        <el-option label="默认图文" value="DEFAULT" />
        <el-option label="标题列表" value="TITLES" />
        <el-option label="图片画廊" value="GALLERY" />
      </el-select>
    </div>
    <!-- 展示开关 -->
    <div class="switch-group">
      <label class="switch-item" v-for="item in switchItems" :key="item.key">
        <el-switch v-model="(queryParas as Record<string, boolean | number | string>)[item.key]"
          inline-prompt active-text="开" inactive-text="关"
          :style="item.color ? `--el-switch-on-color:${item.color}` : ''" />
        <span class="switch-label">{{ item.label }}</span>
      </label>
    </div>
    <!-- 返回首页 -->
    <el-button v-if="!props.layoutOrderHorizontal" @click="goToHome" type="primary" plain round size="small"
      style="width:100%;margin-top:10px;">返回首页</el-button>
  </div>
</template>

<script setup lang="ts">
import { reactive, watch, ref, computed } from 'vue';
import type { SearchParas } from '../types/SearchParas';
import farmRoutUtils from '@/hook/farmRoutUtils';
import farmClientUtils from '@/hook/farmClientUtils';
import type { SkcType } from '@/views/back_console/skc_know/skctype/utils/skctype';

// 定义 localStorage 的 key 前缀，每个分类独立存储
const STORAGE_KEY_PREFIX = 'search_params_v1_type_';

// 基础默认参数（不含 sortModel，sortModel 从远程获取）
const baseDefaultParams: Omit<SearchParas, 'sortModel'> = {
  pagesize: 20,
  viewModel: 'DEFAULT',
  showSubType: true,
  showTitle: true,
  showDesc: true,
  showMeta: true,
  showTag: true,
  showType: true,
  showImgs: true,
};

const allSwitchItems = [
  { key: 'showSubType', label: '分类', color: '#4fbe87' },
  { key: 'showDesc', label: '摘要', color: '' },
  { key: 'showMeta', label: '属性', color: '' },
  { key: 'showImgs', label: '图片', color: '' },
  { key: 'showTag', label: '标签', color: '' },
];

// 根据视图模式过滤开关选项
const switchItems = computed(() => {
  if (queryParas.viewModel === 'TITLES') {
    // 标题列表模式只保留分类和属性
    return allSwitchItems.filter(item =>
      ['showSubType', 'showMeta'].includes(item.key)
    );
  }
  if (queryParas.viewModel === 'GALLERY') {
    // 图片画廊模式只保留分类和属性（画廊必定显示图片，不需要开关）
    return allSwitchItems.filter(item =>
      ['showSubType', 'showMeta'].includes(item.key)
    );
  }
  // 默认图文模式显示所有选项
  return allSwitchItems;
});

const props = defineProps({
  searchParasHandle: {
    type: Function,
    required: true,
  },
  layoutOrderHorizontal: {//是否横排
    type: Boolean,
    required: false,
    default: false,
  },
  typeId: {//分类id
    type: String,
    required: false,
  }
});

// 是否已经初始化完成（远程数据已加载）
const isInitialized = ref(false);

// queryParas 初始为空，等待远程数据加载后再初始化
const queryParas = reactive<SearchParas>({
  sortModel: 'TITLE', // 临时默认值，会被覆盖
  ...baseDefaultParams,
});

// 获取指定分类的 storage key
const getStorageKey = (typeId: string): string => `${STORAGE_KEY_PREFIX}${typeId}`;

// 从 localStorage 加载参数（本地优先覆盖默认值）
const loadLocalParams = (typeId: string, defaultSortModel: string): SearchParas => {
  const defaultParams: SearchParas = {
    sortModel: defaultSortModel,
    ...baseDefaultParams,
  };

  try {
    const stored = localStorage.getItem(getStorageKey(typeId));
    if (stored) {
      const parsed = JSON.parse(stored);
      const keys = Object.keys(defaultParams) as (keyof SearchParas)[];
      const mergedParams = { ...defaultParams };
      for (const key of keys) {
        if (key in parsed) {
          mergedParams[key] = parsed[key];
        }
      }
      return mergedParams;
    }
  } catch (e) {
    console.warn('Failed to parse saved search params, using defaults.', e);
  }
  return defaultParams;
};

// 加载远程默认参数，然后合并本地参数，最后通知父组件
const loadRemoteDefaultParams = (typeId: string) => {
  isInitialized.value = false;
  currentTypeId.value = typeId;
  farmClientUtils.postObject('api/wtype/type', { id: typeId }, (type: object) => {
    const thisType = type as SkcType;
    // 获取远程默认排序类型，如果没有则使用 'TITLE'
    const remoteSortModel = thisType.sortmodel || 'TITLE';

    // 合并远程默认值和本地存储的自定义值（本地优先）
    const finalParams = loadLocalParams(typeId, remoteSortModel);
    // 如果分类保存了视图模式，使用它
    if (thisType.viewmodel) {
      finalParams.viewModel = thisType.viewmodel as SearchParas['viewModel'];
    }

    // 更新 queryParas
    Object.assign(queryParas, finalParams);

    // 标记初始化完成
    isInitialized.value = true;

    // 首次加载完成后通知父组件
    props.searchParasHandle({ ...queryParas });
  });
};

// 当前分类ID的引用，用于保存时确定存储位置
const currentTypeId = ref('');

// 监听变化并保存到 localStorage + 通知父组件（仅在初始化完成后）
watch(
  () => ({ ...queryParas }),
  (newVal) => {
    try {
      if (currentTypeId.value) {
        localStorage.setItem(getStorageKey(currentTypeId.value), JSON.stringify(newVal));
      }
    } catch (e) {
      console.error('Failed to save search params to localStorage', e);
    }
    // 只有在初始化完成后才通知父组件，避免重复触发
    if (isInitialized.value) {
      props.searchParasHandle(newVal);
    }
  },
  { deep: true }
);

watch(
  () => props.typeId,
  (newVal) => {
    if (!newVal) {
      // 不传分类时，使用本地缓存或默认参数直接初始化
      const finalParams = loadLocalParams('', 'TITLE');
      Object.assign(queryParas, finalParams);
      isInitialized.value = true;
      props.searchParasHandle({ ...queryParas });
      return;
    }
    loadRemoteDefaultParams(newVal);
  },
  { immediate: true }
);



const goToHome = () => {
  farmRoutUtils.goToHome();
};
</script>

<style scoped>
.filter-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 12px;
  padding: 10px 14px;
  background: linear-gradient(to right, #f8fafd, #f3f7fe);
  border-radius: 12px;
  border: 1px solid rgba(67, 121, 198, 0.08);
}

/* 小组容器 */
.filter-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-label {
  font-size: 12px;
  color: #9aa3b3;
  white-space: nowrap;
  font-weight: 500;
}

/* 排序切换按鑰 */
.sort-tabs {
  display: flex;
  background: rgba(67, 121, 198, 0.08);
  border-radius: 8px;
  padding: 2px;
}

.sort-tab {
  font-size: 12px;
  padding: 3px 10px;
  border-radius: 6px;
  cursor: pointer;
  color: #6b7691;
  transition: background 0.2s, color 0.2s;
  white-space: nowrap;
  font-weight: 500;
  user-select: none;
}

.sort-tab.active {
  background: #fff;
  color: var(--el-skc-theme-h-color);
  box-shadow: 0 1px 4px rgba(67, 121, 198, 0.15);
}

/* 展示属性线分隔 */
.filter-divider {
  width: 1px;
  height: 22px;
  background: rgba(67, 121, 198, 0.12);
  flex-shrink: 0;
}

/* 开关组 */
.switch-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}

.switch-item {
  display: flex;
  align-items: center;
  gap: 5px;
  cursor: pointer;
  user-select: none;
}

.switch-label {
  font-size: 12px;
  color: #7a8399;
  white-space: nowrap;
}
</style>
