<template>
  <!-- 绩效周期选择弹窗（P6-1）：左侧项目分类树 + 右侧周期表格 + 后台分页（蓝本 localuser_choose） -->
  <el-dialog v-model="visible" title="选择绩效周期" width="min(1040px, calc(100vw - 16px))"
    :append-to-body="true" :close-on-click-modal="false" class="cc-dialog"
    style="background-color: var(--el-skc-theme-gray-color);">
    <el-container>
      <el-main>
        <el-container>
          <el-aside width="240px" class="cc-aside">
            <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
              :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/perfptype/tree"
              :expandDepth="2"></Data_tree>
          </el-aside>
          <el-container>
            <el-header>
              <Data_querys placeholder="周期名称 / 所属项目" :isShowQueryPlus="false"></Data_querys>
            </el-header>
            <el-main>
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" style="width: 100%" :stripe="true"
                  max-height="360" :highlight-current-row="true" class="table">
                  <el-table-column prop="name" label="周期名称" min-width="180" show-overflow-tooltip />
                  <el-table-column prop="projectname" label="所属考核项目" min-width="180" show-overflow-tooltip />
                  <el-table-column label="发布时间" width="120">
                    <template #default="{ row }">{{ fmtTime(row.publishtime) }}</template>
                  </el-table-column>
                  <el-table-column fixed="right" label="操作" width="90" align="center">
                    <template #default="{ row }">
                      <el-button link type="primary" icon="Select" size="small" @click="choose(row)">选择</el-button>
                    </template>
                  </el-table-column>
                  <template #empty>
                    <span class="el-table__empty-text">暂无已发布的定档周期</span>
                  </template>
                </el-table>
              </div>
            </el-main>
            <el-footer>
              <Data_page :remoteData="dataResult" />
            </el-footer>
          </el-container>
        </el-container>
      </el-main>
    </el-container>
  </el-dialog>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import mitt from 'mitt';
import Data_tree from '@/components/datas/data_tree.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import { PageEvent } from '@/types/commons/PageEvent';
import notice from '@/components/msg/FarmNotice';
import { queryCyclePage } from '../utils/perftreview';
import type { CycleOption } from '../utils/perftreview';

const props = defineProps<{ choosehandle: (cycle: CycleOption) => void }>();

const eventBus = mitt();
provide('eventBus', eventBus);

const visible = ref(false);
const loadingFlag = ref(false);
const dataQuery = reactive({ page: 1, pageSize: 10, keyword: '', projectId: '', categoryId: '' });
const dataResult = reactive<{ data: CycleOption[]; totalSize: number; totalPage: number; page: number; pageSize: number }>({
  data: [], totalSize: 0, totalPage: 0, page: 1, pageSize: 10,
});

const doDataQuery = (merge?: Partial<typeof dataQuery>) => {
  Object.assign(dataQuery, merge);
  loadingFlag.value = true;
  queryCyclePage({ ...dataQuery })
    .then((res) => Object.assign(dataResult, res))
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => { loadingFlag.value = false; });
};

const choose = (row: CycleOption) => {
  props.choosehandle(row);
  visible.value = false;
};

const fmtTime = (raw?: string | null) => {
  if (!raw || raw.length < 8) { return raw || '—'; }
  return `${raw.slice(0, 4)}-${raw.slice(4, 6)}-${raw.slice(6, 8)}`;
};

const openWin = () => {
  Object.assign(dataQuery, { page: 1, pageSize: 10, keyword: '', projectId: '', categoryId: '' });
  visible.value = true;
  doDataQuery({ page: 1 });
};

onMounted(() => {
  // 左树点分类：按分类子树过滤
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    const r = row as { ID?: string; id?: string };
    doDataQuery({ categoryId: r.ID ?? r.id ?? '', projectId: '', page: 1 });
  });
  // 搜索框（default 关键字）与分页（page/pageSize）统一走 data_do_query
  eventBus.on(PageEvent.data_do_query, (q) => {
    const query = (q || {}) as { rules?: { key: string; value: string }[]; page?: number; pageSize?: number };
    const defaultRule = query.rules?.find((r) => r.key === 'default');
    doDataQuery({
      keyword: defaultRule ? defaultRule.value : dataQuery.keyword,
      page: query.page ?? 1,
      pageSize: query.pageSize ?? dataQuery.pageSize,
    });
  });
});

onBeforeUnmount(() => { eventBus.all.clear(); });

defineExpose({ openWin });
</script>

<style scoped>
.cc-aside {
  min-height: 420px;
}
</style>
