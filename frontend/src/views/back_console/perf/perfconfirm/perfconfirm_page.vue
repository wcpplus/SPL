<template>
  <el-container>
    <el-header>
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-header>
          <Data_querys :key="'q-' + scopeNormal" :placeholder="KW_PLACEHOLDER" :isShowQueryPlus="false" />
          <!--R3a：我的申诉总入口（点码 128 按钮权限，无权限不渲染）-->
          <el-button v-if="hasPerm('perfAppeal.mine')" type="primary" plain
            class="appeal-entry" @click="openMineAppeals">
            我的申诉
          </el-button>
          <!--默认档含未结束与已发布，保证成绩发布后员工可直接查看；已停止单独归档-->
          <span class="state-switch">
            <el-switch v-model="scopeNormal" :active-text="`绩效记录（${normalTotal}）`"
              :inactive-text="`已停止（${stoppedTotal}）`" @change="onScopeToggle" />
          </span>
        </el-header>
        <el-main>
          <div class="farm2-data-table">
            <el-table v-loading="loadingFlag" :data="tableRows" :stripe="true" class="table">
              <el-table-column label="被考核人" min-width="160" fixed="left" show-overflow-tooltip>
                <template #default="{ row }">
                  <el-tag v-if="row.OBJKEY === loginname" size="small" type="primary" effect="light"
                    class="cf-person-tag cf-person-tag-leading">本人</el-tag>
                  <el-tag v-else-if="isSubordinate(row)" size="small" effect="light"
                    class="cf-person-tag cf-sub-tag cf-person-tag-leading">下属</el-tag>
                  <span>{{ row.OBJNAME ?? row.OBJKEY }}</span>
                  <el-tag v-if="row.SSTATE === '9' || (row.EXEMPTTYPE && row.EXEMPTTYPE !== '0')"
                    size="small" type="warning" effect="plain" class="cf-person-tag">特殊处理</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="考核周期" min-width="180" show-overflow-tooltip>
                <template #default="{ row }">{{ row.CYCLENAME ?? row.CYCLEID }}</template>
              </el-table-column>
              <el-table-column label="周期状态" width="120" align="center">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain" :type="CSTATE_DICT[row.CSTATE]?.type ?? 'info'">
                    {{ CSTATE_DICT[row.CSTATE]?.label ?? '—' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="总分" width="110" align="right">
                <template #default="{ row }">
                  <span v-if="canDisplayScore(row) && row.TOTALSCORE != null">
                    {{ Number(row.TOTALSCORE).toFixed(4) }}
                  </span>
                  <span v-else class="cf-none">—</span>
                </template>
              </el-table-column>
              <el-table-column label="最终等次" width="110" align="center">
                <template #default="{ row }">
                  <el-tag v-if="canDisplayScore(row) && row.GRADENAME" size="small" effect="plain">
                    {{ row.GRADENAME }}
                  </el-tag>
                  <span v-else class="cf-none">—</span>
                </template>
              </el-table-column>
              <el-table-column label="确认截止日" width="130" align="center">
                <template #default="{ row }">
                  <span v-if="!row.CONFIRMDEADLINE">不限期</span>
                  <span v-else :class="{ 'overdue-text': isOverdue(row) }">{{ formatD8(row.CONFIRMDEADLINE) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="本人确认" min-width="170">
                <template #default="{ row }">
                  <el-tag v-if="row.SELFCONFIRM === '1'" size="small" type="success" effect="light">
                    已确认<i class="sign-time">{{ formatD14(row.SELFCONFIRMTIME) }}</i>
                  </el-tag>
                  <el-tag v-else size="small" type="info" effect="plain">待确认</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="上级复核" min-width="170">
                <template #default="{ row }">
                  <el-tag v-if="isNoMgrMode(row)" size="small" type="info" effect="plain">无需复核</el-tag>
                  <el-tag v-else-if="row.MGRCONFIRM === '1' && row.MGRCONFIRMTIME" size="small" type="success" effect="light">
                    已复核<i class="sign-time">{{ formatD14(row.MGRCONFIRMTIME) }}</i>
                  </el-tag>
                  <el-tag v-else size="small" type="info" effect="plain">待复核</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="230" align="center" fixed="right">
                <template #default="{ row }">
                  <!--F4 拆分：目标确认知情卡与过程沟通独立窗口；过程沟通仅本人行入口（上级走 028 人员抽屉/评分窗）-->
                  <span class="cf-op-cell">
                    <el-button link type="primary" @click="openScheme(row)">{{ actionText(row) }}</el-button>
                    <!--R2c：仅本人行且周期进入公示中/已发布才可看结果，后端再做 OBJKEY+阶段双闸-->
                    <el-button v-if="canViewResult(row)" link type="primary" title="查看结果"
                      @click="openMineResult(row)">结果</el-button>
                    <!--R3a：仅公示中(6)+本人行+128 点码显申诉入口；资格三类禁提由后端硬拒，前端同步隐藏。
                        入口进项目模式申诉窗（先看已有申诉再创建）；括号内为未办结申诉数，0 不显示-->
                    <el-button v-if="canAppeal(row)" link type="primary" title="查看我的申诉并发起申诉"
                      @click="openAppealCreate(row)">
                      申诉<template v-if="openAppealCount(row) > 0">（{{ openAppealCount(row) }}）</template>
                    </el-button>
                    <el-button v-if="row.OBJKEY === loginname" link type="primary" title="过程沟通"
                      @click="openCheckin(row)">过程</el-button>
                  </span>
                </template>
              </el-table-column>
              <template #empty>
                <span class="el-table__empty-text">{{ emptyText }}</span>
              </template>
            </el-table>
          </div>
        </el-main>
        <el-footer>
          <Data_page :key="pageKey" :remoteData="dataResult" />
        </el-footer>
      </el-container>
    </el-main>
    <!--知情卡大窗（待办可签字、历史只读；写操作成功后刷新列表与计数）-->
    <Perfconfirm_scheme_win ref="schemeWinRef" v-model="schemeWinOpen" @changed="onChanged" />
    <!--F4 过程沟通独立窗（仅本人行入口；已结束周期只读）-->
    <Perfcheckin_win v-model="checkinWinOpen" :row="checkinRow" />
    <!--P5-R2c 本人考核结果窗（6/7 态+本人行入口）-->
    <Perfconfirm_mine_result_win ref="mineResultRef" />
    <!--P5-R3a 员工申诉：我的申诉窗（内含项目模式创建入口与详情窗，点码 128）-->
    <Perfappeal_mine_win ref="mineAppealRef" />
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue';
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataResult } from '@/types/commons/DataResult';
import { useUserInfoStore } from '@/store/useUserInfoStore';
import { usePermission } from '@/hook/usePermission';
import {
  CSTATE_DICT, CONFIRM_API, formatD8, formatD14,
  type ConfirmRow, type ConfirmTodoBody, type ConfirmTodoType,
} from './utils/perfconfirm';
import Perfconfirm_scheme_win from './components/perfconfirm_scheme_win.vue';
import Perfcheckin_win from './components/perfcheckin_win.vue';
import Perfconfirm_mine_result_win from './components/perfconfirm_mine_result_win.vue';
import Perfappeal_mine_win from '../perfappeal/components/perfappeal_mine_win.vue';

const eventBus = provideEventBus();
const userStore = useUserInfoStore();
const { hasPerm } = usePermission();

const KW_PLACEHOLDER = '被考核人 / 周期名';

const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const loadingFlag = ref(false);
/** 二态：true=绩效记录（CSTATE∈1~7，默认，含未结束与已发布）；false=已停止（CSTATE=8，过程数据只读） */
const scopeNormal = ref(true);
const keyword = ref('');
const page = ref(1);
const pagesize = ref(dataResult.pageSize);
const pageKey = ref(0);
const normalTotal = ref(0);
const stoppedTotal = ref(0);

const mineResultRef = ref<InstanceType<typeof Perfconfirm_mine_result_win>>();

const schemeWinOpen = ref(false);
const schemeWinRef = ref<InstanceType<typeof Perfconfirm_scheme_win>>();
/** F4 过程沟通独立窗 */
const checkinWinOpen = ref(false);
const checkinRow = ref<ConfirmRow | null>(null);
const openCheckin = (row: ConfirmRow): void => {
  checkinRow.value = row;
  checkinWinOpen.value = true;
};

const tableRows = computed<ConfirmRow[]>(() => (dataResult.data ?? []) as ConfirmRow[]);
const loginname = computed(() => userStore.user?.loginname ?? '');

const emptyText = computed(() => {
  if (keyword.value) {
    return `未找到匹配「${keyword.value}」的考核记录`;
  }
  return scopeNormal.value ? '暂无绩效记录' : '暂无已停止的考核周期';
});

/** 待办类型前端派生：被考核人=本人确认，直属上级=上级复核（D-68，服务端不分视图） */
const todoType = (row: ConfirmRow): ConfirmTodoType => (row.OBJKEY === loginname.value ? 'self' : 'mgr');

/** 下属复核行：我是该考核表冻结的直属上级但不是被考核人本人（自管特例走"本人"分支） */
const isSubordinate = (row: ConfirmRow): boolean =>
  row.OBJKEY !== loginname.value && row.MGRKEY === loginname.value;

/** 仅本人模式：上级位启动即占位 1 但无复核时间，显"无需复核"第五格（D-70） */
const isNoMgrMode = (row: ConfirmRow): boolean => row.MGRCONFIRM === '1' && !row.MGRCONFIRMTIME;

const isOverdue = (row: ConfirmRow): boolean => {
  // 超期警示只在确认中（CSTATE=2）有意义；后续环节确认动作已结束，日期保留但不染红
  if (String(row.CSTATE ?? '') !== '2') return false;
  if (!row.CONFIRMDEADLINE || row.CONFIRMDEADLINE.length !== 8) return false;
  const today = new Date();
  const d = new Date(
    Number(row.CONFIRMDEADLINE.slice(0, 4)),
    Number(row.CONFIRMDEADLINE.slice(4, 6)) - 1,
    Number(row.CONFIRMDEADLINE.slice(6, 8)),
  );
  return d < new Date(today.getFullYear(), today.getMonth(), today.getDate());
};

/** 待办显签字动作，已办/非待确认态显查看 */
const actionText = (row: ConfirmRow): string => {
  if (row.SSTATE !== '1') return '方案';
  const type = todoType(row);
  if (type === 'self' && row.SELFCONFIRM === '0') return '确认';
  if (type === 'mgr' && row.MGRCONFIRM === '0') return '确认';
  return '方案';
};

const buildBody = (): ConfirmTodoBody => ({
  scope: scopeNormal.value ? 'normal' : 'stopped',
  keyword: keyword.value || undefined,
  page: page.value,
  pagesize: pagesize.value,
});

const loadList = () => {
  farm2Request
    .submit(CONFIRM_API.mine, RequestTypeEnum.post, loadingFlag, buildBody())
    .then((resp: DataResponse) => {
      Object.assign(dataResult, resp.data as DataResult);
    })
    .catch((e: Error) => notice.byError(e.message));
};

/** 两档各轻取一页一条只消费 totalSize；失败静默保留旧值 */
const refreshCounts = () => {
  const targets: Array<[typeof normalTotal, 'normal' | 'stopped']> = [
    [normalTotal, 'normal'],
    [stoppedTotal, 'stopped'],
  ];
  for (const [target, sc] of targets) {
    farm2Request
      .submit(CONFIRM_API.mine, RequestTypeEnum.post, undefined, { scope: sc, page: 1, pagesize: 1 })
      .then((resp: DataResponse) => {
        target.value = (resp.data as DataResult)?.totalSize ?? 0;
      })
      .catch(() => { /*计数失败不阻塞列表*/ });
  }
};

const onBusQuery = (query: DataQuery) => {
  if (query.rules) {
    const kw = query.rules.find((r) => r.key === 'default')?.value;
    keyword.value = kw ? String(kw) : '';
    page.value = 1;
    pageKey.value++;
  }
  if (query.page) page.value = query.page;
  if (query.pageSize) {
    pagesize.value = query.pageSize;
    page.value = 1;
    pageKey.value++;
  }
  loadList();
};

const onScopeToggle = () => {
  keyword.value = '';
  page.value = 1;
  pageKey.value++;
  loadList();
};

const openScheme = (row: ConfirmRow) => {
  schemeWinRef.value?.openWin(row);
};

/*--------------------------------- P5-R2c 本人结果 ---------------------------------*/

/** 总分与最终等次只在 6/7 展示；后端同时逐行剥离非可见阶段字段，前端不作兜底显示。 */
const canDisplayScore = (row: ConfirmRow): boolean => ['6', '7'].includes(String(row.CSTATE ?? ''));

/** 查看结果需 126 点码 + 本人行 + 公示中(6)/已发布(7)；阶段、属主与权限后端二次硬校 */
const canViewResult = (row: ConfirmRow): boolean =>
  hasPerm('perfResult.mine') && row.OBJKEY === loginname.value && canDisplayScore(row);

const openMineResult = (row: ConfirmRow) => {
  mineResultRef.value?.openWin(row.CYCLEID, row.CYCLENAME ?? null);
};

/*--------------------------------- P5-R3a 员工申诉 ---------------------------------*/

const mineAppealRef = ref<InstanceType<typeof Perfappeal_mine_win>>();

/** 申诉入口：公示中(6)+本人行+128 点码；无成绩/特殊处理/离职/纯记录人员后端硬拒，前端同步藏入口 */
const canAppeal = (row: ConfirmRow): boolean =>
  hasPerm('perfAppeal.mine') && row.OBJKEY === loginname.value && String(row.CSTATE ?? '') === '6';

/** 未办结申诉数（后端一次 GROUP BY 富化，缺省 0） */
const openAppealCount = (row: ConfirmRow): number => Number(row.OPENAPPEALCOUNT ?? 0);

/** 行内入口：项目模式，先看该周期已有申诉再决定创建（防重复提单） */
const openAppealCreate = (row: ConfirmRow): void => {
  mineAppealRef.value?.openWinForCycle(row);
};

/** 顶部入口：全量模式，跨周期只查看 */
const openMineAppeals = (): void => {
  mineAppealRef.value?.openWin();
};

/** 窗内签字成功：刷新计数与列表；末页清空回退一页防悬空 */
const onChanged = () => {
  refreshCounts();
  if (page.value > 1 && tableRows.value.length === 1) {
    page.value--;
    pageKey.value++;
  }
  loadList();
};

onMounted(() => {
  loadList();
  refreshCounts();
  eventBus.on(PageEvent.data_do_query, (q) => onBusQuery(q as DataQuery));
});
</script>

<style scoped>
.state-switch {
  float: right;
  margin-right: 4px;
  margin-bottom: 20px;
  font-size: 13px;
}
/*R3a 我的申诉入口：与二态开关同处头部右侧，开关在最右*/
.appeal-entry {
  float: right;
  margin-right: 12px;
  margin-bottom: 18px;
}
/*操作列两平行按钮（同周期详情窗 .pd-op-cell 范式）*/
.cf-op-cell {
  display: inline-flex;
  align-items: center;
  gap: 0px;
}
.overdue-text {
  color: var(--el-color-danger);
  font-weight: 600;
}
.cf-none { color: var(--el-text-color-placeholder); }
.cf-person-tag { margin-left: 6px; }
/*来源标签置于姓名前：右外边距与姓名分隔，去掉继承来的左外边距*/
.cf-person-tag-leading { margin-left: 0; margin-right: 6px; }
/*下属标签：低饱和蓝灰，与品牌蓝"本人"标签同冷色系但明显弱化*/
.cf-sub-tag.el-tag {
  background-color: #eef1f6;
  border-color: #d8deea;
  color: #64748b;
}
.sign-time {
  font-style: normal;
  font-weight: 400;
  margin-left: 6px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
