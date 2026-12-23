<template>
  <Portal_card icon="List">
    <template #head>
      我的待办
      <!--胶囊合计流程＋绩效四类＋申诉两类来源，与导航角标和 hero 待办砖同源-->
      <span v-if="headTotal > 0" class="todo-head-cnt">{{ headTotal > 99 ? '99+' : headTotal }}</span>
    </template>
    <!--P6-9 来源入口矩阵：每个入口=后台原始菜单+该来源待办数，按点码显隐、0 数灰色常显；
        各入口 .stop 独立点击，不触发外层 moreClick。流程橙/绩效紫/申诉蓝灰-->
    <template #more>
      <span class="src-entry" @click.stop="goFlowTask">
        待办中心<i class="src-cnt src-cnt-flow" :class="{ zero: total === 0 }">{{ total }}</i>
      </span>
      <span v-if="hasPerm('perfSheet.confirmMine')" class="src-entry" @click.stop="goPerf">
        我的绩效<i class="src-cnt src-cnt-perf" :class="{ zero: confirmTotal === 0 }">{{ confirmTotal }}</i>
      </span>
      <span v-if="hasPerm('perfEtask.mine')" class="src-entry" @click.stop="goEtask">
        我的评价<i class="src-cnt src-cnt-perf" :class="{ zero: perfTodo.etaskCount === 0 }">{{ perfTodo.etaskCount }}</i>
      </span>
      <span v-if="hasInterviewPerm" class="src-entry" @click.stop="goInterview">
        点评面谈<i class="src-cnt src-cnt-perf" :class="{ zero: perfTodo.interviewCount === 0 }">{{ perfTodo.interviewCount }}</i>
      </span>
      <span v-if="hasPerm('perfAppeal.receive')" class="src-entry" @click.stop="goAppealReceipt">
        申诉受理<i class="src-cnt src-cnt-appeal" :class="{ zero: appealReceipt === 0 }">{{ appealReceipt }}</i>
      </span>
      <span v-if="hasPerm('perfAppeal.handle')" class="src-entry" @click.stop="goAppealTask">
        申诉处理<i class="src-cnt src-cnt-appeal" :class="{ zero: appealTask === 0 }">{{ appealTask }}</i>
      </span>
    </template>

    <!--流程待办段：本段为空时静默不占位（只要绩效有待办即不算空卡），全空统一走卡片底部空态-->
    <div v-loading="loading">
      <div v-for="t in todos" :key="t.ID" class="todo clickable" @click="openTask(t.ID)">
        <span class="sq t-brand" style="width:40px;height:40px"><el-icon class="hi" style="width:19px;height:19px"><Document /></el-icon></span>
        <div class="todo-main">
          <div class="todo-title">{{ t.INSTANCETITLE || '待办任务' }}</div>
          <div class="todo-sub">{{ t.NODETITLE || '流程待办' }} · 到达 {{ fmtTime(t.CTIME) }}</div>
        </div>
        <a class="link-act" @click.stop="openTask(t.ID)">办理</a>
      </div>
    </div>

    <!--绩效待办段：独立调 E1、失败静默显空，不影响流程段。
        不做虚线/小标题分隔，绩效条目统一挂"绩效"小标签＋紫色图标区分来源-->
    <div v-loading="perfLoading">
      <template v-if="hasPerfTodo">
        <div v-for="item in perfTodo.confirmItems" :key="'cf-' + item.sheetId + item.todoType"
          class="todo clickable" @click="perfDialogs.openScheme(item)">
          <span class="sq t-purple" style="width:40px;height:40px">
            <el-icon class="hi" style="width:19px;height:19px"><EditPen /></el-icon>
          </span>
          <div class="todo-main">
            <div class="todo-title">
              <el-tag size="small" effect="plain" class="perf-tag">绩效</el-tag>
              <!-- self 本人确认：对象恒为自己，维持方案名首标题；mgr 上级复核：被复核人多且不同，人名当主角 -->
              <template v-if="item.todoType === 'mgr'">
                {{ item.objName || item.objKey }} · 待我复核
              </template>
              <template v-else>
                {{ item.projectName || item.cycleName || '绩效周期' }} · 待我确认
              </template>
            </div>
            <div class="todo-sub">
              <template v-if="item.todoType === 'mgr'">{{ schemeCycle(item) }}待目标确认</template>
              <template v-else>
                <span v-if="item.projectName">{{ item.cycleName }} · </span>{{ item.objName || item.objKey }} · 待目标确认
              </template>
            </div>
          </div>
          <a class="link-act" @click.stop="perfDialogs.openScheme(item)">办理</a>
        </div>
        <div v-for="item in perfTodo.etaskItems" :key="'et-' + item.etaskId"
          class="todo clickable" @click="perfDialogs.openEtask(item)">
          <span class="sq t-purple" style="width:40px;height:40px">
            <el-icon class="hi" style="width:19px;height:19px"><Star /></el-icon>
          </span>
          <div class="todo-main">
            <div class="todo-title">
              <el-tag size="small" effect="plain" class="perf-tag">绩效</el-tag>
              <!-- 上级一票多人：被评人当主角，同名方案降副行；同人多票靠副行评价组/单元区分 -->
              {{ item.objName || '被评人' }} · 待评价
            </div>
            <div class="todo-sub">
              {{ schemeCycle(item) }}{{ item.groupName || item.unitName || '评价任务' }}
            </div>
          </div>
          <a class="link-act" @click.stop="perfDialogs.openEtask(item)">评分</a>
        </div>
        <!--P6-9 待点评面谈段：我作为点评人未提交完成；卡内最多 5 条，多出的进菜单处理，角标仍是全量-->
        <div v-for="item in visibleInterviewItems" :key="'iv-' + item.interviewId"
          class="todo clickable" @click="perfDialogs.openInterview(item.interviewId)">
          <span class="sq t-purple" style="width:40px;height:40px">
            <el-icon class="hi" style="width:19px;height:19px"><ChatDotRound /></el-icon>
          </span>
          <div class="todo-main">
            <div class="todo-title">
              <el-tag size="small" effect="plain" class="perf-tag">绩效</el-tag>
              <!-- 点评人对多名下属：被点评人当主角，方案/周期降副行 -->
              {{ item.objName || item.objKey }} · 待点评面谈
            </div>
            <div class="todo-sub">
              {{ schemeCycle(item) }}待提交点评
            </div>
          </div>
          <a class="link-act" @click.stop="perfDialogs.openInterview(item.interviewId)">办理</a>
        </div>
        <div v-if="hiddenInterviewCount > 0" class="todo-more-hint">
          还有 {{ hiddenInterviewCount }} 条待点评面谈，请进「点评面谈」菜单处理
        </div>
      </template>
    </div>

    <!--申诉待办段：受理为持权共享队列，处理为当前处理人任务；每类前 5 条，角标计全量-->
    <div v-loading="appealLoading">
      <div v-for="item in appealReceiptItems" :key="'ar-' + item.appealId"
        class="todo clickable appeal-todo appeal-receipt-todo" @click="openAppealReceiptTodo(item)">
        <span class="sq t-appeal" style="width:40px;height:40px">
          <el-icon class="hi" style="width:19px;height:19px"><Service /></el-icon>
        </span>
        <div class="todo-main">
          <div class="todo-title">
            <el-tag size="small" effect="plain" class="appeal-tag">申诉</el-tag>
            <!-- 多条申诉靠申诉人区分，人名当主角；方案/周期降副行 -->
            {{ item.objname || '被考核人' }} · 待受理
          </div>
          <div class="todo-sub">
            {{ schemeCycle(item) }}{{ item.stayText || '待分派处理人' }}
          </div>
        </div>
        <a class="link-act" @click.stop="openAppealReceiptTodo(item)">
          {{ canAssignReceipt ? '分派' : '查看' }}
        </a>
      </div>
      <div v-if="hiddenReceiptCount > 0" class="todo-more-hint">
        还有 {{ hiddenReceiptCount }} 条待受理申诉，请进「申诉受理」菜单处理
      </div>
      <div v-for="item in appealTaskItems" :key="'at-' + item.appealId"
        class="todo clickable appeal-todo appeal-task-todo" @click="perfDialogs.openAppealTask(item)">
        <span class="sq t-appeal" style="width:40px;height:40px">
          <el-icon class="hi" style="width:19px;height:19px"><EditPen /></el-icon>
        </span>
        <div class="todo-main">
          <div class="todo-title">
            <el-tag size="small" effect="plain" class="appeal-tag">申诉</el-tag>
            {{ item.objname || '被考核人' }} · {{ item.astateName || '待处理' }}
          </div>
          <div class="todo-sub">
            {{ schemeCycle(item) }}{{ item.draftPresent ? '有未办结草稿' : (item.stayText || '待处理') }}
          </div>
        </div>
        <a class="link-act" @click.stop="perfDialogs.openAppealTask(item)">办理</a>
      </div>
      <div v-if="hiddenTaskCount > 0" class="todo-more-hint">
        还有 {{ hiddenTaskCount }} 条待处理申诉，请进「申诉处理」菜单处理
      </div>
    </div>

    <!--统一空态：流程、绩效与申诉全都没有时才出现-->
    <div v-if="showEmpty" class="empty-mini">暂无待办，喝杯茶</div>
  </Portal_card>
