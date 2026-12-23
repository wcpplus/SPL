<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" width="320px">
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/localorg/tree" countField="USERTOTAL"
            :expandDepth="2">
          </Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="姓名|登录名" :isShowQueryPlus="true">
            </Data_querys>
            <!--状态开关（紧邻查询框；默认开=仅可用 STATE=1，关=含停用/禁用等全部非删除用户）-->
            <span class="state-switch">
              <el-switch v-model="onlyActive" active-text="可用" inactive-text="全部" @change="onStateToggle" />
            </span>
            <div class="farm2-data-buttons-operators" v-if="!props.userType">
              <el-button type="primary" @click="openDataFormClick" icon="Plus" plain>创建</el-button>
              <el-dropdown style="margin-left: 20px;margin-right: 20px;">
                <el-button icon="Unlock" type="primary" plain>
                  密码<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="resetPasswordClick">重置密码</el-dropdown-item>
                    <el-dropdown-item @click="updatePasswordClick">修改密码</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <!--员工导入统一在"员工管理"办理，本页仅保留 IAM 用户导出-->
              <el-button type="primary" plain style="margin-right: 20px;" @click="exportUserClick">导出</el-button>
              <!--人事变动（入职/转正/调岗/离职）统一在员工管理办理，本页只管账号；
                  删除下拉中的"清理HR数据"保留，作为删除账号的前置清理-->
              <!--删除/清理：与其他工具栏按钮同为下拉形态；无清理权限时退化为普通删除按钮-->
              <el-dropdown v-if="hasPerm('hrEmpLifecycle.purge')">
                <el-button type="danger">
                  删除<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="datasDeleteClick">删除</el-dropdown-item>
                    <el-dropdown-item @click="purgeSelectedClick">清理HR数据</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button v-else type="danger" icon="Delete" @click="datasDeleteClick" plain>删除</el-button>
            </div>
          </el-header>
          <el-main>
            <!--数据集-->
            <div class="farm2-data-table">
              <el-table v-loading="loadingFlag" :data="dataResult.data" style="width: 100%" :stripe="true"
                @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                <el-table-column fixed="left" type="selection" width="55" />
                <!--姓名：点击打开用户详情（接口用户页 userType 模式下保持纯文本，无 HR 权限）-->
                <el-table-column fixed="left" sortable="custom" prop="NAME" label="姓名" min-width="120px">
                  <template #default="scope">
                    <el-link v-if="!props.userType" type="primary" underline="never"
                      @click="userDetailClick(scope.row)">{{ scope.row.NAME }}</el-link>
                    <span v-else>{{ scope.row.NAME }}</span>
                  </template>
                </el-table-column>
                <!--任职状态：后端 /query 行内富化（STATUSCODE/STATUSINFERRED，与员工管理同一分类器口径）；
                    无生命周期事件但有主岗=正式推定-->
                <el-table-column label="任职状态" min-width="100" v-if="!props.userType">
                  <template #default="scope">
                    <el-tag v-if="scope.row.STATUSCODE && !isInferred(scope.row)"
                      :type="lifeTagType(scope.row.STATUSCODE)" size="small">
                      {{ dic.formatLIFECYCLE(scope.row.STATUSCODE) }}
                    </el-tag>
                    <el-tag v-else-if="isInferred(scope.row)" type="success" size="small" effect="plain">正式(推定)</el-tag>
                    <span v-else>—</span>
                  </template>
                </el-table-column>
                <!--岗位名称：只读核对列（人事变动在员工管理办理，本页无"未定岗"办理入口）-->
                <el-table-column label="岗位名称" min-width="160" show-overflow-tooltip v-if="!props.userType">
                  <template #default="scope">
                    <span v-if="scope.row.POSITIONID">{{ scope.row.POSITIONNAME }}</span>
                    <span v-else class="emp-none">未定岗</span>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="ORGNAME" label="组织机构" min-width="120" />
                <el-table-column sortable="custom" prop="LOGINNAME" label="登录名" min-width="120" />
                <el-table-column label="职级" min-width="100" show-overflow-tooltip v-if="!props.userType">
                  <template #default="scope">
                    <span v-if="scope.row.LEVELNAME">{{ scope.row.LEVELNAME }}</span>
                    <span v-else class="emp-none">—</span>
                  </template>
                </el-table-column>
                <el-table-column v-if="false" sortable="custom" prop="CUSERKEY" label="创建人" min-width="120" />
                <el-table-column sortable="custom" prop="TYPE" :formatter="dic.formatTYPE" label="权限类型"
                  min-width="120" />
                <el-table-column sortable="custom" prop="STATE" :formatter="dic.formatSTATE" label="可用状态"
                  min-width="120" />

                <el-table-column v-if="false" sortable="custom" prop="LOGINTIME" :formatter="dic.formatTime"
                  label="登录时间" width="160" />
                <el-table-column prop="NOTE" v-if="false" label="备注" width="300" />
                <!--操作：仅账号修改（接口用户嵌入页整列不渲染）；人事变动/档案维护在员工管理-->
                <el-table-column fixed="right" label="操作" width="80" v-if="!props.userType">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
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
  <User_form_query></User_form_query>
  <!--数据实体表单-->
  <User_form_data></User_form_data>
  <!--修改密码-->
  <User_from_password update-url="api/localuser/resetpassword" ref="rePasswordForm"></user_from_password>
  <!--用户详情（IAM 视角只读：可查看任职/档案/时间轴，不在此办理人事动作）-->
  <User_detail_win ref="userDetailWinRef" biz-readonly></User_detail_win>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import User_form_query from './components/user_form_query.vue';
