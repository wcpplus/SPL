<template>
  <Portal_list_dialog
    v-model="visible"
    icon="Tickets"
    :title="title"
    subtitle="在途流程实例（试运行除外）· 本人待办可办理，其余仅查看详情"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    console-url="/system/flowcenter/flowinstance"
    console-text="进入流程实例"
    @page-change="onPage"
    @console="goConsole"
  >
    <template #filters>
      <el-input v-model="keyword" placeholder="搜索标题 / 发起人" clearable @keyup.enter="reload" @clear="reload">
        <template #append><el-button :icon="Search" @click="reload" /></template>
      </el-input>
    </template>

    <div v-if="rows.length">
      <div v-for="r in rows" :key="r.instanceId" class="pl-row">
        <span class="sq-ico"><el-icon class="hi"><Document /></el-icon></span>
        <div class="pl-main">
          <div class="pl-title">{{ r.title }}</div>
          <div class="pl-sub">
            <span>{{ r.flowName }}</span>
            <span>发起人 {{ r.starterName }}</span>
            <span>当前节点 {{ r.currentNode }}</span>
            <span>{{ fmtDate(r.startTime) }}</span>
          </div>
        </div>
        <span class="pl-tag pl-tag-blue">{{ r.stateName }}</span>
        <span class="pl-actions">
          <!--办理：仅当前登录人是该实例在途待办办理人（后端 CANHANDLE 按 ASSIGNEEKEY 判定，myTaskId=本人任务）-->
          <el-button v-if="r.canHandle" text type="primary" size="small" @click="handle(r)">办理</el-button>
          <!--详情：他人实例只读查看（打开实例详情抽屉，与归属无关，按 flowInstance.query 权限显隐）-->
          <el-button v-else-if="canViewInstance" text type="primary" size="small" @click="openDetail(r)">详情</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">暂无流程实例</div>
  </Portal_list_dialog>

  <!-- 流程实例详情抽屉（admin 只读形态：流程图+审批时间线+当前执行人；他人实例只能走这里查看） -->
  <Instance_detail_drawer v-if="canViewInstance" ref="detailDrawerRef" mode="admin" />
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { Document, Search } from '@element-plus/icons-vue';
import Portal_list_dialog from '../../../components/portal_list_dialog.vue';
import portalListService from '../../../service/portalListService';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { usePermission } from '@/hook/usePermission';
import Instance_detail_drawer from '@/views/flowcenter/components/instance_detail_drawer.vue';
import { useHrDialogs } from '../useHrDialogs';
import type { FlowInstanceQuery, FlowInstanceRow } from '../../../types/portal';

defineOptions({ name: 'HrInstanceDialog' });
const router = useRouter();
const { state } = useHrDialogs();
const taskRunStore = useTaskRunStore();
/** 实例详情走 flowInstance.query 门控；无该权限的门户用户看不到"详情"，他人实例不显示任何操作 */
const { hasPerm } = usePermission();
const canViewInstance = hasPerm('flowInstance.query');
const detailDrawerRef = ref<InstanceType<typeof Instance_detail_drawer>>();

const visible = computed({
  get: () => state.instance.visible,
  set: (v) => { state.instance.visible = v; },
});
const query = computed<FlowInstanceQuery>(() => state.instance.query);
const title = computed(() => query.value.title ?? '流程实例');

const keyword = ref('');
const rows = ref<FlowInstanceRow[]>([]);
const loading = ref(false);
const total = ref(0);
const page = ref(1);
const pageSize = 10;

const fmtDate = (s?: string) =>
  s && s.length >= 8 ? `${s.slice(0, 4)}-${s.slice(4, 6)}-${s.slice(6, 8)}` : '';

const load = async () => {
  loading.value = true;
  try {
    const res = await portalListService.instances({ ...query.value, keyword: keyword.value, page: page.value, pageSize });
    rows.value = res.data;
    total.value = res.totalSize;
    //办完本页最后一条：当前页查空时回退第 1 页（page>1 守卫防循环）
    if (!res.data.length && page.value > 1) {
      page.value = 1;
      await load();
    }
  } finally {
    loading.value = false;
  }
};
const reload = () => { page.value = 1; load(); };
const onPage = (p: number) => { page.value = p; load(); };
/** 只带本人任务 id：他人实例不会出现"办理"按钮，杜绝点了才报"待办不存在或已不属于您" */
const handle = (r: FlowInstanceRow) => {
  if (r.myTaskId && !r.myTaskId.startsWith('TASK_')) taskRunStore.open(r.myTaskId);
};
/** 打开流程实例详情抽屉（admin 只读形态，按实例 id，与归属无关） */
const openDetail = (r: FlowInstanceRow) => detailDrawerRef.value?.openWin(true, r.instanceId);
/** 关闭门户弹窗并进入后台流程实例列表 */
const goConsole = () => {
  state.instance.visible = false;
  router.push('/system/flowcenter/flowinstance');
};

watch(visible, (v) => {
  if (v) {
    keyword.value = query.value.keyword ?? '';
    page.value = query.value.page ?? 1;
    load();
  }
});
//行内办理完成（全局办理窗广播 savedTick）：弹窗开着则即时重查
watch(() => taskRunStore.savedTick, () => {
  if (visible.value) load();
});
</script>
<style scoped>
.sq-ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;flex:none;
  background:#e2ebf8;color:#3459bc}
.sq-ico .hi{width:19px;height:19px}
/* 窄屏去掉行左侧图标，内容顶左（用户走查拍板） */
@media (max-width:640px){
  .sq-ico{display:none}
}
</style>
