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
            <!--普通查询条件（姓名|登录名|合同编号；右侧圆钮打开高级查询抽屉）-->
            <Data_querys placeholder="姓名|登录名|合同编号" :isShowQueryPlus="true">
            </Data_querys>
            <!--到期状态快捷多选（六档互斥；缺省全部）-->
            <el-select v-model="expireStatuses" multiple collapseTags collapse-tags-tooltip class="status-select"
              placeholder="到期状态" @change="onStatusChange">
              <el-option v-for="op in EXPIRE_STATUS_OPTIONS" :key="op.value" :label="op.label" :value="op.value" />
            </el-select>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="hasPerm('hrEmpContract.add')" icon="Plus" type="primary" @click="openDataFormClick"
                plain>登记合同</el-button>
              <el-button v-if="hasPerm('hrEmpContract.del')" icon="Delete" type="danger" @click="datasDeleteClick"
                plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true" :highlight-current-row="true"
                class="table" @selection-change="handleSelectionChange"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="48" />
                <!--姓名：点击打开员工详情（含推举办理动作）-->
                <el-table-column fixed="left" prop="EMPNAME" label="姓名" min-width="110px">
                  <template #default="scope">
                    <el-link type="primary" underline="never" @click="userDetailClick(scope.row)">
                      {{ scope.row.EMPNAME }}
                    </el-link>
                  </template>
                </el-table-column>
                <el-table-column prop="EMPLOGINNAME" label="登录名" min-width="100" />
                <el-table-column prop="ORGNAME" label="机构" min-width="140" show-overflow-tooltip />
                <el-table-column prop="POSITIONNAME" label="主岗位" min-width="120" show-overflow-tooltip />
                <el-table-column prop="CTTYPENAME" label="合同类型" min-width="100" />
                <el-table-column sortable="custom" prop="CTNO" label="合同编号" min-width="150" show-overflow-tooltip />
                <el-table-column sortable="custom" prop="CTSTART" label="签订/起始" min-width="110"
                  :formatter="(_: unknown, __: unknown, val: string) => dic.formatDay(val)" />
                <el-table-column sortable="custom" prop="CTEND" label="到期日期" min-width="110"
                  :formatter="(_: unknown, __: unknown, val: string) => dic.formatDay(val, '无固定期限')" />
                <el-table-column prop="DAYSLEFT" label="剩余天数" min-width="90"
                  :formatter="(_: unknown, __: unknown, val: number | null) => dic.formatDaysLeft(val)" />
                <el-table-column prop="EXPIRESTATUS" label="状态" min-width="110">
                  <template #default="scope">
                    <el-tag :type="dic.expireStatusTag(scope.row.EXPIRESTATUS).type" disable-transitions>
                      {{ dic.expireStatusTag(scope.row.EXPIRESTATUS).label }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="FILES" label="附件" width="120" align="center">
                  <template #default="scope">
                    <!--不用 el-badge：角标数字会被单元格裁剪且遮挡点击区；改为 icon+数字整体可点-->
                    <span v-if="(scope.row.FILES || []).length > 0" class="files-link"
                      @click="filesClick(scope.row)">
                      <el-icon><Paperclip /></el-icon>{{ (scope.row.FILES || []).length }}
                    </span>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <el-table-column fixed="right" label="操作" width="140">
                  <template #default="scope">
                    <el-button v-if="hasPerm('hrEmpContract.edit')" link type="success"  size="small"
                      @click="dataEditClick(scope.row)">编辑</el-button>
                    <el-button v-if="hasPerm('hrEmpContract.add')" link type="primary"  size="small"
                      @click="dataRenewClick(scope.row)">续签</el-button>
                    <el-button v-if="hasPerm('hrEmpContract.del')" link type="danger"  size="small"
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
  <!--高级筛选抽屉-->
  <Hrcontract_form_query></Hrcontract_form_query>
  <!--行编辑抽屉（登记/续签/编辑）-->
  <Hrcontract_form_data></Hrcontract_form_data>
  <!--人事变动动作宿主（详情窗推举按钮的宿主）-->
  <Emp_action_hosts ref="actionHostsRef" :event-bus="eventBus" />
  <!--员工详情（姓名列点击）-->
  <User_detail_win ref="detailWinRef" />
  <!--行附件预览（只读卡片网格，复用档案附件组件）-->
  <el-dialog v-model="filesWin" title="合同附件" width="640px" append-to-body
    style="background-color: var(--el-skc-theme-body-back-c);">
    <Profile_file_field v-model="filesViewIds" :files="filesViewMetas" :readonly="true" />
  </el-dialog>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_querys from '@/components/datas/data_querys.vue';
import { onMounted, reactive, ref } from 'vue';
import { useRoute } from 'vue-router';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { usePermission } from '@/hook/usePermission';
import tableUtils from '@/hook/farmTableUtils';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import { ElMessageBox } from 'element-plus';
import { Paperclip } from '@element-plus/icons-vue';
import Hrcontract_form_query from './components/hrcontract_form_query.vue';
import Hrcontract_form_data from './components/hrcontract_form_data.vue';
import Emp_action_hosts from '@/views/back_console/hr/hremployment/components/emp_action_hosts.vue';
import User_detail_win from '@/views/system/localuser/components/user_detail_win.vue';
import Profile_file_field from '@/views/system/empprofile/components/profile_file_field.vue';
import dic from './utils/dictinarys';
import { EXPIRE_STATUS_OPTIONS, type ContractRow, type FileMeta } from './utils/hrcontract';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
//---------------------------------------------------------
//路由信息：
// {
//     path: "hrcontract",
//     name: "hrcontract_page",
//     component: () => import("@/views/back_console/hr/hrcontract/hrcontract_page.vue"),
//     meta: { title: "合同台账" },
//   },
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const { hasPerm } = usePermission();//按钮/列级权限判定
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const actionHostsRef = ref();//动作宿主
const detailWinRef = ref();//员工详情窗
const expireStatuses = ref<string[]>([]);//到期状态快捷多选（空=全部）
//行附件预览
const filesWin = ref(false);
const filesViewIds = ref<string[]>([]);
const filesViewMetas = ref<FileMeta[]>([]);

const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;
};

