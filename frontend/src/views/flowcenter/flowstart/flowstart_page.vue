<template>
  <el-container class="fc-page">
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main class="fc-page__main">
      <el-container class="fc-layout">
        <!--左：全量流程分类树（累计数量；点击按分类含子树筛选）-->
        <el-aside width="264px" class="fc-side">
          <div class="fc-side__title">流程分类</div>
          <Flow_category_tree
            :categories="categories"
            :flows="flows"
            @select="onSelectCategory"
          />
        </el-aside>

        <!--右：标题/搜索 + 卡片栅格-->
        <div class="fc-content">
          <div class="fc-content__head">
            <div class="fc-content__heading">
              <h2 class="fc-content__title">{{ headTitle }}</h2>
              <p class="fc-content__sub">选择需要发起的审批流程，点击卡片即可填写并提交</p>
            </div>
            <el-input
              v-model="filterName"
              class="fc-content__search"
              placeholder="搜索流程名称"
              clearable
              :prefix-icon="Search"
            />
          </div>

          <div class="fc-content__meta">
            <span>共 <strong>{{ categoryFlows.length }}</strong> 个可发起流程</span>
            <span
              v-if="filterName.trim() && filteredFlows.length !== categoryFlows.length"
              class="fc-content__hit"
            >名称命中 {{ filteredFlows.length }} 个</span>
          </div>

          <div v-loading="loading" class="fc-content__body">
            <div v-if="filteredFlows.length" class="fc-grid">
              <Flow_start_card
                v-for="flow in filteredFlows"
                :key="flow.flowkey"
                :flow="flow"
                @start="openStart"
              />
            </div>

            <!--空状态：系统无任何可发起流程-->
            <el-empty v-else-if="flows.length === 0" description="系统暂无可发起流程" class="fc-empty">
              <p class="fc-empty__hint">当前没有可发起的审批流程，如有需要请联系管理员</p>
            </el-empty>

            <!--空状态：搜索无结果-->
            <el-empty
              v-else-if="isSearchEmpty"
              :description="`未找到包含「${filterName.trim()}」的流程`"
              class="fc-empty"
            >
              <el-button type="primary" plain @click="filterName = ''">清除搜索</el-button>
            </el-empty>

            <!--空状态：所选范围下无流程-->
            <el-empty v-else description="该范围内暂无可发起流程" class="fc-empty">
              <el-button type="primary" plain @click="resetToAll">查看全部流程</el-button>
            </el-empty>
          </div>
        </div>
      </el-container>
    </el-main>

    <!--发起弹窗（保持 openWin(flow) 契约，不改动）-->
    <Flow_start_dialog ref="startDialogRef" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { Search } from '@element-plus/icons-vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import Flow_start_dialog from './components/flow_start_dialog.vue';
import Flow_start_card from './components/flow_start_card.vue';
import Flow_category_tree from './components/flow_category_tree.vue';
import type {
  CategorySelection, FlowCategoryNode, StartableFlow,
} from '@/views/flowcenter/types';

const loading = ref(true);
const flows = ref<StartableFlow[]>([]);
const categories = ref<FlowCategoryNode[]>([]);
const filterName = ref('');
/**当前分类选择（默认全部）；CAT 携带子树全部 id */
const selection = ref<CategorySelection>({ mode: 'ALL' });
const startDialogRef = ref();

/**并发加载：可发起卡片 + 全量分类 */
const loadAll = async () => {
  loading.value = true;
  try {
    const [flowsResp, categoriesResp] = await Promise.all([
      farm2Request.submit('api/flowstart/myflows', RequestTypeEnum.get, null),
      farm2Request.submit('api/flowstart/categories', RequestTypeEnum.get, null),
    ]);
    flows.value = (flowsResp.data ?? []) as StartableFlow[];
    categories.value = (categoriesResp.data ?? []) as FlowCategoryNode[];
  } catch (msg) {
    notice.byError(msg as string);
  } finally {
    loading.value = false;
  }
};

/**按当前分类（含子树 / 未分类）过滤 */
const categoryFlows = computed<StartableFlow[]>(() => {
  const current = selection.value;
  if (current.mode === 'ALL') {
    return flows.value;
  }
  if (current.mode === 'UNCAT') {
    return flows.value.filter(f => !f.categoryid || f.categoryid === 'NONE');
  }
  const subtree = new Set(current.ids);
  return flows.value.filter(f => subtree.has(f.categoryid));
});