</template>
<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import { useTaskRunStore } from '@/store/useTaskRunStore';
import { usePermission } from '@/hook/usePermission';
import Portal_card from '../../components/portal_card.vue';
import { usePerfDialogs } from '../perf/usePerfDialogs';
import { usePortalAppealTodos } from '../usePortalAppealTodos';
import portalPerfService from '../../service/portalPerfService';
import type { PortalPerfTodo } from '../../types/portal';

defineOptions({ name: 'MeTodoCard' });
interface TodoRow { ID: string; INSTANCETITLE?: string; NODETITLE?: string; CTIME?: string }
const router = useRouter();
const taskRunStore = useTaskRunStore();
const { hasPerm } = usePermission();
const perfDialogs = usePerfDialogs();
/**P6-9：来源入口直跳后台原始菜单（二级待办弹窗已废止，"待办中心"专指后台流程待办菜单）*/
const goFlowTask = () => router.push('/system/flowcenter/flowtask');
const goEtask = () => router.push('/system/perfetask');
const goPerf = () => router.push('/system/perfconfirm');
const goInterview = () => router.push('/system/perfinterview');
const goAppealReceipt = () => router.push('/system/perfappealreceipt');
const goAppealTask = () => router.push('/system/perfappealtask');
/**有分派权直达分派；只有受理查看权时开只读跟踪，避免调无权接口*/
const openAppealReceiptTodo = (item: Parameters<typeof perfDialogs.openAppealReceipt>[0]) =>
  perfDialogs.openAppealReceipt(item, canAssignReceipt.value ? 'assign' : 'track');