/**
 * 后台检索查询--HTTP(POST)；到期状态快捷多选叠加为 EXPIRE_STATUS 规则
 */
const doDataQuery = async (query?: DataQuery) => {
  const merged = Object.assign({}, dataQuery, query);
  if (expireStatuses.value.length > 0) {
    merged.rules = [...(merged.rules || []),
    { key: 'EXPIRE_STATUS', value: expireStatuses.value.join(','), compara: '=' }];
  }
  farm2Request.search('api/hrcontract/query', merged, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/** 到期状态快捷多选变化 → 重查（回第一页） */
const onStatusChange = () => {
  doDataQuery({ page: 1 } as DataQuery);
}

/**
 * 后台批量删除--HTTP(DELETE)
 */
const doDataDelete = (ids: string[]) => {
  farm2Request.submit('api/hrcontract/batch', RequestTypeEnum.delete, loadingFlag, ids).then(() => {
    notice.bySuccess('删除成功!');
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 打开数据更新窗口-事件
 */
const dataEditClick = (row: ContractRow) => {
  eventBus.emit(PageEvent.data_form_open,
    { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 续签 = 预填同员工/类型默认同前/起始今天（CTNO/CTEND/附件/解除在表单内清空）
 */
const dataRenewClick = (row: ContractRow) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { userkey: row.USERKEY, empName: row.EMPNAME, cttype: row.CTTYPE } } });
}

/**
 * 删除一条-事件（软删：取消待发提醒并注销附件归属）
 */
const dataDeleteClick = (row: ContractRow) => {
  ElMessageBox.confirm(`确认删除 ${row.EMPNAME} 的合同 ${row.CTNO}？（将同时取消未发送的到期提醒并解除附件归属）`,
    { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID]);
    }).catch(() => { });
}

/**
 * 删除多条-事件
 */
const datasDeleteClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要删除的数据');
    return;
  }
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids);
    }).catch(() => { });
}

/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
}

/**
 * 姓名列：打开员工详情
 */
const userDetailClick = (row: ContractRow) => {
  detailWinRef.value?.openWin({ LOGINNAME: row.USERKEY, NAME: row.EMPNAME, ...row });
}

/**
 * 附件列：弹窗只读预览该行附件
 */
const filesClick = (row: ContractRow) => {
  filesViewIds.value = (row.FILES || []).map(f => f.id);
  filesViewMetas.value = row.FILES || [];
  filesWin.value = true;
}

//---------------------------------------------------------
const contractRoute = useRoute();//v0.18.0 F3 深链：URL 预选读取
onMounted(() => {
  //v0.18.0 F3 深链：EXPIRE_STATUS 预选（消息"合同到期提醒"直达已筛列表）；
  //参数保留不清——刷新保持筛选，清除走页面重置
  const expireQuery = contractRoute.query.EXPIRE_STATUS;
  if (typeof expireQuery === 'string' && expireQuery) {
    //非法状态码按合法集过滤丢弃（后端对非法码直接报错；全非法保持全部）
    const valid = new Set<string>(EXPIRE_STATUS_OPTIONS.map(op => op.value));
    const picked = expireQuery.split(',').map(s => s.trim()).filter(s => valid.has(s));
    if (picked.length) {
      expireStatuses.value = picked;
    }
  }
  doDataQuery();
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  })
});
</script>
<style scoped>
/* 到期状态快捷多选浮右（与员工管理状态选择器同口径） */
.status-select {
  float: right;
  width: 180px;
  margin-right: 10px;
}

/* 附件列：icon+数字整体可点（hover 同主色变浅） */
.files-link {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: pointer;
  color: var(--el-color-primary);
}

.files-link:hover {
  color: var(--el-color-primary-light-3);
}
</style>
