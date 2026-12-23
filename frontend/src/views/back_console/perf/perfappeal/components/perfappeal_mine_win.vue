<template>
  <!--我的申诉（点码 128；二态过滤开关范式 flowinstance_page；空态纯文本）
      双模式：全量模式（顶部入口，只查看）/项目模式（我的绩效行内入口，按周期过滤，可创建）-->
  <Farm_section_dialog v-model="visible" :title="winTitle" width="880px" :show-save="false">
    <template #footer>
      <!--创建申诉与关闭相邻：项目模式才出现（创建需考核表上下文），主按钮居右同取消/保存惯例-->
      <el-button @click="visible = false">关 闭</el-button>
      <el-button v-if="contextRow" type="primary" plain @click="openCreate">创建申诉</el-button>
    </template>
    <div class="am-toolbar">
      <el-button v-if="contextRow" link type="primary" size="small" @click="switchToAll">
        查看全部申诉
      </el-button>
      <el-switch v-model="scopeOpen" :active-text="`进行中（${openTotal}）`"
        :inactive-text="`已结束（${closedTotal}）`" @change="onScopeToggle" />
    </div>
    <div v-if="contextRow" class="am-context-tip">
      当前考核：{{ contextRow.CYCLENAME ?? contextRow.CYCLEID }}
      <span v-if="contextRow.OBJNAME" class="am-context-person">（{{ contextRow.OBJNAME }}）</span>
    </div>
    <div class="farm2-data-table">
      <el-table v-loading="loading" :data="pagedRows" :stripe="true" class="am-table">
        <el-table-column label="考核周期" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.cycleName ?? row.cycleId }}</template>
        </el-table-column>
        <el-table-column label="状态" width="120" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="light" :type="astateTagType(row)">{{ row.astateName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="提交时间" width="170" align="center">
          <template #default="{ row }">{{ fmtAppealTime(row.ctime) }}</template>
        </el-table-column>
        <el-table-column label="排队" width="90" align="center">
          <template #default="{ row }">
            <span v-if="row.queuePosition != null" class="am-queue">第 {{ row.queuePosition }} 位</span>
            <span v-else class="am-none">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看</el-button>
            <!--撤回仅待受理(1)本人单显示；代登记单后端同样硬拒，前端不给出入口-->
            <el-popconfirm v-if="canWithdraw(row)" title="确认撤回该申诉？撤回后可重新提交。"
              @confirm="onWithdraw(row)">
              <template #reference>
                <el-button link type="danger">撤回</el-button>
              </template>
            </el-popconfirm>
          </template>
        </el-table-column>
        <template #empty>
          <span class="el-table__empty-text">{{ emptyText }}</span>
        </template>
      </el-table>
    </div>
    <div class="am-pager">
      <el-pagination background layout="prev, pager, next" :total="filteredRows.length"
        :page-size="pageSize" :current-page="page" @current-change="onPageChange" />
    </div>
    <!--申诉详情二级窗-->
    <Perfappeal_detail_win ref="detailRef" @changed="onInnerChanged" />
    <!--发起申诉窗（仅项目模式可打开，考核表上下文由 contextRow 提供）-->
    <Perfappeal_create_win ref="createRef" @changed="onInnerChanged" />
  </Farm_section_dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import Farm_section_dialog from '@/components/frame/farm_section_dialog.vue';
import notice from '@/components/msg/FarmNotice';
import type { ConfirmRow } from '../../perfconfirm/utils/perfconfirm';
import {
  appealApi, astateTagType, fmtAppealTime, OPEN_ASTATES, type MineAppealView,
} from '../utils/perfappeal';
import Perfappeal_detail_win from './perfappeal_detail_win.vue';
import Perfappeal_create_win from './perfappeal_create_win.vue';

const PAGE_SIZE = 10;
/** P6-4 门户挂载：内部创建/详情改动后向宿主冒泡 changed，门户据此重查 E2 申诉角标；
 *  closed 用于自管 visible 关闭后回写门户 singleton，防"关后打不开"（后台页不监听则为空操作） */
const emit = defineEmits<{ (e: 'changed'): void; (e: 'closed'): void }>();

/** 二级窗改动：先刷本窗列表，再通知宿主（095 页未监听该事件，行为不变） */
function onInnerChanged(): void {
  loadList();
  emit('changed');
}

const visible = ref(false);
//自管弹窗关闭（X/ESC/遮罩/关闭按钮任一通道）即通知宿主复位状态
watch(visible, (v) => { if (!v) emit('closed'); });
const loading = ref(false);
/** true=进行中（1/2/3，默认）；false=已结束（4/5） */
const scopeOpen = ref(true);
const allRows = ref<MineAppealView[]>([]);
const page = ref(1);
const pageSize = ref(PAGE_SIZE);
/** 项目模式上下文行；null=全量模式（顶部入口，无创建按钮） */
const contextRow = ref<ConfirmRow | null>(null);
const detailRef = ref<InstanceType<typeof Perfappeal_detail_win>>();
const createRef = ref<InstanceType<typeof Perfappeal_create_win>>();

const winTitle = computed(() =>
  contextRow.value?.CYCLENAME ? `我的申诉 · ${contextRow.value.CYCLENAME}` : '我的申诉');
const openTotal = computed(() => allRows.value.filter((r) => OPEN_ASTATES.includes(r.astate)).length);
const closedTotal = computed(() => allRows.value.length - openTotal.value);
const filteredRows = computed(() =>
  allRows.value.filter((r) => OPEN_ASTATES.includes(r.astate) === scopeOpen.value));
const pagedRows = computed(() =>
  filteredRows.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value));
const emptyText = computed(() => {
  if (contextRow.value) {
    return scopeOpen.value ? '本周期暂无进行中的申诉，可点击右下角「创建申诉」' : '本周期暂无已结束的申诉记录';
  }
  return scopeOpen.value ? '暂无进行中的申诉记录' : '暂无已结束的申诉记录';
});

/** 全量模式：我的绩效页顶部入口，跨周期全部，只查看 */
function openWin(): void {
  contextRow.value = null;
  visible.value = true;
  scopeOpen.value = true;
  page.value = 1;
  loadList();
}

/** 项目模式：我的绩效行内入口，先展示该周期已有申诉再决定是否创建（防重复提单） */
function openWinForCycle(row: ConfirmRow): void {
  contextRow.value = row;
  visible.value = true;
  scopeOpen.value = true;
  page.value = 1;
  loadList();
}

/** 项目模式内切全量：清上下文后重新拉取，创建按钮随之消失 */
function switchToAll(): void {
  contextRow.value = null;
  page.value = 1;
  loadList();
}

function loadList(): void {
  loading.value = true;
  const cycleId = contextRow.value?.CYCLEID;
  appealApi
    .mineList(cycleId)
    .then((list) => {
      //后端按 CTIME 倒序，前端不再重排，稳定同秒顺序
      allRows.value = list;
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      loading.value = false;
    });
}

function onScopeToggle(): void {
  page.value = 1;
}

function onPageChange(p: number): void {
  page.value = p;
}

/** 撤回仅对待受理（1 态）单开放；SOURCE=2 代登记单由后端硬拒，前端同步藏入口 */
function canWithdraw(row: MineAppealView): boolean {
  return row.astate === '1' && row.source === '1';
}

async function onWithdraw(row: MineAppealView): Promise<void> {
  try {
    await appealApi.withdraw(row.appealId);
    notice.bySuccess('申诉已撤回');
    loadList();
    emit('changed');
  } catch (e) {
    notice.byError((e as Error).message);
  }
}

function openDetail(row: MineAppealView): void {
  detailRef.value?.openWin(row.appealId);
}

function openCreate(): void {
  if (contextRow.value) {
    createRef.value?.openWin(contextRow.value);
  }
}

/** P6-4 门户 keep-alive 停用时主动关窗，防 teleport 弹窗游离 */
function closeWin() {
  visible.value = false;
}
defineExpose({ openWin, openWinForCycle, closeWin });
</script>

<style scoped>
.am-toolbar {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
  font-size: 13px;
}
.am-context-tip {
  margin-bottom: 10px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.am-context-person {
  color: var(--el-text-color-secondary);
}
.am-table {
  width: 100%;
}
.am-queue {
  color: var(--el-color-warning);
  font-weight: 600;
}
.am-none {
  color: var(--el-text-color-placeholder);
}
.am-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