/**点评面谈菜单参与/管理任一点码持有即可见入口*/
const hasInterviewPerm = computed(() =>
  hasPerm('perfInterview.mine') || hasPerm('perfInterview.manage'));
/**"我的绩效"来源数=待我确认+待我复核*/
const confirmTotal = computed(() =>
  perfTodo.value.selfConfirmCount + perfTodo.value.mgrConfirmCount);
/**申诉两来源与角标共享状态：每类前 5 条明细＋全量计数，无权限不请求、失败静默归 0*/
const {
  receiptItems: appealReceiptItems,
  taskItems: appealTaskItems,
  receiptCount: appealReceipt,
  taskCount: appealTask,
  loading: appealLoading,
  total: appealTotal,
  canAssignReceipt,
  hasTodo: hasAppealTodo,
  hiddenReceiptCount,
  hiddenTaskCount,
  start: startAppealTodos,
  reload: loadAppealTodos,
} = usePortalAppealTodos();
const todos = ref<TodoRow[]>([]);
const total = ref(0);
const loading = ref(false);

/** yyyyMMddHHmmss → MM-dd HH:mm */
const fmtTime = (s?: string): string => {
  if (!s || s.length < 12) return '';
  return `${s.slice(4, 6)}-${s.slice(6, 8)} ${s.slice(8, 10)}:${s.slice(10, 12)}`;
};
const openTask = (id: string) => taskRunStore.open(id);