import User_form_data from './components/user_form_data.vue';
import User_from_password from './components/user_form_password.vue';
import { usePermission } from '@/hook/usePermission';
import User_detail_win from './components/user_detail_win.vue';
import dic from './utils/dictinarys';
import { getCreatType, getUpdateType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
//---------------------------------------------------------
//路由信息：
//import user_page from "@/views/home/user/user_page.vue";
// {
//     path: "user",
//     name: "user_page",
//     component: user_page,
//     meta: { title: "用户管理" },
//   },
//---------------------------------------------------------
const orgIdRef = ref('');
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
/**状态切换：默认仅展示可用用户（STATE=1），关闭则含停用/禁用等全部非删除用户 */
const onlyActive = ref(true);
/**切换状态：回第一页重新查询*/
const onStateToggle = () => {
  doDataQuery({ rules: [], page: 1 });
};
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const { hasPerm } = usePermission();
//用户详情窗口（只读视角）
const userDetailWinRef = ref();
//修改密码窗口
const rePasswordForm = ref();
const props = defineProps({
  userType: {
    type: String,
    required: false,
  }
});
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 后台检索查询用户--HTTP(POST)
 * HR 列（岗位/任职状态/职级等）由后端 LocalUserHrInfoFace 在行内一次富化，无需前端二次请求
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  if (props.userType) {
    QueryUtils.initRule(dataQuery, "A.TYPE", props.userType, "=");
  }
  //状态开关：仅可用=STATE=1；全部=移除 STATE 规则（后端默认仅排除已删除 STATE=9）
  QueryUtils.removeRuleByKey(dataQuery.rules || [], "A.STATE");
  if (onlyActive.value) {
    QueryUtils.initRule(dataQuery, "A.STATE", "1", "=");
  }
  farm2Request.search('api/localuser/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => {
      notice.byError(msg.message);
    });
}

/** 正式推定标记：后端返回布尔 true，兼容字符串 'true'（DataResult 行为防抖动） */
const isInferred = (row: { STATUSINFERRED?: boolean | string }) =>
  row.STATUSINFERRED === true || String(row.STATUSINFERRED) === 'true';

/** 生命周期状态对应 el-tag 类型：试用 warning、正式 success、离职/退休 info */
const lifeTagType = (code: string): 'success' | 'warning' | 'info' => {
  if (code === '1') return 'warning';
  if (code === '2') return 'success';
  return 'info';
}


/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[]) => {
  Farm2Request.submit(
    'api/localuser/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: Error) => {
    notice.byError(msg.message);
  });
}

/**
 * 导出用户（纯 IAM 列；员工导入在"员工管理"办理）
 */
const exportUserClick = () => {
  Farm2Request.downloadReport("api/localuser/report",
    dataQuery, "用户列表.xlsx",
    () => { notice.bySuccess("报表导出中..."); },
    () => { notice.bySuccess("导出成功"); })
    .catch((msg: Error) => { notice.byError(msg.message); });
}

/**
 *重置默认密码-事件
 * @param row
 */
const resetPasswordClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先勾选要重置密码的用户');
    return;
  }
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,该操作无法恢复,确认重置密码?', { icon: 'QuestionFilled' })
    .then(() => {
      Farm2Request.submit(
        'api/localuser/defaultpassword',
        RequestTypeEnum.post,
        loadingFlag, ids
      ).then(() => {
        notice.bySuccess("密码已重置");
      }).catch((msg: Error) => {
        notice.byError(msg.message);
      });
    }).catch(() => { });
}

/**
 * 重置指定密码-事件
 * @param row
 */
const updatePasswordClick = () => {
  const selection: { LOGINNAME: string; }[] = multipleSelection.value;
  const loginnames = selection.map(item => item.LOGINNAME);
  if (loginnames.length <= 0) {
    ElMessageBox.alert("请选择数据");
    return null;
  }
  rePasswordForm.value.openWin(loginnames, true);
}



/**
 * 打开数据更新窗口-事件
 * @param row 选定行数据
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 删除多条-事件
 * @param row
 */
const datasDeleteClick = () => {
  const selection: { ID: string; LOGINNAME: string; NAME: string; STATUSCODE?: string; POSITIONID?: string }[] =
    multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length === 0) {
    notice.byError('请先勾选要删除的用户');
    return;
  }
  //删除前预告：有HR数据的人会被后端拒绝（避免整批回滚后反复试错）
  const blocked = selection
    .filter(r => r.STATUSCODE || r.POSITIONID)
    .map(r => r.NAME);
  const warn = blocked.length === 0 ? ''
    : '\n\n以下 ' + blocked.length + ' 人存在HR业务数据，删除会被拒绝，请先清理HR数据：' + blocked.join('、');
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?' + warn, { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids);
    }).catch(() => { });
}



/**
 * 批量清理：物理删除勾选用户的全部HR业务数据
 * （任职/汇报/生命周期/角色绑定，不可恢复；账号状态与所属机构不动），逐人调用
 */
const purgeSelectedClick = () => {
  const selection: { LOGINNAME: string; NAME: string }[] = multipleSelection.value;
  if (selection.length === 0) {
    notice.byError('请先勾选要清理的用户');
    return;
  }
  const names = selection.map(s => s.NAME).join('、');
  ElMessageBox.confirm(
    '将物理删除选中 ' + selection.length + ' 名用户（' + names + '）的全部HR业务数据：任职记录、汇报关系、生命周期、角色绑定，且不可恢复。\n账号状态和所属机构不变。确认清理？',
    '清理HR数据', { icon: 'Warning', type: 'warning', confirmButtonText: '确认清理', cancelButtonText: '取消' }
  ).then(async () => {
    const results = await Promise.all(selection.map(row =>
      Farm2Request.submit('api/hremplifecycle/purge', RequestTypeEnum.post, ref(false), { id: row.LOGINNAME })
        .then(() => ({ name: row.NAME, ok: true }))
        .catch((e: Error) => ({ name: row.NAME, ok: false, msg: e.message }))
    ));
    const failed = results.filter(r => !r.ok);
    if (failed.length === 0) {
      notice.bySuccess('已清理 ' + results.length + ' 名用户的HR数据');
    } else {
      notice.byError('部分失败：' + failed.map(f => f.name + '（' + (f as { msg: string }).msg + '）').join('；'));
    }
    doDataQuery();
  }).catch(() => { });
}

/**
 * 姓名点击：打开用户详情窗口（只读档案：基础信息+当前任职+任职历史+汇报关系）
 */
const userDetailClick = (row: { ID: string; LOGINNAME: string; NAME: string }) => {
  userDetailWinRef.value.openWin(row);
}

/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType(), orgId: orgIdRef.value } });
}

/**
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string; ID: string }) => {
  orgIdRef.value = row.ID;
  doDataQuery({ rules: [{ key: 'ORGID', value: row.ID, compara: '=' }] });
}

//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册（本页为 IAM 账号管理，无人事动作；详情窗 biz-readonly 不发 detail_action）
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string; ID: string });//用户点击树
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
<style scoped>
/*状态开关：右浮紧邻查询框（与实例管理页同款）*/
.state-switch {
  float: right;
  margin-right: 4px;
  margin-bottom: 20px;
  font-size: 13px;
}
</style>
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
