<template>
  <Portal_list_dialog
    v-model="visible"
    icon="List"
    :title="'快捷流程列表-'+title"
    subtitle="全公司在途待办（试运行除外）· 仅行内办理，批量处理请前往管理控制台"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    console-url="/system/flowcenter/flowtask"
    console-text="进入待办中心"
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
        <span class="sq-ico" :class="priorityClass(r.priority)">
          <el-icon class="hi"><Document /></el-icon>
        </span>
        <div class="pl-main">
          <div class="pl-title">{{ r.title }}</div>
          <div class="pl-sub">
            <span>{{ r.flowName }}</span>
            <span>发起人 {{ r.starterName }}</span>
            <!--或签/会签一单聚合一行：显式列出当前待办办理人，避免同单多任务看起来像重复数据-->
            <span v-if="r.assigneeNames.length">待办人 {{ r.assigneeNames.join('、') }}</span>
            <span>到达 {{ fmtDateTime(r.arriveTime) }}</span>
          </div>
        </div>
        <span class="pl-tag" :class="priorityClass(r.priority)">{{ priorityText(r.priority) }}</span>
        <span class="pl-actions">
          <!--详情：有实例只读查看权限的管理员可见（打开实例详情抽屉，与归属无关）-->
          <el-button v-if="canViewInstance" text type="primary" size="small" @click="openDetail(r)">详情</el-button>
          <!--办理：仅当前登录人是该实例待办办理人之一（后端按 ASSIGNEEKEY 实例级判定，myTaskId=本人任务）-->
          <el-button v-if="r.canHandle" text type="primary" size="small" @click="handle(r)">办理</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">暂无待办</div>
  </Portal_list_dialog>

  <!-- 流程实例详情抽屉（admin 只读形态：流程图+审批时间线+当前执行人；管理动作抽屉内各自按权限显隐） -->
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
import type { HrTodoQuery, HrTodoRow, TodoPriority } from '../../../types/portal';

defineOptions({ name: 'HrTodoDialog' });
const router = useRouter();
const { state } = useHrDialogs();
const taskRunStore = useTaskRunStore();
/** 实例详情走 flowInstance.query 门控；无该权限的门户用户不显示“详情” */
const { hasPerm } = usePermission();
const canViewInstance = hasPerm('flowInstance.query');
const detailDrawerRef = ref<InstanceType<typeof Instance_detail_drawer>>();

const visible = computed({
  get: () => state.todo.visible,
  set: (v) => { state.todo.visible = v; },
});
const query = computed<HrTodoQuery>(() => state.todo.query);
const title = computed(() => query.value.title ?? '当前待办');

const keyword = ref('');
const rows = ref<HrTodoRow[]>([]);
const loading = ref(false);
const total = ref(0);
const page = ref(1);
const pageSize = 10;

const priorityClass = (p: TodoPriority) =>
  p === 'URGENT' ? 'pl-tag-red' : p === 'IMPORTANT' ? 'pl-tag-orange' : 'pl-tag-gray';
const priorityText = (p: TodoPriority) => (p === 'URGENT' ? '紧急' : p === 'IMPORTANT' ? '重要' : '一般');

/** yyyyMMddHHmmss → MM-dd HH:mm */
const fmtDateTime = (s?: string) =>
  s && s.length >= 12 ? `${s.slice(4, 6)}-${s.slice(6, 8)} ${s.slice(8, 10)}:${s.slice(10, 12)}` : '';

const load = async () => {
  loading.value = true;
  try {
    const res = await portalListService.todos({ ...query.value, keyword: keyword.value, page: page.value, pageSize });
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
/** 真实 taskId 走全局办理弹窗；聚合行只带当前用户本人的可办任务 id */
const handle = (r: HrTodoRow) => {
  if (r.myTaskId && !r.myTaskId.startsWith('TASK_')) taskRunStore.open(r.myTaskId);
};
/** 打开流程实例详情抽屉（admin 只读形态，按实例 id） */
const openDetail = (r: HrTodoRow) => detailDrawerRef.value?.openWin(true, r.instanceId);
/** 关闭门户弹窗并进入后台待办中心 */
const goConsole = () => {
  state.todo.visible = false;
  router.push('/system/flowcenter/flowtask');
};

watch(visible, (v) => {
  if (v) {
    keyword.value = query.value.keyword ?? '';
    page.value = query.value.page ?? 1;
    load();
  }
});
//行内办理完成（全局办理窗广播 savedTick）：弹窗开着则即时重查，已办行消失
watch(() => taskRunStore.savedTick, () => {
  if (visible.value) load();
});
</script>
<style scoped>
.sq-ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;flex:none}
.sq-ico .hi{width:19px;height:19px}
.pl-tag-red{background:#fdeeea;color:#d5543f}
.pl-tag-orange{background:#fdf6ec;color:#c0842a}
.pl-tag-gray{background:#f2f3f5;color:#7180a0}
/* 窄屏去掉行左侧图标，内容顶左（用户走查拍板） */
@media (max-width:640px){
  .sq-ico{display:none}
}
</style>
