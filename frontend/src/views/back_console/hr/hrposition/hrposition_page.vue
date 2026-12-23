<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" width="320px">
          <!--机构树（点节点过滤右侧岗位列表；POSITIONCOUNT=机构直属岗位数）-->
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/hrposition/orgtree"
            countField="POSITIONCOUNT" :expandDepth="2"></Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件-->
            <Data_querys placeholder="名称|编码" :isShowQueryPlus="false">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <!--基于勾选的批量操作收纳为下拉：复制=批量复制岗位到目标机构（新编码/新ID，默认角色随岗复制）；设置默认角色=多选岗位统一配置默认角色（整批全量替换）-->
              <el-dropdown style="margin-left: 12px;margin-right: 12px;">
                <el-button icon="Operation" type="primary" plain>
                  批量操作<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="datasCopyClick">复制岗位到机构</el-dropdown-item>
                    <el-dropdown-item @click="datasBatchRolesClick">设置默认角色</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <!--多选岗位同步默认角色到在岗用户（后端按用户聚合取岗位角色并集；fill 只补缺 / replace 清空后写入，预览确认后执行）-->
              <el-button icon="Switch" type="warning" @click="datasSyncRolesClick" plain>同步用户角色</el-button>
              <!--手动重推自动汇报线：岗位/职等等元数据编辑后收口口径变化（手工线不动）-->
              <el-button v-if="hasPerm('hrEmpManager.change')" icon="Refresh" type="warning" @click="rederiveClick"
                plain>同步汇报关系</el-button>
              <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="岗位名称" min-width="160" />
                <el-table-column prop="SORTCODE" :formatter="formatSeries" label="排序" min-width="80" />
                <el-table-column prop="SERIESID" :formatter="formatSeries" label="序列" min-width="80" />
                <el-table-column prop="LEVELID" :formatter="formatLevel" label="职级" min-width="100" />
                <el-table-column prop="GRADEID" :formatter="formatGrade" label="职等" min-width="150" />
                <el-table-column prop="DUTYID" :formatter="formatDuty" label="职务" min-width="100" />
                <el-table-column prop="EMPNUM" label="在岗人数" min-width="90">
                  <template #default="scope">
                    <el-link :type="scope.row.EMPNUM > 0 ? 'primary' : 'info'" underline="never"
                      @click="openEmpsWinClick(scope.row)">{{ scope.row.EMPNUM }}</el-link>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="HEADCOUNT" label="编制" min-width="90" />
                <!--默认角色数（点数字直达默认角色弹窗，口径=STATE'1'有效映射计数）-->
                <el-table-column prop="ROLENUM" label="默认角色" min-width="90">
                  <template #default="scope">
                    <el-link :type="scope.row.ROLENUM > 0 ? 'primary' : 'info'" underline="never"
                      @click="openRolesWinClick(scope.row)">{{ scope.row.ROLENUM }}</el-link>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="STATE" :formatter="dic.formatSTATE" label="状态"
                  min-width="80" />
                <el-table-column prop="NOTE" label="备注" min-width="140" />
                <el-table-column sortable="custom" prop="CODE" label="编码" min-width="160" />
                <el-table-column fixed="right" label="操作" width="230">
                  <template #default="scope">
                    <el-button link type="success" icon="Edit" size="small" @click="dataEditClick(scope.row)">
                      编辑
                    </el-button>
                    <el-button link type="primary" icon="Key" size="small" @click="openRolesWinClick(scope.row)">
                      默认角色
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
  <!--数据实体表单-->
  <Hrposition_form_data></Hrposition_form_data>
  <!--默认角色配置弹窗-->
  <Hrposition_roles_win ref="rolesWinRef" @saved="doDataQuery()"></Hrposition_roles_win>
  <!--在岗人员弹窗-->
  <Hrposition_emps_win ref="empsWinRef"></Hrposition_emps_win>
  <!--同步默认角色到在岗用户弹窗-->
  <Hrposition_syncroles_win ref="syncWinRef"></Hrposition_syncroles_win>
  <!--批量复制到机构弹窗-->
  <Hrposition_copy_win ref="copyWinRef"></Hrposition_copy_win>
  <!--批量设置默认角色弹窗-->
  <Hrposition_batchroles_win ref="batchRolesWinRef" @saved="doDataQuery()"></Hrposition_batchroles_win>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import dic from './utils/dictinarys';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import Hrposition_form_data from './components/hrposition_form_data.vue';
