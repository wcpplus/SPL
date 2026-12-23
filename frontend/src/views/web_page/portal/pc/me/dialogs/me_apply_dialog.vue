<template>
  <Portal_list_dialog
    v-model="visible"
    icon="Document"
    title="我的申请"
    subtitle="默认显示进行中的申请 · 已完成可在上方筛选，或进入后台查看全部"
    :loading="loading"
    :total-size="total"
    :page="page"
    :page-size="pageSize"
    console-url="/system/flowcenter/flowmine"
    :console-text="consoleText"
    @page-change="onPage"
    @console="goConsole"
  >
    <template #filters>
      <el-radio-group v-model="stateFilter" @change="reload">
        <el-radio-button value="1">进行中</el-radio-button>
        <el-radio-button value="2">已完成</el-radio-button>
        <el-radio-button value="">全部</el-radio-button>
      </el-radio-group>
      <el-input v-model="keyword" class="apply-search" placeholder="搜索实例标题" clearable
        @keyup.enter="reload" @clear="reload">
        <template #append><el-button :icon="Search" @click="reload" /></template>
      </el-input>
    </template>

    <div v-if="rows.length">
      <div v-for="r in rows" :key="r.ID" class="pl-row" :class="{ 'is-done': r.STATE === '2' }">
        <span class="sq-ico">
          <el-icon class="hi"><Document /></el-icon>
        </span>
        <div class="pl-main">
          <div class="pl-title">{{ r.TITLE }}</div>
          <div class="pl-sub">
            <span v-if="(r.PARALLELCOUNT ?? 0) > 0" class="parallel">并行中×{{ r.PARALLELCOUNT }}</span>
            <span v-if="r.WAITTRIGERTIME" class="timer">定时等待 {{ dic.formatTime14(r.WAITTRIGERTIME ?? '') }}</span>
            <span>发起 {{ dic.formatTime14(r.CTIME) }}</span>
          </div>
        </div>
        <!--完成态低调灰字标签；其余状态按语义色，异常保持醒目-->
        <el-tag v-if="r.STATE === '2'" size="small" effect="plain" type="info" class="done-tag">已完成</el-tag>
        <el-tag v-else-if="!r.WAITTRIGERTIME" size="small" :type="dic.instanceStateType(r.STATE)">
          {{ dic.instanceStateName(r.STATE) }}
        </el-tag>
        <el-tag v-else size="small" type="info">定时等待中</el-tag>
        <span class="pl-actions">
          <el-button :type="r.STATE === '2' ? 'info' : 'primary'" text size="small" @click="openDetail(r)">详情</el-button>
        </span>
      </div>
    </div>
    <div v-else-if="!loading" class="pl-empty">{{ emptyText }}</div>

    <!--实例详情抽屉（发起人形态：流程图+审批时间线）-->
    <Instance_detail_drawer mode="mine" ref="detailDrawerRef" />
  </Portal_list_dialog>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { Document, Search } from '@element-plus/icons-vue';
import Portal_list_dialog from '../../../components/portal_list_dialog.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Instance_detail_drawer from '@/views/flowcenter/components/instance_detail_drawer.vue';
import dic from '@/views/flowcenter/utils/dictinarys';
import { useMeDialogs } from '../useMeDialogs';

defineOptions({ name: 'MeApplyDialog' });
interface MineInstanceRow {
  ID: string;
  TITLE?: string;
  FLOWKEY?: string;
  STATE: string;
  CTIME: string;
  PARALLELCOUNT?: number;
  WAITTRIGERTIME?: string;
}
const router = useRouter();
const { state } = useMeDialogs();
const detailDrawerRef = ref();

const visible = computed({
  get: () => state.apply.visible,
  set: (v) => { state.apply.visible = v; },
});

/** 状态筛选：默认 '1' 进行中 / '2' 已完成 / '' 全部（已取消/异常在“全部”可见） */
const stateFilter = ref('1');
const keyword = ref('');
const rows = ref<MineInstanceRow[]>([]);
const loading = ref(false);
const total = ref(0);
/** 全部申请总数（含已完成），只用于右下角"进入我的申请（共 N 条）" */
const allTotal = ref(0);
const page = ref(1);
const pageSize = 10;
const consoleText = computed(() => allTotal.value > 0
  ? `进入我的申请（共 ${allTotal.value} 条）`
  : '进入我的申请');
const emptyText = computed(() => {
  const kw = keyword.value.trim();
  if (kw) {
    return `未找到匹配“${kw}”的申请`;
  }
  if (stateFilter.value === '1') {
    return '暂无进行中的申请';
  }
  if (stateFilter.value === '2') {
    return '暂无已完成的申请';
  }
  return '暂无申请';
});

const load = async () => {
  loading.value = true;
  try {
    const rules: Array<{ key: string; value: string; compara: string }> = [];
    if (stateFilter.value) rules.push({ key: 'STATE', value: stateFilter.value, compara: '=' });
    if (keyword.value) rules.push({ key: 'default', value: keyword.value, compara: 'like' });
    const res = await farm2Request.search('api/flowmine/instances/query', {
      page: page.value,
      pageSize,
      rules,
    }, loading);
    rows.value = (res.data ?? []) as MineInstanceRow[];
    total.value = res.totalSize ?? 0;
    if (!rows.value.length && page.value > 1) {
      page.value = 1;
      await load();
    }
  } catch {
    rows.value = [];
    total.value = 0;
  } finally {
    loading.value = false;
  }
};
/** 轻量取全部申请总数（pageSize=1，只消费 totalSize，含已完成），用于后台入口文案；
 *  顶部 hero 大数字使用 myApplying 的进行中口径，不是这个数。 */
const loadAllTotal = async () => {
  try {
    const res = await farm2Request.search('api/flowmine/instances/query', {
      page: 1,
      pageSize: 1,
      rules: [],
    });
    allTotal.value = res.totalSize ?? 0;
  } catch {
    allTotal.value = 0;
  }
};
const reload = () => { page.value = 1; load(); };
const onPage = (p: number) => { page.value = p; load(); };
const openDetail = (r: MineInstanceRow) => detailDrawerRef.value.openWin(true, r.ID);
/** 关闭门户弹窗并进入后台“我的申请” */
const goConsole = () => {
  state.apply.visible = false;
  router.push('/system/flowcenter/flowmine');
};

watch(visible, (v) => {
  if (v) {
    stateFilter.value = '1';
    keyword.value = '';
    page.value = 1;
    load();
    loadAllTotal();
  }
});
</script>
<style scoped>
.sq-ico{width:38px;height:38px;border-radius:11px;display:grid;place-items:center;flex:none}
.sq-ico .hi{width:19px;height:19px}
.pl-sub .parallel{color:#4D70CE}
.pl-sub .timer{color:#909399}
/* 已完成行整体弱化：标题次要色、常规字重、悬浮不再蓝底高亮 */
.pl-row.is-done:hover{background:#fafafa}
.pl-row.is-done .pl-title{color:var(--pd-t3,#909399);font-weight:500}
.pl-row.is-done .sq-ico{opacity:.55}
.done-tag{border:0;background:#f4f5f7!important;color:#a8abb2!important}
/* 窄屏：去掉行左侧图标（用户走查拍板，与 HR 四弹窗统一）；隐藏检索框只留三态筛选 */
@media (max-width:640px){
  .sq-ico{display:none}
  .apply-search{display:none}
}
</style>
