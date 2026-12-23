<template>
  <el-dialog v-model="isOpenWin" :title="`联系方式维护 — ${empName}（${loginname}）`" width="860px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <div class="farm2-data-buttons-operators" style="margin-bottom: 12px; padding: 0;">
      <el-button v-if="hasPerm('localContacts.add')" icon="Plus" type="primary" plain
        @click="addClick">添加联系方式</el-button>
    </div>
    <el-table v-loading="loadingFlag" :data="rows" :stripe="true" max-height="420"
      style="margin-bottom: 12px;">
      <el-table-column prop="MODELNAME" label="类型" min-width="80">
        <template #default="scope">{{ dic.modelLabel(scope.row.MODEL) }}</template>
      </el-table-column>
      <el-table-column prop="CONTACT" label="联系方式值" min-width="200" show-overflow-tooltip />
      <el-table-column label="首选" min-width="110" align="center">
        <template #default="scope">
          <el-button v-if="scope.row.ISPRIMARY !== '1' && hasPerm('localContacts.edit')" link type="warning"
            size="small" @click="setPrimaryClick(scope.row)">设为首选</el-button>
          <el-tag v-else-if="scope.row.ISPRIMARY === '1'" type="warning" size="small" disable-transitions>首选</el-tag>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column prop="NOTE" label="备注" min-width="140" show-overflow-tooltip />
      <el-table-column v-if="canEdit" fixed="right" label="操作" min-width="120">
        <template #default="scope">
          <el-button v-if="hasPerm('localContacts.edit')" link type="success" icon="Edit" size="small"
            @click="editClick(scope.row)">编辑</el-button>
          <el-button v-if="hasPerm('localContacts.del')" link type="danger" icon="Delete" size="small"
            @click="deleteClick(scope.row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty><span>暂无联系方式</span></template>
    </el-table>
    <!--行编辑抽屉（添加/编辑）：挂在本弹窗隔离子树总线下，不串员工管理页事件；loginname 锁定-->
    <Localcontacts_form_data></Localcontacts_form_data>
  </el-dialog>
</template>
<script lang="ts">
export default { name: 'ContactsEmpWin' };
</script>
<script setup lang="ts">
import { computed, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import { usePermission } from '@/hook/usePermission';
import { PageEvent } from '@/types/commons/PageEvent';
import { ElMessageBox } from 'element-plus';
import Localcontacts_form_data from './localcontacts_form_data.vue';
import dic from '../utils/dictinarys';
import type { DataResult } from '@/types/commons/DataResult';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { provideEventBus } from '@/hook/useEventBus';

/**
 * 员工联系方式维护弹窗（员工管理行操作"联系方式"打开）。
 * 自 provideEventBus 隔离子树总线（form_data 的 data_form_open/data_do_query 不串员工管理页）。
 * 与 hrcontract_emp_win 同形态。
 */
const { hasPerm } = usePermission();
const isOpenWin = ref(false);
const loadingFlag = ref(false);
const loginname = ref('');
const empName = ref('');
const rows = reactive<{ ID: string; LOGINNAME: string; MODEL: string; CONTACT: string; ISPRIMARY: string; NOTE: string }[]>([]);
const canEdit = computed(() => hasPerm('localContacts.edit') || hasPerm('localContacts.del'));

//===== 隔离子树事件总线（作用于本弹窗子树）=====
const eventBus = provideEventBus();
eventBus.on(PageEvent.data_do_query, () => {
  //面板内增删改后仅刷新面板自身
  doQuery();
});

/** 打开窗口（员工管理行操作调用） */
const openWin = (payload: { loginname: string; name?: string }) => {
  loginname.value = payload.loginname;
  empName.value = payload.name || payload.loginname;
  isOpenWin.value = true;
  doQuery();
};

const doQuery = () => {
  farm2Request.search('api/localcontacts/query', {
    page: 1, pageSize: 100,
    rules: [{ key: 'LOGINNAME', value: loginname.value, compara: '=' }],
    sorts: [{ field: 'ISPRIMARY', sort_type: 'DESC' }, { field: 'CTIME', sort_type: 'ASC' }],
  }, loadingFlag).then((result: DataResult) => {
    rows.length = 0;
    rows.push(...(result.data as typeof rows));
  }).catch((msg: string) => {
    notice.byError(msg);
  });
};

const addClick = () => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { loginname: loginname.value } } });
};

const editClick = (row: (typeof rows)[number]) => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
};

/** 快捷设首选：整行 DTO 走更新接口（后端同类型他行自动降格） */
const setPrimaryClick = (row: (typeof rows)[number]) => {
  farm2Request.submit('api/localcontacts/' + row.ID, RequestTypeEnum.put, loadingFlag, {
    loginname: row.LOGINNAME,
    model: row.MODEL,
    contact: row.CONTACT,
    note: row.NOTE || '',
    isprimary: '1',
  }).then(() => {
    notice.bySuccess('已设为首选');
    doQuery();
  }).catch((msg: string) => notice.byError(msg));
};

const deleteClick = (row: (typeof rows)[number]) => {
  ElMessageBox.confirm(`确认删除${dic.modelLabel(row.MODEL)}：${row.CONTACT}？`, { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/localcontacts/' + row.ID, RequestTypeEnum.delete, loadingFlag)
        .then(() => { notice.bySuccess('删除成功!'); doQuery(); })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};

defineExpose({ openWin });
</script>