import Hrposition_roles_win from './components/hrposition_roles_win.vue';
import Hrposition_emps_win from './components/hrposition_emps_win.vue';
import Hrposition_syncroles_win from './components/hrposition_syncroles_win.vue';
import Hrposition_copy_win from './components/hrposition_copy_win.vue';
import Hrposition_batchroles_win from './components/hrposition_batchroles_win.vue';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessage, ElMessageBox } from 'element-plus';
import { usePermission } from '@/hook/usePermission';
import { provideEventBus } from '@/hook/useEventBus';
//---------------------------------------------------------
//路由信息：
// {
//     path: "hrposition",
//     name: "hrposition_page",
//     component: () => import("@/views/back_console/hr/hrposition/hrposition_page.vue"),
//     meta: { title: "岗位管理" },
//   },
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const rolesWinRef = ref();//默认角色配置弹窗
const empsWinRef = ref();//在岗人员弹窗
const syncWinRef = ref();//同步默认角色到在岗用户弹窗
const copyWinRef = ref();//批量复制到机构弹窗
const batchRolesWinRef = ref();//批量设置默认角色弹窗
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const currentOrgId = ref('');//当前选中机构（创建岗位时预选）
const { hasPerm } = usePermission();

//---------------- 刷新汇报关系（手动重推自动线） ----------------

interface RederiveStats { total: number; adjusted: number; created: number; unchanged: number; skippedManual: number; rings: number }

const rederiveClick = () => {
  const scoped = !!currentOrgId.value;
  ElMessageBox.confirm(
    scoped
      ? `将按当前选中机构（含下级）重推员工的自动汇报线：推导变化的调整、落空的补建、手工指定的不动。确认执行？`
      : `未选中机构，将【全量】重推所有员工的自动汇报线：推导变化的调整、落空的补建、手工指定的不动。确认执行？`,
    '刷新汇报关系', { type: 'warning', confirmButtonText: '刷新', cancelButtonText: '取消' })
    .then(() => {
      const url = 'api/hrempmanager/rederive'
        + (scoped ? '?orgid=' + encodeURIComponent(currentOrgId.value) : '');
      farm2Request.submit(url, RequestTypeEnum.post, null, undefined)
        .then(response => {
          const s = response.data as RederiveStats;
          ElMessage({
            type: s.rings > 0 ? 'warning' : 'success',
            duration: 6000,
            showClose: true,
            message: `汇报关系刷新完成：重推 ${s.total} 人（调整 ${s.adjusted}、补建 ${s.created}、`
              + `无变化 ${s.unchanged}、跳过手工线 ${s.skippedManual}）`
              + (s.rings > 0 ? `；检出汇报环涉及 ${s.rings} 人（自动线不会成环，多为手工线或历史脏数据，请核查）` : ''),
          });
        })
        .catch((msg: string) => notice.byError(msg));
    }).catch(() => { });
};
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//维度名称映射（小表全量加载）
const nameMaps = reactive({ series: {} as { [key: string]: string }, level: {} as { [key: string]: string }, grade: {} as { [key: string]: string }, duty: {} as { [key: string]: string } });
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询--HTTP(POST)
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  //逻辑删除的岗位（STATE='9'）不展示
  if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'STATE');
  }
  QueryUtils.initRule(dataQuery, 'STATE', '9', '<>');
  farm2Request.search('api/hrposition/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 机构树节点选择（根节点"组织机构"显示全部）
 */
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'ORGID');
  }
  if (row.ID && row.ID !== 'NONE') {
    QueryUtils.initRule(dataQuery, 'ORGID', row.ID, '=');
    currentOrgId.value = row.ID;
  } else {
    currentOrgId.value = '';
  }
  doDataQuery();
}

