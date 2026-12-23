<template>
  <div>
    <div class="m-sec">
      <span class="m-sec-ico"><el-icon class="hi"><List /></el-icon></span>
      <h2>我的待办</h2>
      <!--胶囊=流程＋绩效四类＋申诉两类合计（与 PC 待办卡/角标同口径）；移动端无后台菜单，"全部"入口已废止-->
      <span v-if="headTotal > 0" class="m-sec-cnt">{{ headTotal > 99 ? '99+' : headTotal }}</span>
    </div>
    <div v-loading="loading || perfLoading || appealLoading" class="m-todo-card">
      <!--流程待办段：直连 api/flowtask/todo/query，前 5 条-->
      <template v-if="rows.length">
        <div v-for="r in rows" :key="'fl-' + r.ID" class="m-todo-row" @click="handle(r)">
          <div class="m-todo-main">
            <div class="m-todo-title">{{ r.INSTANCETITLE }}</div>
            <div class="m-todo-sub">
              {{ r.FLOWNAME }} · 当前节点 {{ r.NODENAME }}
              <template v-if="slaText(r)"> · <span class="m-sla" :class="{ 'is-due': r.WARNLEVEL === 'DUE' }">{{ slaText(r) }}</span></template>
            </div>
          </div>
          <span class="m-row-meta">{{ fmtDateTime(r.CTIME) }}</span>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
      </template>

      <!--绩效待办段：E1 独立加载/静默失败；紫色“绩效”标签区分来源，点击直开对应办结窗-->
      <template v-if="hasPerfTodo">
        <div v-for="item in perfTodo.confirmItems" :key="'cf-' + item.sheetId + item.todoType"
          class="m-todo-row" @click="perfDialogs.openScheme(item)">
          <div class="m-todo-main">
            <!-- self 本人确认对象恒为自己，维持方案名首标题；mgr 上级复核下属多且不同，被复核人当主角 -->
            <div class="m-todo-title">
              <el-tag size="small" effect="plain" class="m-perf-tag">绩效</el-tag>
              <template v-if="item.todoType === 'mgr'">{{ item.objName || item.objKey }} · 待我复核</template>
              <template v-else>{{ item.projectName || item.cycleName || '绩效周期' }} · 待我确认</template>
            </div>
            <!-- mgr 副行恒显方案/周期（软删也有周期）；self 维持仅方案存在时显周期·本人 -->
            <div v-if="item.todoType === 'mgr' || item.projectName" class="m-todo-sub">
              <template v-if="item.todoType === 'mgr'">{{ schemeCycle(item) }}待目标确认</template>
              <template v-else>{{ item.cycleName }} · {{ item.objName || item.objKey }}</template>
            </div>
          </div>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
        <div v-for="item in perfTodo.etaskItems" :key="'et-' + item.etaskId"
          class="m-todo-row" @click="perfDialogs.openEtask(item)">
          <div class="m-todo-main">
            <!-- 上级一票多人：被评人当主角；副行带评价组/单元，区分同一人的多张票 -->
            <div class="m-todo-title">
              <el-tag size="small" effect="plain" class="m-perf-tag">绩效</el-tag>
              {{ item.objName || '被评人' }} · 待评价
            </div>
            <div class="m-todo-sub">
              {{ schemeCycle(item) }}{{ item.groupName || item.unitName || '评价任务' }}
            </div>
          </div>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
        <!--P6-9 待点评面谈段：与 PC 同尺限显 5 条，点击直开移动端办结窗-->
        <div v-for="item in visibleInterviewItems" :key="'iv-' + item.interviewId"
          class="m-todo-row" @click="perfDialogs.openInterview(item.interviewId)">
          <div class="m-todo-main">
            <!-- 点评人对多名下属：被点评人当主角，方案/周期降副行 -->
            <div class="m-todo-title">
              <el-tag size="small" effect="plain" class="m-perf-tag">绩效</el-tag>
              {{ item.objName || item.objKey }} · 待点评面谈
            </div>
            <div class="m-todo-sub">
              {{ schemeCycle(item) }}待提交点评
            </div>
          </div>
          <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
        </div>
        <div v-if="hiddenInterviewCount > 0" class="m-todo-more">
          还有 {{ hiddenInterviewCount }} 条待点评面谈，请进「点评面谈」菜单处理
        </div>
      </template>

      <!--申诉待办段：与 PC 同源，前 5 条直达分派/办案窗；手机上同样可直接办理-->
      <div v-for="item in appealReceiptItems" :key="'ar-' + item.appealId"
        class="m-todo-row" @click="openAppealReceiptTodo(item)">
        <div class="m-todo-main">
          <div class="m-todo-title">
            <el-tag size="small" effect="plain" class="m-appeal-tag">申诉</el-tag>
            {{ item.objname || '被考核人' }} · 待受理
          </div>
          <div class="m-todo-sub">
            {{ schemeCycle(item) }}{{ item.stayText || '待分派处理人' }}
          </div>
        </div>
        <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
      </div>
      <div v-if="hiddenReceiptCount > 0" class="m-todo-more">
        还有 {{ hiddenReceiptCount }} 条待受理申诉，请进「申诉受理」菜单处理
      </div>
      <div v-for="item in appealTaskItems" :key="'at-' + item.appealId"
        class="m-todo-row" @click="perfDialogs.openAppealTask(item)">
        <div class="m-todo-main">
          <div class="m-todo-title">
            <el-tag size="small" effect="plain" class="m-appeal-tag">申诉</el-tag>
            {{ item.objname || '被考核人' }} · {{ item.astateName || '待处理' }}
          </div>
          <div class="m-todo-sub">
            {{ schemeCycle(item) }}{{ item.draftPresent ? '有未办结草稿' : (item.stayText || '待处理') }}
          </div>
        </div>
        <span class="m-chev"><el-icon class="hi"><ArrowRight /></el-icon></span>
      </div>
      <div v-if="hiddenTaskCount > 0" class="m-todo-more">
        还有 {{ hiddenTaskCount }} 条待处理申诉，请进「申诉处理」菜单处理
      </div>

      <!--统一空态：流程、绩效与申诉全都没有时才出现-->
      <div v-if="showEmpty" class="m-todo-empty">暂无待办，喝杯茶</div>
    </div>
  </div>
