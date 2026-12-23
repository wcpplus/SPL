<template>
  <Portal_list_dialog
    v-model="visible"
    icon="DataAnalysis"
    :title="'绩效周期列表-' + title"
    subtitle="进行中六档口径（确认中~已发布未归档）"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    :console-url="readonly ? undefined : '/system/perfcycle'"
    :console-text="readonly ? undefined : '进入考核周期'"
    @page-change="onPage"
    @console="goConsole"
  >
    <template #filters>
      <el-input v-model="keyword" placeholder="搜索周期名 / 项目名" clearable @keyup.enter="reload" @clear="reload">
        <template #append><el-button :icon="Search" @click="reload" /></template>
      </el-input>
    </template>

    <!--移动只读模式：明示能力边界，办理类动作统一引导 PC 端-->
    <el-alert v-if="readonly" type="info" :closable="false" show-icon class="readonly-tip"
      title="手机端仅支持查看周期条目，更多操作请登录 PC 端" />

    <div v-if="rows.length">
      <div v-for="r in rows" :key="r.cycleId" class="pl-row">
        <span class="sq-ico"><el-icon class="hi"><DataLine /></el-icon></span>
        <div class="pl-main">
          <!--方案名为主标题（周期名跨方案易重名）；方案被删回退周期名，副行不再重复-->
          <div class="pl-title">{{ r.projectName || r.cycleName }}</div>
          <div class="pl-sub">
            <span v-if="r.projectName">{{ r.cycleName }}</span>
            <span>{{ fmtDate(r.beginDate) || '—' }} ~ {{ fmtDate(r.endDate) || '—' }}</span>
            <span>参与 {{ r.memberCount }} 人</span>
            <!--P6-9：该周期未完成点评面谈数（含点评人空缺缺口），0 不渲染；非已发布周期恒 0-->
            <span v-if="r.pendingInterviewCount > 0" class="pl-interview-pending">
              点评待办 {{ r.pendingInterviewCount }}
            </span>
          </div>
        </div>
        <!-- 阶段标签对齐流程任务卡 pl-tag 语义色：确认/校准/公示=橙，执行/评价=蓝，已发布=绿 -->
        <span class="pl-tag" :class="stageTagClass(r.cstate)">{{ cstateLabel(r.cstate) }}</span>
        <!-- 管理按钮：持后台周期查询点码（078 perfCycle.query）且非只读模式才渲染；只有点按钮才开抽屉，卡片本身不可点 -->
        <span v-if="canManage && !readonly" class="pl-actions">
          <el-button text type="primary" size="small" @click="openManage(r)">管理</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">暂无进行中绩效周期</div>
  </Portal_list_dialog>

  <!-- 周期详情抽屉：异步组件懒加载（首屏不下载该代码块，首次点"管理"才拉取）；
       append-to-body 叠在列表弹窗之上，关闭后回到列表；无路由/inject 耦合，可脱离后台页挂载。
       只读模式（移动 HR 视图）不挂载，异步块不会下载，也杜绝抽屉内办理入口。 -->
  <Perfcycle_detail_win v-if="!readonly" ref="detailRef" @changed="onDetailChanged" />