const loadTodos = () => {
  farm2Request
    .search('api/flowtask/todo/query', { page: 1, pageSize: 5 }, loading)
    .then((res) => {
      todos.value = (res.data ?? []) as TodoRow[];
      //totalSize 为全部流程待办数（列表只取前 5 条）
      total.value = res.totalSize ?? 0;
    })
    .catch(() => { todos.value = []; total.value = 0; });
};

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
/** 点评面谈段卡内最多展示条数（与流程待办前 5 条惯例同尺；角标/计数仍是全量） */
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
/** 卡头胶囊：流程＋绩效＋申诉合计（与顶栏角标、hero 待办砖同源） */
const headTotal = computed(() => total.value + perfTotal.value + appealTotal.value);
/** 整卡空态：三类来源加载结束且都无数据 */
const showEmpty = computed(() =>
  !loading.value && !perfLoading.value && !appealLoading.value
  && todos.value.length === 0 && !hasPerfTodo.value && !hasAppealTodo.value);
/**
 * 人名主角排版下的方案/周期副行前缀：有方案名给「方案 · 周期 · 」，
 * 项目软删无方案名时只给「周期 · 」，保证副行至少有周期上下文，不出现空白。
 * 五类条目（绩效三类＋申诉两类）均带 projectName/cycleName，结构化类型即可复用。
 */
const schemeCycle = (item: { projectName?: string | null; cycleName?: string | null }): string =>
  item.projectName
    ? `${item.projectName} · ${item.cycleName || '绩效周期'} · `
    : `${item.cycleName || '绩效周期'} · `;

const loadPerfTodos = () => {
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
  loadTodos();
  loadPerfTodos();
  startAppealTodos();
});
//办理完成广播后重查：保证办理后列表即时收敛
watch(() => taskRunStore.savedTick, loadTodos);
//绩效弹窗办结后重查 E1，计数与条目即时刷新
watch(() => perfDialogs.state.changedTick, (n, old) => {
  if (n !== old) {
    loadPerfTodos();
    loadAppealTodos();
  }
});

/**门户刷新按钮组触发：宿主在汇总重取后显式调用（卡片数据独立加载，不随 summary 自动更新） */
defineExpose({
  reload: () => {
    loadTodos();
    loadPerfTodos();
    loadAppealTodos();
  },
});
</script>
<style scoped>
/* 栏目头红色数量胶囊：自包含样式（不依赖全局 .pill，避免同级优先级被加载顺序盖掉）；
   不设最小宽，宽度随位数自适应，个位数不显胖 */
.todo-head-cnt{height:20px;padding:0 7px;border-radius:999px;background:var(--el-color-danger);
  color:#fff;font-size:12px;font-weight:700;line-height:20px;white-space:nowrap}
/*绩效"绩效"小标签：绩效紫，与流程蓝图标共同承担来源区分（父级 .todo-title 自带 flex gap）*/
.perf-tag{flex:none;background:var(--perf-bg);border-color:var(--perf-bg);color:var(--perf-600)}
/*点评面谈段超限提示：浅色小字，不与待办行抢视觉*/
.todo-more-hint{padding:6px 4px 2px;color:var(--el-text-color-secondary);font-size:12px;text-align:center}
/*申诉待办蓝灰：与右上角申诉入口同色，不与流程橙/绩效紫混淆*/
.appeal-tag{flex:none;background:#eef1f6;border-color:#eef1f6;color:#5b6b8c}
.t-appeal{background:#eef1f6;color:#5b6b8c}
/*P6-9 右上角来源入口矩阵：菜单名+数量小胶囊，默认单行排满；0 数灰色，常显兼快捷入口*/
.src-entry{display:inline-flex;align-items:center;gap:4px;font-size:12px;cursor:pointer;
  color:var(--el-text-color-regular);white-space:nowrap}
.src-entry:hover{color:var(--el-color-primary)}
.src-cnt{font-style:normal;font-weight:700;font-size:12px;line-height:18px;min-width:18px;padding:0 5px;
  border-radius:999px;text-align:center;font-variant-numeric:tabular-nums}
.src-cnt-flow{background:#fdf0e6;color:#e6823d}
.src-cnt-perf{background:var(--perf-bg);color:var(--perf-600)}
.src-cnt-appeal{background:#eef1f6;color:#5b6b8c}
.src-cnt.zero{background:var(--el-fill-color-light);color:var(--el-text-color-placeholder);font-weight:500}
/*覆盖 .more 默认样式：单行不换行右对齐（六入口常屏一行放得下）；窗口过窄才折行兜底*/
:deep(.card-head .more){flex-wrap:nowrap;justify-content:flex-end;gap:8px}
@media (max-width:1100px){
  :deep(.card-head .more){flex-wrap:wrap;row-gap:6px}
}
</style>
