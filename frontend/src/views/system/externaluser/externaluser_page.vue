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
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="外部ID|姓名" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <!-- v0.4.3 K+：删除「创建」按钮——LOCAL_OUTER 记录必须来自企微同步（v0.4.2 J auto-sync 或 v0.4.2 D 全量），手动创建无意义且字段无法正确填写（exuserid/exname 必须是企微真实值） -->
              <el-button v-if="wecomEnabled" icon="Refresh" type="warning" @click="openSyncDialog" :disabled="autoCreateSubmitting" plain>手动同步</el-button>
              <!-- v0.4.3 L：自动创建用户（按外部用户姓名小写拼音建本地账号） -->
              <el-button icon="UserFilled" type="success" @click="onAutoCreateClick" :loading="autoCreateSubmitting" plain>自动创建用户</el-button>
              <!-- v0.4.3：4 个批量操作收进下拉（禁用/删除/解绑本地用户 + 删除外部用户），危险操作二次确认 -->
              <el-dropdown style="margin-left: 10px;" trigger="click" @command="onBatchCommand" :disabled="autoCreateSubmitting">
                <el-button type="danger" plain>
                  批量操作<el-icon class="el-icon--right"><ArrowDown /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="disable-user">禁用本地用户</el-dropdown-item>
                    <el-dropdown-item command="unbind">解绑本地用户</el-dropdown-item>
                    <el-dropdown-item command="delete-user">删除本地用户</el-dropdown-item>
                    <el-dropdown-item command="delete-outer" divided>删除外部用户</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column sortable="custom" prop="SOURCE" :formatter="dic.formatSOURCE" label="渠道" min-width="100" />
                <el-table-column sortable="custom" prop="EXNAME" label="外部姓名" min-width="120" />
                <el-table-column sortable="custom" prop="EXUSERID" label="外部ID" min-width="120" />
                <el-table-column sortable="custom" prop="LOGINNAME" label="本地登录名" min-width="120" />
                <el-table-column sortable="custom" prop="EXDEPTID" label="外部部门" min-width="120" />
                <!-- v0.4.3：同步状态列三态标签（已绑定=绿 / 未绑定=橙 / 已失效=红）；混合展示态（STATE+LOGINNAME 派生），禁止排序 -->
                <el-table-column prop="STATE" label="同步状态" min-width="120">
                  <template #default="scope">
                    <el-tag :type="dic.tagTypeSTATE(scope.row)" size="small">
                      {{ dic.formatSTATE(scope.row) }}
                    </el-tag>
                  </template>
                </el-table-column>
                <!-- v0.4.3：用户状态列（绑定的本地账号启停；USERSTATE 为后端追加字段，不可排序） -->
                <el-table-column prop="USERSTATE" label="本地状态" min-width="90">
                  <template #default="scope">
                    <el-tag v-if="scope.row.LOGINNAME" :type="dic.tagTypeUSERSTATE(scope.row)" size="small">
                      {{ dic.formatUSERSTATE(scope.row) }}
                    </el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="CTIME" :formatter="dic.formatTime" label="创建时间" min-width="160" />
                <el-table-column sortable="custom" prop="NOTE" label="备注" min-width="200" />
                <el-table-column fixed="right" label="操作" min-width="220">
                  <template #default="scope">
                    <!-- v0.4.3：已失效（STATE=9）记录禁止绑定/改绑（后端 bindLoginname 同样拦截） -->
                    <el-button link type="warning" :icon="Link" size="small" :disabled="scope.row.STATE === '9'"
                      @click="openBind(scope.row)">{{ scope.row.LOGINNAME ? '改绑' : '绑定' }}</el-button>
                    <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button link type="danger" icon="Delete" size="small"
                      @click="dataDeleteClick(scope.row)">删除</el-button>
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
  <!--高级查询表单-->
  <ExternalUser_form_query></ExternalUser_form_query>
  <!--手动同步 dialog（v0.4.1 企微同步）-->
  <ExternalUser_sync_dialog ref="syncDialogRef" @sync-success="doDataQuery"></ExternalUser_sync_dialog>
  <!-- v0.4.2 H: 用户选择 dialog（复用 farm2-system 现成 localuser_choose） -->
  <Localuser_choose ref="userChooseRef" :choose-handle="onUserChoose"></Localuser_choose>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import {  getViewType, type FormParam } from '@/types/commons/FormType';