</template>
<script setup lang="ts">
/**
 * 移动员工视图“我的待办”（流程前 5 条 + 绩效待办 E1 聚合 + 申诉待办前 5 条/类）。
 * 流程行点击走全局办理弹窗（本人待办恒有权）；绩效/申诉行点击走 usePerfDialogs 直达办结窗
 * （目标确认知情卡/环评评分窗/共评共填窗/点评面谈窗/申诉分派或办案窗，分流规则与 PC 完全同尺）。
 * P6-9 收口：移动端无后台菜单，废止“全部”二级弹窗，本卡即终态（点评面谈超 5 条引导走 PC 菜单）。
 * SLA 临期/超期红字沿用 F1F7 口径；办完 savedTick/changedTick 广播即时重查。
 */
import { computed, onMounted, ref, watch } from 'vue';
import { List, ArrowRight } from '@element-plus/icons-vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { usePerfDialogs } from '../../pc/perf/usePerfDialogs';
import { usePortalAppealTodos } from '../../pc/usePortalAppealTodos';
import portalPerfService from '../../service/portalPerfService';
import type { PortalPerfTodo } from '../../types/portal';

defineOptions({ name: 'MMeTodo' });
interface TodoRow {
  ID: string;
  INSTANCETITLE?: string;
  FLOWNAME?: string;
  NODENAME?: string;
  CTIME?: string;
  WARNLEVEL?: string;
  REMAINTEXT?: string;
}
const perfDialogs = usePerfDialogs();
const taskRunStore = useTaskRunStore();
const {
  receiptItems: appealReceiptItems,
  taskItems: appealTaskItems,
  loading: appealLoading,
  total: appealTotal,
  canAssignReceipt,
  hasTodo: hasAppealTodo,
  hiddenReceiptCount,
  hiddenTaskCount,
  start: startAppealTodos,
  reload: loadAppealTodos,
} = usePortalAppealTodos();
const rows = ref<TodoRow[]>([]);
/**流程待办总数（列表只取前 5 条，胶囊计数取 totalSize 与 PC 同尺）*/
const flowTotal = ref(0);
const loading = ref(false);

/** yyyyMMddHHmmss → MM-dd HH:mm */
const fmtDateTime = (s?: string) =>
  s && s.length >= 12 ? `${s.slice(4, 6)}-${s.slice(6, 8)} ${s.slice(8, 10)}:${s.slice(10, 12)}` : '';
/** SLA 展示：临期/超期 + 剩余/超出时长（F1F7 富化字段，无预警为空） */
const slaText = (r: TodoRow): string =>
  r.WARNLEVEL === 'DUE' ? `超期 ${r.REMAINTEXT || ''}`.trim()
    : r.WARNLEVEL === 'WARN' ? `临期 ${r.REMAINTEXT || ''}`.trim() : '';
