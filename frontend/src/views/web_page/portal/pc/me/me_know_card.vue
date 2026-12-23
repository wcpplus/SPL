<template>
  <Portal_card icon="Collection" title="知识">
    <template #more>
      <span v-if="showSearch" class="more-act" @click="searchDrawerStore.open()">
        <el-icon class="hi" style="width:14px;height:14px"><Search /></el-icon>检索
      </span>
      <span class="more-act" @click="knowDrawerStore.open()">
        <el-icon class="hi" style="width:14px;height:14px"><Collection /></el-icon>知识库
      </span>
    </template>

    <div v-if="types.length" class="know-tabs">
      <span v-for="t in types" :key="t.ID" class="ktab" :class="{ active: activeId === t.ID }"
        @click="switchTab(t.ID)">{{ t.NAME }}</span>
    </div>

    <!--know-list：固定最小高度（5 行×58px），切分类/加载瞬间卡片不再塌缩跳动-->
    <div v-loading="loading" class="know-list">
      <template v-if="showKnows.length">
        <div v-for="k in showKnows" :key="k.knowId" class="know-row" @click="openKnow(k.knowId)">
          <span class="sq t-brand k-ico"><el-icon class="hi" style="width:16px;height:16px"><Document /></el-icon></span>
          <span class="k-main">
            <span class="k-title">{{ k.title }}</span>
            <span class="k-sub">{{ k.typeTitles || '知识' }} · 更新于 {{ fmtDay(k.etime) }}</span>
          </span>
          <el-icon class="chev hi"><ArrowRight /></el-icon>
        </div>
      </template>
      <div v-else-if="!loading" class="empty-mini">{{ types.length ? '暂无内容' : '暂无可阅读的知识分类' }}</div>
    </div>

    <Know_view_side ref="viewSideRef" title="知识预览" />
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import farmClientUtils from '@/hook/farmClientUtils';
import type { DataResult } from '@/types/commons/DataResult';
import { useKnowDrawerStore } from '@/store/useKnowDrawerStore';
import { useSearchDrawerStore } from '@/store/useSearchDrawerStore';
import Portal_card from '../../components/portal_card.vue';
import Know_view_side from '@/views/web_page/know/components/know_view_side.vue';

defineOptions({ name: 'MeKnowCard' });
/** showSearch：是否显示全文检索入口（HR 驾驶舱显示，员工工作台不显示） */
defineProps<{ showSearch?: boolean }>();
interface KnowRow { knowId: string; title: string; etime?: string; typeTitles?: string }
/** 一级分类行：DataResult 大写字段 */
interface RootType { ID: string; NAME: string }

/** 每个分类只展示最新 N 条，完整浏览走右上角“知识库”抽屉 */
const SHOW_LIMIT = 5;

const knowDrawerStore = useKnowDrawerStore();
const searchDrawerStore = useSearchDrawerStore();
const types = ref<RootType[]>([]);
const activeId = ref('');
const loading = ref(false);
const knows = ref<KnowRow[]>([]);
const cache = new Map<string, KnowRow[]>();
const viewSideRef = ref();
const showKnows = computed(() => knows.value.slice(0, SHOW_LIMIT));

const fmtDay = (s?: string): string => (s && s.length >= 8 ? `${s.slice(4, 6)}-${s.slice(6, 8)}` : '');
const openKnow = (knowId: string) => viewSideRef.value?.openWin(true, knowId);

const loadTab = (typeId: string) => {
  if (cache.has(typeId)) {
    knows.value = cache.get(typeId)!;
    return;
  }
  knows.value = [];
  // 整棵子树（该分类+全部子分类）聚合，按 ETIME 统一倒序（后端页大小 20）；无读权限返回空数组（空态）
  // loading 交给 postList 托管，成功/失败都会复位
  farmClientUtils.postList('api/wtype/loadTreeKnowsByTypeId', { id: typeId, num: 1 }, (rows) => {
    const data = (rows ?? []) as unknown as KnowRow[];
    cache.set(typeId, data);
    knows.value = data;
  }, loading);
};

const switchTab = (typeId: string) => {
  activeId.value = typeId;
  loadTab(typeId);
};

onMounted(() => {
  loading.value = true;
  // 空规则 → 一级目录（PARENTID=NONE），后端按 SORTCODE 排序并做阅读权限过滤
  // loading 手动托管：衔接 loadTab 的 100ms 延时，避免遮罩闪烁
  farm2Request
    .search('api/wtype/tree', { rules: [] })
    .then((res: DataResult) => {
      types.value = (res.data ?? []) as unknown as RootType[];
      if (types.value.length) {
        // 默认选中第一个一级分类（activeId 控制标签高亮，漏赋值会导致无选中态）
        activeId.value = types.value[0].ID;
        loadTab(activeId.value);
      } else {
        loading.value = false;
      }
    })
    .catch(() => {
      types.value = [];
      loading.value = false;
    });
});
</script>