import dic from './utils/dictinarys';
import ExternalUser_form_query from './components/externaluser_form_query.vue';
import ExternalUser_sync_dialog from './components/externaluser_sync_dialog.vue';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import { Link, UserFilled, ArrowDown } from '@element-plus/icons-vue';
import { useSystemConfigStore } from '@/store/useSystemConfigStore';
import type { WecomAutoCreateRequestDto, WecomAutoCreateResultDto } from '@/types/externaluser/WecomAutoCreateDto';
//---------------------------------------------------------
const eventBus = mitt();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);
const multipleSelection = ref<{ ID: string }[]>([]);
const syncDialogRef = ref();
const userChooseRef = ref();
// v0.4.3 K+：是否启用企业微信（受 wecom.state 参数控制，关闭后「手动同步」按钮隐藏）
const wecomEnabled = ref(false);
const sysConfig = useSystemConfigStore();
/** v0.4.3 L：自动创建用户批量操作 loading 标志 */
const autoCreateSubmitting = ref(false);
/** v0.4.2 H: 待绑定的外部账号行（点"绑定"按钮时记下，选用户时用） */
const pendingOuter = ref<{ ID: string; EXNAME?: string } | null>(null);
const handleSelectionChange = (selection: { ID: string }[]) => {
  multipleSelection.value = selection;
};
//---------------------------------------------------------

/**
 * 后台检索查询--HTTP(POST)
 */
const doDataQuery = async (query?: DataQuery) => {
  farm2Request.search('api/externaluser/query', Object.assign(dataQuery, query), loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

const doDataDelete = (ids: string[]) => {
  Farm2Request.submit('api/externaluser/batch', RequestTypeEnum.delete, loadingFlag, ids)
    .then(() => {
      doDataQuery();
    }).catch((msg: string) => {
      notice.byError(msg);
    });
}

const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => { doDataDelete([row.ID]); }).catch(() => { });
}
const datasDeleteClick = () => {
  const selection = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => { doDataDelete(ids); }).catch(() => { });
}
const dataViewClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
}

/** 打开手动同步 dialog */
const openSyncDialog = () => {
  syncDialogRef.value.open();
}

/**
 * v0.4.2 H: 打开手动绑定流程（点"绑定"按钮）
 * <p>
 * 复用现成 Localuser_choose 组件（@/views/system/localuser/localuser_choose.vue）。
 * 先记下当前 outer 行，user 选完本地用户后在 {@link onUserChoose} 里调 bind 接口。
 */
const openBind = (row: { ID: string; EXNAME?: string; LOGINNAME?: string }) => {
  pendingOuter.value = { ID: row.ID, EXNAME: row.EXNAME };
  userChooseRef.value.openWin(true);
}

/**
 * v0.4.2 H: Localuser_choose 回调 —— 拿到选中的 loginname[] 调 bind 接口
 * @param loginnames 选中的本地用户登录名数组（Localuser_choose 选 1 个或多个都返数组）
 */
const onUserChoose = (loginnames: string[]) => {
  userChooseRef.value?.openWin(false);  // 手动关闭
  const loginname = loginnames[0];
  const outer = pendingOuter.value;
  pendingOuter.value = null;
  if (!loginname || !outer) return;
  Farm2Request.submit('api/wecom/external-user/bind', RequestTypeEnum.post, undefined as any, {
    outerId: outer.ID,
    loginname
  })
    .then(() => {
      notice.bySuccess(`已绑定：${outer.EXNAME || outer.ID} → ${loginname}`);
      doDataQuery();  // 刷新列表（绑过的 LOGINNAME 不为空，绑定按钮自动隐藏）
    })
    .catch((e: Error) => notice.byError(e.message));
}