/**
 * 人名主角排版下的方案/周期副行前缀：有方案名给「方案 · 周期 · 」，
 * 项目软删无方案名时只给「周期 · 」，保证副行至少有周期上下文。与 PC 待办卡同尺。
 */
const schemeCycle = (item: { projectName?: string | null; cycleName?: string | null }): string =>
  item.projectName
    ? `${item.projectName} · ${item.cycleName || '绩效周期'} · `
    : `${item.cycleName || '绩效周期'} · `;

const load = async () => {
  loading.value = true;
  try {
    const res = await farm2Request.search('api/flowtask/todo/query', { page: 1, pageSize: 5, rules: [] });
    rows.value = (res.data ?? []) as TodoRow[];
    flowTotal.value = res.totalSize ?? 0;
  } catch {
    rows.value = [];
    flowTotal.value = 0;
  } finally {
    loading.value = false;
  }
};
/** 行点击：全局办理弹窗原地办理 */
const handle = (r: TodoRow) => taskRunStore.open(r.ID);
/**有分派权直达分派；只有受理查看权时开只读跟踪，避免调无权接口*/
const openAppealReceiptTodo = (item: Parameters<typeof perfDialogs.openAppealReceipt>[0]) =>
  perfDialogs.openAppealReceipt(item, canAssignReceipt.value ? 'assign' : 'track');

/*---------------- 绩效待办分区（E1，独立加载/静默失败） ----------------*/

const emptyPerfTodo = (): PortalPerfTodo => ({
  selfConfirmCount: 0,
  mgrConfirmCount: 0,
  etaskCount: 0,
  interviewCount: 0,
  confirmItems: [],
  etaskItems: [],
  interviewItems: [],
});
const perfTodo = ref<PortalPerfTodo>(emptyPerfTodo());
const perfLoading = ref(false);
/** 点评面谈段卡内最多展示条数（与 PC 待办卡同尺；角标/计数仍是全量） */
const INTERVIEW_DISPLAY_LIMIT = 5;
const visibleInterviewItems = computed(() =>
  perfTodo.value.interviewItems.slice(0, INTERVIEW_DISPLAY_LIMIT));
const hiddenInterviewCount = computed(() =>
  Math.max(0, perfTodo.value.interviewItems.length - INTERVIEW_DISPLAY_LIMIT));
const hasPerfTodo = computed(() =>
  perfTodo.value.confirmItems.length > 0
  || perfTodo.value.etaskItems.length > 0
  || perfTodo.value.interviewItems.length > 0);
const perfTotal = computed(() =>
  perfTodo.value.selfConfirmCount + perfTodo.value.mgrConfirmCount
  + perfTodo.value.etaskCount + perfTodo.value.interviewCount);
/** 卡头胶囊：流程＋绩效＋申诉合计（与 PC 待办卡、顶栏角标同口径）*/
const headTotal = computed(() => flowTotal.value + perfTotal.value + appealTotal.value);
/** 整卡空态：三类来源都加载结束且无数据 */
const showEmpty = computed(() =>
  !loading.value && !perfLoading.value && !appealLoading.value
  && rows.value.length === 0 && !hasPerfTodo.value && !hasAppealTodo.value);

const loadPerf = () => {
  perfLoading.value = true;
  portalPerfService
    .perfTodos()
    .then((dto) => {
      perfTodo.value = dto ?? emptyPerfTodo();
    })
    .catch(() => {
      //故障隔离：绩效段失败只显空，不拖垮流程段
      perfTodo.value = emptyPerfTodo();
    })
    .finally(() => {
      perfLoading.value = false;
    });
};

onMounted(() => {
  load();
  loadPerf();
  startAppealTodos();
});
//流程办理完成（全局 savedTick 广播）：即时重查，已办行消失
watch(() => taskRunStore.savedTick, load);
//绩效弹窗办结后重查 E1，计数与条目即时刷新
watch(() => perfDialogs.state.changedTick, (n, old) => {
  if (n !== old) {
    loadPerf();
    loadAppealTodos();
  }
});

defineExpose({
  reload: () => {
    load();
    loadPerf();
    loadAppealTodos();
  },
});
</script>
<style scoped>
/*申诉蓝灰标签：与 PC 待办卡及右上角申诉入口保持同一识别色*/
.m-appeal-tag{flex:none;margin-right:5px;background:#eef1f6;border-color:#eef1f6;color:#5b6b8c}
</style>
