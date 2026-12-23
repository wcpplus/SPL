<template>
  <el-dialog v-model="isOpenWin" :title="`合同维护 — ${empName}（${loginname}）`" width="960px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="farm2-data-buttons-operators" style="margin-bottom: 12px; padding: 0;">
      <el-button v-if="hasPerm('hrEmpContract.add')" icon="Plus" type="primary" plain
        @click="addClick">登记合同</el-button>
      <el-button v-if="hasPerm('hrEmpContract.add')" icon="Plus" plain
        @click="renewClick(lastRow)">续签</el-button>
    </div>
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="420"
      style="margin-bottom: 12px;">
      <el-table-column prop="CTTYPENAME" label="合同类型" min-width="90" />
      <el-table-column prop="CTNO" label="合同编号" min-width="130" show-overflow-tooltip />
      <el-table-column prop="CTSTART" label="签订/起始" min-width="100"
        :formatter="(_: unknown, __: unknown, val: string) => dic.formatDay(val)" />
      <el-table-column prop="CTEND" label="到期日期" min-width="100"
        :formatter="(_: unknown, __: unknown, val: string) => dic.formatDay(val, '无固定期限')" />
      <el-table-column prop="DAYSLEFT" label="剩余天数" min-width="80"
        :formatter="(_: unknown, __: unknown, val: number | null) => dic.formatDaysLeft(val)" />
      <el-table-column prop="EXPIRESTATUS" label="状态" min-width="100">
        <template #default="scope">
          <el-tag :type="dic.expireStatusTag(scope.row.EXPIRESTATUS).type" size="small" disable-transitions>
            {{ dic.expireStatusTag(scope.row.EXPIRESTATUS).label }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="附件" min-width="60" align="center">
        <template #default="scope">
          <span>{{ (scope.row.FILES || []).length > 0 ? (scope.row.FILES || []).length : '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="canEdit" fixed="right" label="操作" min-width="150">
        <template #default="scope">
          <el-button link type="success" icon="Edit" size="small" @click="editClick(scope.row)">编辑</el-button>
          <el-button link type="danger" icon="Delete" size="small" @click="deleteClick(scope.row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <!--行编辑抽屉（登记/续签/编辑）：挂在本弹窗的隔离子树总线下，不串员工管理页事件-->
    <Hrcontract_form_data></Hrcontract_form_data>
  </el-dialog>
</template>
<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { PageEvent } from '@/types/commons/PageEvent';
import { ElMessageBox } from 'element-plus';
import Hrcontract_form_data from './hrcontract_form_data.vue';
import dic from '../utils/dictinarys';
import type { ContractRow } from '../utils/hrcontract';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { provideEventBus } from '@/hook/useEventBus';

/**
 * 员工合同维护弹窗（D9：员工管理行操作"合同维护"打开）。
 * 自 provideEventBus 隔离子树总线（form_data 的 data_form_open/data_do_query 不串到员工管理页）。
 */
const { hasPerm } = usePermission();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const loginname = ref('');
const empName = ref('');
const rows = reactive<ContractRow[]>([]);
const canEdit = computed(() => hasPerm('hrEmpContract.edit') || hasPerm('hrEmpContract.del'));

//===== 隔离子树事件总线（照 provideEventBus 组合式函数语义，作用于本弹窗子树）=====
const eventBus = provideEventBus();
eventBus.on(PageEvent.data_do_query, () => {
  //本面板内的增删改后仅刷新面板自身列表
  doQuery();
});

/**
 * 打开窗口（员工管理行操作调用）
 */
const openWin = (payload: { loginname: string, name?: string }) => {
  loginname.value = payload.loginname;
  empName.value = payload.name || payload.loginname;
  isOpenWin.value = true;
  doQuery();
}

const doQuery = () => {
  farm2Request.search('api/hrcontract/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'USERKEY', value: loginname.value, compara: '=' }],
    sorts: [{ field: 'CTSTART', sort_type: 'DESC' }],
  }, loadingFlag).then((result) => {
    rows.length = 0;
    rows.push(...(result.data as ContractRow[]));
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/** 最近一份合同（续签预填源） */
const lastRow = computed(() => rows[0]);

const addClick = () => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { userkey: loginname.value, empName: empName.value } } });
}

const renewClick = (row?: ContractRow) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { userkey: loginname.value, empName: empName.value, cttype: row?.CTTYPE } } });
}

const editClick = (row: ContractRow) => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

const deleteClick = (row: ContractRow) => {
  ElMessageBox.confirm(`确认删除合同 ${row.CTNO}？`, { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/hrcontract/' + row.ID, RequestTypeEnum.delete, loadingFlag).then(() => {
        notice.bySuccess('删除成功!');
        doQuery();
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
}

defineExpose({ openWin });
</script>