</template>
<script setup lang="ts">
import { computed, defineAsyncComponent, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { DataLine, Search } from '@element-plus/icons-vue';
import Portal_list_dialog from '../../../components/portal_list_dialog.vue';
import portalPerfService from '../../../service/portalPerfService';
import { useHrDialogs } from '../useHrDialogs';
import { usePermission } from '@/hook/usePermission';
import { fmtDate } from '../../../utils/format';
import { CSTATE_DICT } from
  '@/views/back_console/perf/perfconfirm/utils/perfconfirm';
import type { PerfCycleRow } from '../../../types/portal';

defineOptions({ name: 'HrPerfCycleDialog' });
/**
 * 只读模式（移动 HR 视图传 true）：隐藏行内“管理”按钮与底部“进入考核周期”，
 * 不挂载详情抽屉，顶部明示“更多操作请登录 PC 端”。PC 座舱不传，行为完全不变。
 */
defineProps<{ readonly?: boolean }>();
/** 抽屉内办理后冒泡：本弹窗重查列表，座舱同步刷新阶段环图（CSTATE 可能已变化） */
const emit = defineEmits<{ (e: 'changed'): void }>();

//2341 行重操作抽屉走异步块：Vite 单独切包，门户首屏体积零增加
const Perfcycle_detail_win = defineAsyncComponent(
  () => import('@/views/back_console/perf/perfcycle/components/perfcycle_detail_win.vue'),
);
type DetailWinInstance = InstanceType<typeof Perfcycle_detail_win>;

const router = useRouter();
const { state } = useHrDialogs();
const { hasPerm } = usePermission();
/** 与后台详情接口 GET /api/perfcycle/{id} 同门控；无此点码不渲染管理入口，避免点开撞 403 */
const canManage = hasPerm('perfCycle.query');
const detailRef = ref<DetailWinInstance>();

const visible = computed({
  get: () => state.perfCycle.visible,
  set: (v) => { state.perfCycle.visible = v; },
});
const query = computed(() => state.perfCycle.query);
/** 待办组入口给"绩效考核"；图例下钻给阶段名（如"确认中周期"） */
const title = computed(() => query.value.title ?? '进行中绩效周期');

const keyword = ref('');
const rows = ref<PerfCycleRow[]>([]);
const loading = ref(false);
const total = ref(0);
const page = ref(1);
const pageSize = 10;

const cstateLabel = (cstate: string) => CSTATE_DICT[cstate]?.label ?? '—';
/** 阶段→门户统一标签色（与流程任务卡 pl-tag 五档同款，非 Element el-tag） */
const STAGE_TAG_CLASS: Record<string, string> = {
  '2': 'pl-tag-orange',
  '3': 'pl-tag-blue',
  '4': 'pl-tag-blue',
  '5': 'pl-tag-orange',
  '6': 'pl-tag-orange',
  '7': 'pl-tag-green',
};
const stageTagClass = (cstate: string) => STAGE_TAG_CLASS[cstate] ?? 'pl-tag-gray';

const load = async () => {
  loading.value = true;
  try {
    const res = await portalPerfService.hrPerfCycles({
      ...query.value,
      keyword: keyword.value,
      page: page.value,
      pageSize,
    });
    rows.value = res.data;
    total.value = res.totalSize;
  } finally {
    loading.value = false;
  }
};
const reload = () => { page.value = 1; load(); };
const onPage = (p: number) => { page.value = p; load(); };
/** 关闭门户弹窗并进入后台考核周期页 */
const goConsole = () => {
  state.perfCycle.visible = false;
  router.push('/system/perfcycle');
};
/** 点"管理"：门户内直接开后台同款详情抽屉（按 id 自取详情，列表弹窗保留在下层） */
const openManage = (r: PerfCycleRow) => {
  detailRef.value?.openWin(r.cycleId);
};
/** 抽屉内办理完成：重查本列表（行可能消失/换阶段），并通知座舱刷环图计数 */
const onDetailChanged = () => {
  load();
  emit('changed');
};

watch(visible, (v) => {
  if (v) {
    keyword.value = query.value.keyword ?? '';
    page.value = query.value.page ?? 1;
    load();
  }
});
</script>
<style scoped>
/* 绩效紫图标方块（与员工视图绩效主题色一致；合同/流程弹窗各自域色，是门户既有惯例） */
.sq-ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;flex:none;
  background:var(--perf-bg);color:var(--perf-600)}
.sq-ico .hi{width:19px;height:19px}
/* 窄屏去掉行左侧图标，内容顶左（同流程/合同弹窗走查口径） */
@media (max-width:640px){
  .sq-ico{display:none}
}
/*只读模式顶部提示与首行留间隔*/
.readonly-tip{margin-bottom:10px}
/*P6-9 点评面谈待办红字：与周期详情"执行中"待办同色，0 条不占位*/
.pl-interview-pending{color:var(--el-color-danger);font-weight:600}
</style>