/**
 * v0.4.3 L：批量自动创建用户按钮点击
 * <p>
 * 流程：confirm 弹窗 → 收集选中的 outerId → 调 doAutoCreate → 显示报告弹窗 → 刷新列表
 */
const onAutoCreateClick = () => {
  const selection = multipleSelection.value;
  if (selection.length === 0) {
    notice.byInfo('请先选择要处理的外部用户');
    return;
  }
  const outerIds = selection.map(item => item.ID);
  ElMessageBox.confirm(
    `将为选中的 ${outerIds.length} 条外部用户自动创建本地账号（默认密码 111111）。确认继续?`,
    { icon: 'QuestionFilled', confirmButtonText: '确认创建', cancelButtonText: '取消' }
  )
    .then(() => doAutoCreate(outerIds))
    .catch(() => { /* 取消 */ });
};

/**
 * v0.4.3 L：调后端 /api/externaluser/auto-create + 解析响应
 */
const doAutoCreate = (outerIds: string[]) => {
  autoCreateSubmitting.value = true;
  const payload: WecomAutoCreateRequestDto = { outerIds };
  Farm2Request.submit(
    'api/externaluser/auto-create',
    RequestTypeEnum.post,
    undefined as any,
    payload
  )
    .then((resp: any) => {
      const res = (resp?.data ?? resp) as WecomAutoCreateResultDto;
      const total = res?.total ?? outerIds.length;
      const success = res?.success ?? 0;
      const skipped = res?.skipped ?? 0;
      const failed = res?.failed ?? 0;
      if (failed === 0) {
        notice.bySuccess(`自动创建完成：成功 ${success}，跳过 ${skipped}`);
      } else {
        notice.byInfo(`自动创建完成：成功 ${success}，跳过 ${skipped}，失败 ${failed}（详见详情）`);
      }
      showAutoCreateReport(res, total, success, skipped, failed);
      doDataQuery();
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      autoCreateSubmitting.value = false;
      multipleSelection.value = [];   // 清空选择，避免二次误操作
    });
};

/**
 * v0.4.3 L：显示详细报告弹窗（v0.4.3 起参数化标题，复用于 4 个批量操作）
 * <p>
 * 失败/跳过详情最多展示前 10 条，避免弹窗太长。
 */
const showAutoCreateReport = (
  res: WecomAutoCreateResultDto | null,
  total: number,
  success: number,
  skipped: number,
  failed: number,
  title: string = '自动创建用户报告'
) => {
  const results = res?.results ?? [];
  const errors = res?.errors ?? [];
  // 失败详情（前 10）
  const errorLines = errors.slice(0, 10).map(e =>
    `  · ${e.exname || e.outerId}：${e.reason}`
  ).join('\n');
  const errorMore = errors.length > 10 ? `\n  ...还有 ${errors.length - 10} 条` : '';
  // 跳过详情（前 10）
  const skippedItems = results.filter(r => r.status === 'SKIPPED').slice(0, 10);
  const skippedLines = skippedItems.map(r =>
    `  · ${r.exname || r.outerId}：${r.message || '已绑定'}${r.loginname ? ' (当前 loginname=' + r.loginname + ')' : ''}`
  ).join('\n');
  const skippedMore = (results.filter(r => r.status === 'SKIPPED').length > 10)
    ? `\n  ...还有 ${results.filter(r => r.status === 'SKIPPED').length - 10} 条` : '';

  const reportText =
    `共 ${total} 条\n` +
    `✅ 成功：${success}\n` +
    `⏭  跳过：${skipped}${skippedLines ? '\n' + skippedLines + skippedMore : ''}\n` +
    `❌ 失败：${failed}${errorLines ? '\n' + errorLines + errorMore : ''}`;

  ElMessageBox.alert(reportText, title, {
    confirmButtonText: '关闭',
  });
};

