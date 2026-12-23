<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-container>
          <el-header>
            <!--普通查询条件（姓名|登录名|第三方用户ID|打卡地点；右侧圆钮打开高级查询抽屉）-->
            <Data_querys placeholder="姓名|登录名|第三方用户ID|当日状态" :isShowQueryPlus="true">
            </Data_querys>
            <!--只读数据集：按钮区只有「同步考勤」「同步人员」「刷新」-->
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('hrCheckinRecord.sync')" icon="RefreshRight" type="primary"
                :loading="syncRunning && pendingScope === 'CHECKINS'"
                :disabled="syncRunning && pendingScope !== 'CHECKINS'"
                title="只重算考勤：拉取打卡时间窗，不动机构与人员"
                @click="doSyncCheckins">
                {{ syncRunning && pendingScope === 'CHECKINS' ? '同步中…' : '同步考勤' }}
              </el-button>
              <el-button v-if="hasPerm('hrCheckinRecord.sync')" icon="User" type="primary" plain
                :loading="syncRunning && pendingScope === 'ORGS_USERS'"
                :disabled="syncRunning && pendingScope !== 'ORGS_USERS'"
                title="全量比对机构与人员（远端已无的会软删），不拉打卡"
                @click="doSyncOrgsUsers">
                {{ syncRunning && pendingScope === 'ORGS_USERS' ? '同步中…' : '同步人员' }}
              </el-button>
              <el-button icon="Refresh" type="primary" plain @click="doDataQuery({ page: 1 } as DataQuery)">
                刷新
              </el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集（只读：数据来自开放平台取数 + 每日定时同步，手工维护会被下一轮同步覆盖）-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true" :highlight-current-row="true"
                class="table" @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column prop="EMPNAME" label="姓名" min-width="110">
                  <template #default="scope">
                    <span v-if="scope.row.EMPNAME">{{ scope.row.EMPNAME }}</span>
                    <el-tag v-else type="info" size="small" disable-transitions>未匹配员工</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="ORGNAME" label="机构" min-width="140" show-overflow-tooltip />
                <el-table-column sortable="custom" prop="WORKDATE" label="归属日期" min-width="120"
                  :formatter="(_: unknown, __: unknown, val: string) => dic.formatDay(val)" />
                <el-table-column prop="SOURCENAME" label="数据来源" min-width="100" />
                <el-table-column prop="DAYSTATUS" label="当日状态" min-width="180">
                  <template #default="scope">
                    <el-tag v-for="tag in dic.dayStatusTags(scope.row.DAYSTATUS)" :key="tag.label"
                      :type="tag.type" size="small" disable-transitions class="status-tag">
                      {{ tag.label }}
                    </el-tag>
                    <span v-if="!scope.row.DAYSTATUS">—</span>
                  </template>
                </el-table-column>
                <el-table-column prop="PUNCHTIMES" label="打卡时间" min-width="150" show-overflow-tooltip />
                <el-table-column prop="PUNCHCOUNT" label="打卡次数" min-width="90" />
                <el-table-column prop="LOCATION" label="打卡地点" min-width="180" show-overflow-tooltip />
                <el-table-column sortable="custom" prop="RECEIVETIME" label="接收时间" min-width="160"
                  :formatter="(_: unknown, __: unknown, val: string) => dic.formatDateTime(val)" />
                <el-table-column fixed="right" label="操作" width="90">
                  <template #default="scope">
                    <el-button v-if="hasPerm('hrCheckinRecord.info')" link type="primary" size="small"
                      @click="detailClick(scope.row)">详情</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-main>
          <el-footer>
            <!--分页框-->
            <Data_page :remoteData="dataResult" />
          </el-footer>
        </el-container>
      </el-container>
    </el-main>
  </el-container>
  <!--高级筛选抽屉-->
  <Hrcheckinrecord_form_query></Hrcheckinrecord_form_query>
  <!--详情弹窗（含第三方原始报文快照）-->
  <el-dialog v-model="detailWin" title="考勤详情" width="720px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <el-descriptions :column="2" border size="small">
      <el-descriptions-item label="数据来源">{{ detail.SOURCENAME || detail.SOURCE || '—' }}</el-descriptions-item>
      <el-descriptions-item label="第三方用户ID">{{ detail.EXUSERID || '—' }}</el-descriptions-item>
      <el-descriptions-item label="本地员工">{{ detail.EMPLOGINNAME || dic.formatUser(detail.USERKEY) }}</el-descriptions-item>
      <el-descriptions-item label="归属日期">{{ dic.formatDay(detail.WORKDATE) }}</el-descriptions-item>
      <el-descriptions-item label="当日状态" :span="2">
        <el-tag v-for="tag in dic.dayStatusTags(detail.DAYSTATUS)" :key="tag.label" :type="tag.type" size="small"
          disable-transitions class="status-tag">
          {{ tag.label }}
        </el-tag>
        <span v-if="!detail.DAYSTATUS">—</span>
      </el-descriptions-item>
      <el-descriptions-item label="打卡时间">{{ detail.PUNCHTIMES || dic.formatDateTime(detail.CHECKINTIME) }}</el-descriptions-item>
      <el-descriptions-item label="打卡次数">{{ detail.PUNCHCOUNT ?? '—' }}</el-descriptions-item>
      <el-descriptions-item label="打卡地点">{{ detail.LOCATION || '—' }}</el-descriptions-item>
      <el-descriptions-item label="第三方记录ID">{{ detail.EXRECORDID || '—' }}</el-descriptions-item>
      <el-descriptions-item label="接收时间">{{ dic.formatDateTime(detail.RECEIVETIME) }}</el-descriptions-item>
      <el-descriptions-item label="入库时间">{{ dic.formatDateTime(detail.CTIME) }}</el-descriptions-item>
    </el-descriptions>
    <div class="raw-title">第三方原始报文</div>
    <pre class="raw-body">{{ detail.RAWDATA || '（未保留：参数 rawData.enable 已关闭或该记录无原文）' }}</pre>
  </el-dialog>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import { onMounted, onUnmounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import apiClient from '@/service/remoteRequests/axiosClient';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import tableUtils from '@/hook/farmTableUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import Hrcheckinrecord_form_query from './components/hrcheckinrecord_form_query.vue';
import dic from './utils/dictinarys';
import type { CheckinRow, SyncChannel, SyncScope, SyncState } from './utils/hrcheckinrecord';
//---------------------------------------------------------
//路由信息：
// {
//     path: "hrcheckinrecord",
//     name: "hrcheckinrecord_page",
//     component: () => import("@/views/back_console/hr/hrcheckinrecord/hrcheckinrecord_page.vue"),
//     meta: { title: "考勤查询" },
//   },
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（页面级：查询条件/分页/排序都通过 data_do_query 派发到这里）
const { hasPerm } = usePermission();//按钮/列级权限判定
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const detailWin = ref(false);//详情弹窗
const detail = reactive<Record<string, string>>({});//详情数据

/**
 * 后台检索查询--HTTP(POST)
 * <p>
 * 条件与分页分开派发（Data_querys/高级筛选只给 rules，Data_page 只给 page/pageSize），
 * 故先把本次参数合入 dataQuery 再提交，分页时才不会丢掉已选条件，反之亦然。
 *
 * @param query 增量查询参数
 */
const doDataQuery = async (query?: DataQuery) => {
  //条件/排序变化回第一页（仅分页参数时保持当前页）
  if (query && query.page === undefined && (query.rules !== undefined || query.sorts !== undefined)) {
    query.page = 1;
  }
  Object.assign(dataQuery, query);
  farm2Request.search('api/hrcheckinrecord/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 打开详情弹窗--HTTP(GET)
 */
const detailClick = (row: CheckinRow) => {
  apiClient.get('api/hrcheckinrecord/' + row.ID)
    .then((resp) => {
      const body = resp.data?.data as Record<string, string> | undefined;
      Object.keys(detail).forEach(k => delete detail[k]);
      Object.assign(detail, body || {});
      detailWin.value = true;
    })
    .catch((err: Error) => {
      notice.byError(err.message);
    });
}

//---------------------------------------------------------
// 人工同步：两个按钮分别只同步考勤 / 只同步机构与人员，后台异步执行，轮询状态直至结束后刷新列表
const POLL_INTERVAL_MS = 3000;//轮询间隔
const POLL_MAX_TICKS = 200;//最多轮询 10 分钟（31 天×多人的外部调用可能耗时较长）
const syncRunning = ref(false);//同步中
const pendingScope = ref<SyncScope | undefined>(undefined);//本轮按钮对应的范围（决定 loading 归属）
let syncTimer: number | undefined;//轮询定时器
let syncTicks = 0;//已轮询次数

/**
 * 触发一轮同步--HTTP(POST)
 * 接口只负责拉起后台线程，立即返回状态快照；执行结果靠轮询获取
 *
 * @param scope 同步范围（决定按钮 loading 与提示文案）
 * @param path  接口路径
 */
const submitSync = async (scope: SyncScope, path: string) => {
  if (syncRunning.value) {
    return;
  }
  syncRunning.value = true;
  pendingScope.value = scope;
  try {
    await farm2Request.submit(path, RequestTypeEnum.post, null);
    notice.bySuccess(scope === 'CHECKINS'
      ? '已开始同步考勤（只拉打卡），完成后将自动刷新列表'
      : '已开始同步人员（含机构），完成后请到「用户机构」核对绑定');
  } catch (err) {
    syncRunning.value = false;
    pendingScope.value = undefined;
    notice.byError((err as Error).message);
    return;
  }
  startSyncPolling();
}

/** 同步考勤：只拉打卡时间窗，不动机构与人员 */
const doSyncCheckins = () => submitSync('CHECKINS', 'api/hrcheckinrecord/sync');

/** 同步人员（含机构）：全量比对，不拉打卡 */
const doSyncOrgsUsers = () => submitSync('ORGS_USERS', 'api/hrcheckinrecord/sync/orguser');

/** 获取同步状态--HTTP(GET) */
const fetchSyncState = async (): Promise<SyncState | undefined> => {
  const resp = await apiClient.get('api/hrcheckinrecord/sync/state');
  return resp.data?.data as SyncState | undefined;
}

/** 进入页面时若后台仍在同步（如定时任务/他人触发），按钮直接进入同步中状态 */
const resumeSyncIfRunning = async () => {
  try {
    const state = await fetchSyncState();
    if (state?.RUNNING) {
      syncRunning.value = true;
      pendingScope.value = state.SCOPE;//接续他人/定时任务时也能点亮对应按钮
      startSyncPolling();
    }
  } catch {
    //状态探测失败不影响列表查询
  }
}

const startSyncPolling = () => {
  stopSyncPolling();
  syncTicks = 0;
  syncTimer = window.setInterval(checkSyncState, POLL_INTERVAL_MS);
}

const stopSyncPolling = () => {
  if (syncTimer !== undefined) {
    window.clearInterval(syncTimer);
    syncTimer = undefined;
  }
}

/** 轮询一轮：结束后提示摘要并刷新列表 */
const checkSyncState = async () => {
  syncTicks += 1;
  if (syncTicks > POLL_MAX_TICKS) {
    stopSyncPolling();
    syncRunning.value = false;
    pendingScope.value = undefined;
    notice.byInfo('同步仍在执行，请稍后点「刷新」查看结果');
    return;
  }
  try {
    const state = await fetchSyncState();
    if (!state || state.RUNNING) {
      return;//执行中，等下一轮
    }
    stopSyncPolling();
    syncRunning.value = false;
    pendingScope.value = undefined;
    notifySyncResult(state);
    //机构与人员同步不影响本地打卡列表，但刷新一下也无副作用
    doDataQuery({ page: 1 } as DataQuery);
  } catch {
    //轮询偶发失败：保留定时器，下一轮重试
  }
}

/** 同步结果提示：按渠道拼接摘要，失败/跳过的渠道单独标注 */
const notifySyncResult = (state: SyncState) => {
  const channels: SyncChannel[] = state.CHANNELS || [];
  //摘要按本轮范围取字段：仅考勤只有打卡条数，机构与人员只有机构/人员数
  const text = channels.map((c) => {
    if (c.ERROR) {
      return `${c.SOURCENAME} 失败：${c.ERROR}`;
    }
    if (c.SKIPPED) {
      return `${c.SOURCENAME} 跳过（${c.SKIPPED}）`;
    }
    const parts: string[] = [];
    if (c.ORGS !== undefined) {
      parts.push(`机构 ${c.ORGS}`);
    }
    if (c.USERS !== undefined) {
      parts.push(`人员 ${c.USERS}`);
    }
    if (c.CHECKINS !== undefined) {
      parts.push(`打卡 ${c.CHECKINS}`);
    }
    if (!parts.length) {
      parts.push('完成');
    }
    return `${c.SOURCENAME} ${parts.join('、')}`;
  }).join('；');
  const scopeText = state.SCOPE === 'CHECKINS'
    ? '（仅考勤）'
    : state.SCOPE === 'ORGS_USERS' ? '（机构与人员）' : '';
  if (!text) {
    notice.byInfo(`同步结束${scopeText}：未返回渠道摘要`);
    return;
  }
  if (channels.some((c) => c.ERROR)) {
    notice.byError(`同步结束${scopeText}：${text}`);
  } else {
    notice.bySuccess(`同步完成${scopeText}：${text}`);
  }
}

onMounted(() => {
  //查询条件、分页、排序均由子组件（Data_querys/Data_page/表头）通过事件总线派发
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  doDataQuery();
  resumeSyncIfRunning();
});
//页面关闭时清理轮询定时器，避免离开页面后继续请求
onUnmounted(stopSyncPolling);
</script>
<style scoped>
/* 当日状态标签间距 */
.status-tag {
  margin-right: 4px;
}

/* 原始报文标题 */
.raw-title {
  margin-top: 12px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

/* 原始报文正文（等宽字体 + 滚动） */
.raw-body {
  margin: 6px 0 0;
  padding: 8px;
  max-height: 260px;
  overflow: auto;
  background-color: var(--el-fill-color-lighter);
  border-radius: 4px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>