/**在分类结果上再按名称过滤 */
const filteredFlows = computed<StartableFlow[]>(() => {
  const word = filterName.value.trim();
  if (!word) return categoryFlows.value;
  return categoryFlows.value.filter(f => f.name.includes(word));
});

const headTitle = computed(() => {
  const current = selection.value;
  if (current.mode === 'CAT') return current.name;
  if (current.mode === 'UNCAT') return '未分类';
  return '全部流程';
});

/**搜索词是否为空结果的原因（当前范围本身有数据） */
const isSearchEmpty = computed(() => {
  const word = filterName.value.trim();
  return !!word && categoryFlows.value.length > 0 && filteredFlows.value.length === 0;
});

const onSelectCategory = (payload: CategorySelection) => {
  selection.value = payload;
};

const resetToAll = () => {
  selection.value = { mode: 'ALL' };
  filterName.value = '';
};

const openStart = (flow: StartableFlow) => {
  startDialogRef.value?.openWin(flow);
};

onMounted(() => {
  loadAll();
});
</script>

<style scoped>
/* 本页设计令牌（阴影由文字色低透明度派生，深浅色自适应；圆角统一） */
.fc-page {
  --fc-radius-card: 12px;
  --fc-radius-side: 10px;
  --fc-shadow-card:
    0 1px 2px color-mix(in srgb, var(--el-text-color-primary) 5%, transparent),
    0 4px 12px color-mix(in srgb, var(--el-text-color-primary) 4%, transparent);
  --fc-shadow-card-hover:
    0 4px 8px color-mix(in srgb, var(--el-text-color-primary) 6%, transparent),
    0 12px 28px color-mix(in srgb, var(--el-text-color-primary) 10%, transparent);
}

/* 整页占满可视高度，禁止页面级滚动——只允许卡片区内部滚动 */
.fc-page {
  height: 100%;
}
.fc-page__main {
  /* 全局 base.css 将 el-main padding 置 0，这里显式留白（顶部由 header 间距承接） */
  padding: 0 20px 20px;
  overflow: hidden;/*关键：el-main 自身不出现滚动条*/
}

/* 左树 + 右内容：填满主区高度 */
.fc-layout {
  height: 100%;
  align-items: stretch;
  gap: 20px;
}

/* 左侧分类卡片：高度受限，分类多时侧栏自身滚动（标题固定） */
.fc-side {
  height: 100%;/*撑满 el-aside（el-aside 随 stretch 满高）*/
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 14px 12px;
  background-color: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: var(--fc-radius-side);
  box-shadow: var(--fc-shadow-card);
  overflow: hidden;
}
/*树组件根节点（.fct）占满剩余高度并内部滚动*/
.fc-side > :deep(.fct) {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}
.fc-side__title {
  padding: 0 8px 12px;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

/* 右侧 */
.fc-content {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 0;/*允许子项 body 在 flex 内收缩并出滚动条*/
  display: flex;
  flex-direction: column;
}
.fc-content__head {
  flex-shrink: 0;/*标题区固定不滚动*/
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 16px;
}
.fc-content__title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  line-height: 1.3;
  color: var(--el-text-color-primary);
}
.fc-content__sub {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.fc-content__search {
  width: 280px;
}

.fc-content__meta {
  flex-shrink: 0;/*数量行固定*/
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.fc-content__meta strong {
  color: var(--el-text-color-primary);
  font-weight: 600;
}
.fc-content__hit {
  color: var(--el-color-primary);
}

.fc-content__body {
  flex: 1 1 auto;
  min-height: 0;/*唯一滚动区：标题/搜索/数量行固定，卡片网格在此内部滚动*/
  overflow-y: auto;
  padding-right: 4px;
}
.fc-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(248px, 1fr));
  gap: 20px;
  align-items: stretch;
}

/* 空状态 */
.fc-empty {
  padding: 48px 0;
}
.fc-empty__hint {
  margin: 12px 0 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

@media (max-width: 640px) {
  .fc-page__main {
    padding: 16px;
  }
  .fc-content__search {
    width: 100%;
  }
}
</style>