/**
 * v0.4.3：批量操作下拉命令分发
 * <p>
 * 4 个操作：禁用本地用户 / 解绑本地用户 / 删除本地用户 / 删除外部用户。
 * 前 3 个走后端批量端点（只处理已绑定行，未绑定跳过并计入报告）；删除外部用户走原有批量删除。
 */
const BATCH_OPS: Record<string, { api: string; label: string; confirmText: (n: number) => string }> = {
  'disable-user': {
    api: 'api/externaluser/batch-disable-user',
    label: '禁用本地用户',
    confirmText: (n) => `将为选中的 ${n} 条外部用户【禁用其绑定的本地账号】（停用后无法登录，可在账户管理中恢复启用）。未绑定的记录会自动跳过。确认继续？`,
  },
  'unbind': {
    api: 'api/externaluser/batch-unbind',
    label: '解绑本地用户',
    confirmText: (n) => `将解除选中 ${n} 条外部用户与本地账号的绑定关系（不删除任何账号）。未绑定的记录会自动跳过。确认继续？`,
  },
  'delete-user': {
    api: 'api/externaluser/batch-delete-user',
    label: '删除本地用户',
    confirmText: (n) => `⚠️ 注意：删除的是【本地用户账号】，不是外部账号！\n将删除选中 ${n} 条外部用户绑定的本地用户（删除后无法登录），并自动解除绑定关系。此操作需谨慎，请确认无误后继续？`,
  },
};

const onBatchCommand = (command: string) => {
  if (command === 'delete-outer') {
    datasDeleteClick();  // 删除外部用户走原有逻辑（LOCAL_OUTER 记录）
    return;
  }
  const op = BATCH_OPS[command];
  if (!op) return;
  const selection = multipleSelection.value;
  if (selection.length === 0) {
    notice.byInfo('请先选择要处理的外部用户');
    return;
  }
  ElMessageBox.confirm(op.confirmText(selection.length), op.label, {
    icon: 'WarningFilled',
    type: 'warning',
    confirmButtonText: '确认执行',
    cancelButtonText: '取消',
  })
    .then(() => doBatchUserOp(op, selection.map(item => item.ID)))
    .catch(() => { /* 取消 */ });
};

/** v0.4.3：调后端批量端点 + 复用报告弹窗展示结果 */
const doBatchUserOp = (op: { api: string; label: string }, outerIds: string[]) => {
  autoCreateSubmitting.value = true;
  Farm2Request.submit(op.api, RequestTypeEnum.post, undefined as any, { outerIds })
    .then((resp: any) => {
      const res = (resp?.data ?? resp) as WecomAutoCreateResultDto;
      const total = res?.total ?? outerIds.length;
      const success = res?.success ?? 0;
      const skipped = res?.skipped ?? 0;
      const failed = res?.failed ?? 0;
      if (failed === 0) {
        notice.bySuccess(`${op.label}完成：成功 ${success}，跳过 ${skipped}`);
      } else {
        notice.byInfo(`${op.label}完成：成功 ${success}，跳过 ${skipped}，失败 ${failed}（详见详情）`);
      }
      showAutoCreateReport(res, total, success, skipped, failed, `${op.label}报告`);
      doDataQuery();
    })
    .catch((e: Error) => notice.byError(e.message))
    .finally(() => {
      autoCreateSubmitting.value = false;
      multipleSelection.value = [];
    });
};

onMounted(() => {
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  // v0.4.3 K+：读 wecom.state 决定是否显示「手动同步」按钮
  sysConfig.getParameter("farm2.config.openplatform.wecom.state", (val) => {
    wecomEnabled.value = val as boolean;
  });
});
onBeforeMount(() => {
  provide('eventBus', eventBus);
});
onBeforeUnmount(() => {
  eventBus.all.clear();
})
</script>