/**
 * 后台批量删除--HTTP(DELETE)（逻辑删除，引用保护由后端校验并报错）
 */
const doDataDelete = (ids: string[]) => {
  farm2Request.submit(
    'api/hrposition/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
}

/**
 * 打开数据更新窗口-事件
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 打开默认角色配置弹窗
 */
const openRolesWinClick = (row: { ID: string, NAME: string }) => {
  rolesWinRef.value.openWin(row.ID, row.NAME);
}

/**
 * 同步角色-事件（多选岗位，弹出同步方式选择框；后端按用户聚合岗位角色并集）
 */
const datasSyncRolesClick = () => {
  const selection: { ID: string, NAME: string }[] = multipleSelection.value;
  if (selection.length === 0) {
    notice.byError('请先选择要同步角色的岗位');
    return;
  }
  syncWinRef.value.openWin(selection);
}

/**
 * 打开在岗人员弹窗（点击在岗人数列）
 */
const openEmpsWinClick = (row: { ID: string, NAME: string }) => {
  empsWinRef.value.openWin(row.ID, row.NAME);
}

/**
 * 删除一条-事件
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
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
 * 复制多条-事件（弹出目标机构选择框，新岗位由后端整批事务生成）
 */
const datasCopyClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先选择要复制的岗位');
    return;
  }
  copyWinRef.value.openWin(ids);
}

/**
 * 批量设置默认角色-事件（多选岗位，弹窗统一选角色后整批全量替换）
 */
const datasBatchRolesClick = () => {
  const selection: { ID: string, NAME: string }[] = multipleSelection.value;
  if (selection.length === 0) {
    notice.byError('请先选择要设置默认角色的岗位');
    return;
  }
  batchRolesWinRef.value.openWin(selection);
}

/**
 * 打开数据创建窗口-事件（预选当前机构）
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), data: { orgid: currentOrgId.value } } });
}

/**
 * 维度名称格式化
 */
const formatSeries = (_row: never, _column: never, cellValue: string) => {
  if (cellValue === 'NONE') return '无';
  return nameMaps.series[cellValue] || cellValue;
};
const formatLevel = (_row: never, _column: never, cellValue: string) => {
  if (cellValue === 'NONE') return '无';
  return nameMaps.level[cellValue] || cellValue;
};
const formatGrade = (_row: never, _column: never, cellValue: string) => {
  if (cellValue === 'NONE') return '无';
  return nameMaps.grade[cellValue] || cellValue;
};
const formatDuty = (_row: never, _column: never, cellValue: string) => {
  if (cellValue === 'NONE') return '无';
  return nameMaps.duty[cellValue] || cellValue;
};

/**
 * 加载维度名称映射（序列/职级/职等/职务，小表全量）
 */
const loadNameMaps = () => {
  const loading = ref(false);
  farm2Request.search('api/hrseries/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string }[]) { map[row.ID] = row.NAME; }
      nameMaps.series = map;
    }).catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrlevel/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string }[]) { map[row.ID] = row.NAME; }
      nameMaps.level = map;
    }).catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrgrade/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string, LEVELNUM: number }[]) { map[row.ID] = row.NAME + '(' + row.LEVELNUM + ')'; }
      nameMaps.grade = map;
    }).catch((msg: string) => { notice.byError(msg); });
  farm2Request.search('api/hrduty/query', { page: 1, pageSize: 500 }, loading)
    .then((result: DataResult) => {
      const map: { [key: string]: string } = {};
      for (const row of result.data as { ID: string, NAME: string }[]) { map[row.ID] = row.NAME; }
      nameMaps.duty = map;
    }).catch((msg: string) => { notice.byError(msg); });
}

//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //页面加载后调用默认查询事件
  doDataQuery();
  loadNameMaps();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击机构树
  });
});
</script>
  <style scoped>
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
</style>
