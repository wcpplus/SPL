<template>
  <el-container>
    <el-header>
      <!--导航条 -->
      <Data_navigate></Data_navigate>
    </el-header>
    <el-main>
      <el-container>
        <el-aside class="aside_left_tree" >
          <Data_tree :isShowCtrl="true" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
            :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/skctype/tree"></Data_tree>
        </el-aside>
        <el-container>
          <el-header>
            <!--普通查询条件  isShowQueryPlus是否展示高级查询-->
            <Data_querys placeholder="名称|ID" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button v-if="false" icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-button icon="Fold" type="primary" @click="knowTypeMngClick" plain>知识分类</el-button>
              <el-button icon="Fold" type="primary" @click="openTagWin" plain>知识标签</el-button>
              <el-dropdown style="margin-left: 12px;">
                <el-button icon="Collection"  type="primary" plaintitle="批量导入为系统级操作，仅超级管理员可用">
                  导入导出<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item  :disabled="!isSuperAdmin"  @click="importDataClick">WCP知识导入</el-dropdown-item>
                     <el-divider style="margin-top: 4px;margin-bottom: 4px;">
                    </el-divider>
                    <el-dropdown-item :disabled="exportLoading" @click="exportClick">Excel导出</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>

              <el-dropdown style="margin-left: 12px;">
                <el-button type="success" plain>
                  批量<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="changeOwnerClick">设置归属人（作者|创建人）</el-dropdown-item>
                     <el-dropdown-item @click="reIndex('text', '文本')">重建文本索引</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-dropdown style="margin-left: 12px;">
                <el-button icon="Delete" type="danger" plain>
                  删除<el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item @click="datasDeleteClick(false)">逻辑删除</el-dropdown-item>
                    <el-dropdown-item @click="reAbleClick()">恢复知识</el-dropdown-item>
                    <el-dropdown-item @click="datasDeleteClick(true)">物理删除</el-dropdown-item>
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
                <el-table-column fixed="left" type="selection" width="30" />
                <el-table-column fixed="left" sortable="custom" prop="TITLE" label="标题" min-width="300">
                  <template #default="scope">
                    <el-button link type="primary" size="small" :title="farmHtmlUtils.getTitle(scope.row.TITLE)" @click="() => {
                      sideKnowViewRef.openWin(true, scope.row.ID);
                    }">
                      {{ scope.row.TITLE }}
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="TYPENAMES" label="分类" min-width="160" show-overflow-tooltip />
                <el-table-column sortable="custom" prop="STATE" label="状态" min-width="100" :formatter="dic.formatSTATE">
                  <template #default="scope">
                    <el-tag v-if="scope.row.STATE == '1'" type="success" size="small">可用</el-tag>
                    <el-tag v-if="scope.row.STATE == '0'" type="info" size="small">禁用</el-tag>
                    <el-tag v-if="scope.row.STATE == '2'" type="info" size="small">待审核</el-tag>
                    <el-tag v-if="scope.row.STATE == '3'" type="info" size="small">归档</el-tag>
                    <el-tag v-if="scope.row.STATE == '4'" type="danger" size="small">审核拒绝</el-tag>
                    <el-tag v-if="scope.row.STATE == '9'" type="danger" size="small">删除</el-tag>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="EDITPOP" label="编辑权" min-width="100"
                  :formatter="dic.formatEDITPOP" />
                <el-table-column prop="TYPENUM" label="分类数" min-width="80">
                  <template #default="scope">
                    <el-button v-if="scope.row.TYPENUM > 0" link type="primary" size="small"
                      @click="knowTypeMngClick(scope.row)">
                      <span> 分类({{ scope.row.TYPENUM }})</span>
                    </el-button>
                    <el-button v-if="scope.row.TYPENUM == 0" link type="info" size="small"
                      @click="knowTypeMngClick(scope.row)">
                      <span>私有访问</span>
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="FILENUM" label="附件数" min-width="80">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="openKnowFileWin(scope.row)">
                      附件({{ scope.row.FILENUM }})
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="VERSIONNUM" label="版本数" min-width="80">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="openVersionFileWin(scope.row)">
                      版本({{ scope.row.VERSIONNUM }})
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column prop="TAGNUM" label="标签数" min-width="80">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="openTagWin(scope.row)">
                      标签({{ scope.row.TAGNUM }})
                    </el-button>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="KNOWMODEL" label="知识模型" min-width="120"
                  :formatter="dic.formatModel" />
                <el-table-column sortable="custom" prop="AUTHOR" label="原作者" min-width="120" />
                <el-table-column sortable="custom" v-if="false" prop="PUBTIME" label="发布时间" min-width="220"
                  :formatter="dic.formatTime" />
                <el-table-column sortable="custom" prop="CTIME" label="创建时间" min-width="220"
                  :formatter="dic.formatTime" />
                <el-table-column sortable="custom" prop="ETIME" label="修改时间" min-width="220"
                  :formatter="dic.formatTime" />
                <el-table-column sortable="custom" prop="CUSERNAME" label="创建人姓名" min-width="120" />
                <el-table-column prop="ORGNAME" label="创建组织机构" min-width="180" show-overflow-tooltip>
                  <template #default="scope">
                    <el-popover v-if="scope.row.ORGPATH" trigger="click" placement="top" width="auto">
                      <template #reference>
                        <el-button link type="primary" size="small">{{ scope.row.ORGNAME }}</el-button>
                      </template>
                      <div style="max-width: 400px;">{{ scope.row.ORGPATH }}</div>
                    </el-popover>
                    <span v-else>{{ scope.row.ORGNAME }}</span>
                  </template>
                </el-table-column>
                <el-table-column sortable="custom" prop="EUSERNAME" label="修改人姓名" min-width="120" />
                <el-table-column sortable="custom" prop="SYNCID" label="同步关键字" min-width="280" />
                <el-table-column sortable="custom" prop="SNO" label="查询码" min-width="120" :formatter="dic.formatSNO" />
                <el-table-column sortable="custom" prop="VALIDITYS" label="有效期开始" min-width="120" />
                <el-table-column sortable="custom" prop="VALIDITYE" label="有效期结束" min-width="120" />
                <el-table-column fixed="right" label="操作" min-width="110">
                  <template #default="scope">
                    <el-button link type="primary" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button link type="danger" size="small" @click="dataDeleteClick(scope.row)">删除</el-button>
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
  <SkcKnow_form_query></SkcKnow_form_query>
  <!--数据实体表单-->
  <SkcKnow_form_data></SkcKnow_form_data>
  <!--知识附件-->
  <skcknowfile_page ref="knowFileRef"></skcknowfile_page>
  <!--知识版本-->
  <skcknowversion_page ref="knowVersionRef"></skcknowversion_page>
  <!--知识版本-->
  <skcKnowTag_page ref="knowTagRef"></skcKnowTag_page>
  <!--知识导入-->
  <skcknow_import title="WCP知识批量导入" ref="knowImportRef"></skcknow_import>
  <!--异步进度信息-->
  <process_wait ref="processWaitRef"></process_wait>
  <!--知识分类管理-->
  <skctypeknow_mng ref="typeknowRef"></skctypeknow_mng>
  <!--知识预览窗口-->
  <Know_view_side title="知识预览" ref="sideKnowViewRef"></know_view_side>
  <!--归属人选择组件（复用 Localuser_choose，回调返 LOGINNAME[]）-->
  <Localuser_choose ref="userChooseRef" :choose-handle="changeOwnerChooseHandle"></Localuser_choose>
  <!--批量设置归属人确认弹窗-->
  <el-dialog v-model="changeOwnerShow" title="批量设置归属人" width="520px" :append-to-body="true">
    <el-form label-width="100px">
      <el-form-item label="已选知识">
        <el-tag>{{ changeOwnerIds.length }} 条</el-tag>
      </el-form-item>
      <el-form-item label="新归属人">
        <el-tag v-if="changeOwnerUser" closable @close="changeOwnerUser = null">
          {{ changeOwnerUser.NAME }}（{{ changeOwnerUser.LOGINNAME }}）
        </el-tag>
        <el-button v-else type="primary" plain @click="userChooseRef.openWin(true)">选择用户</el-button>
      </el-form-item>
      <el-form-item label="连带改作者">
        <el-checkbox v-model="changeOwnerSyncAuthor">同步修改 AUTHOR 字段</el-checkbox>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="changeOwnerShow = false">取消</el-button>
      <el-button type="primary" :disabled="!changeOwnerUser" :loading="loadingFlag" @click="doChangeOwner">确认</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import skctypeknow_mng from '../skcknowtype/skctypeknow_mng.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import process_wait from '@/components/utils/process_wait.vue';
import skcknowfile_page from '../skcknowfile/skcknowfile_page.vue';
import skcknowversion_page from '../skcknowversion/skcknowversion_page.vue'
import dic from './utils/dictinarys'
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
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
import SkcKnow_form_query from './components/skcknow_form_query.vue';
import SkcKnow_form_data from './components/skcknow_form_data.vue';
import { getCreatType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import skcKnowTag_page from '../skcknowtag/skcknowtag_page.vue';
import skcknow_import from './components/skcknow_import.vue';
import type { DataResponse } from '@/types/commons/DataResponse';
import Know_view_side from '@/views/web_page/know/components/know_view_side.vue';
import farmHtmlUtils from '@/hook/farmHtmlUtils';
import Localuser_choose from '@/views/system/localuser/localuser_choose.vue';
import { useUserInfoStore } from '@/store/useUserInfoStore';
//---------------------------------------------------------
//路由信息：
//import skcknow_page from "@/views/system/skcknow/skcknow_page.vue";
// {
//     path: "skcknow",
//     name: "skcknow_page",
//     component: skcknow_page,
//     meta: { title: "知识" },
//   },
//---------------------------------------------------------
const sideKnowViewRef = ref();
const knowImportRef = ref();
const typeknowRef = ref();
const knowTagRef = ref();
const knowFileRef = ref();
const chooseTreeIdRef = ref('');
const knowVersionRef = ref();
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const processWaitRef = ref();//后台process进度展示组件
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
const isSuperAdmin = ref(false);//是否超级管理员（导入等系统级操作仅管理员可用）
const exportLoading = ref(false);//导出中状态
/**
 * 导出Excel入口：确认框 + 防重复导出守卫，确认后由doExport执行
 */
const exportClick = () => {
  //防重复点击：导出进行中直接忽略（el-dropdown-item的loading属性无效，主要靠本守卫+disabled）
  if (exportLoading.value) {
    return;
  }
  //先弹确认框：避免误点/多点直接触发导出（导出为耗时操作，确认后才开始）
  ElMessageBox.confirm('按当前查询条件导出Excel（单次最多导出5000条），确认导出?', { icon: 'QuestionFilled' })
    .then(() => {
      doExport();
    }).catch(() => { });
}
/**
 * 执行导出：复用当前查询条件（与列表完全一致的口径，后端含分类管理权限过滤）
 */
const doExport = () => {
  const query: DataQuery = Object.assign({}, dataQuery);
  QueryUtils.initRule(query, "parentid", chooseTreeIdRef.value, "=");
  farm2Request.downloadReport('api/skcknow/export', query, '知识导出.xlsx',
    () => { exportLoading.value = true; notice.bySuccess("报表导出中，请稍候..."); },
    () => { exportLoading.value = false; notice.bySuccess("导出成功"); }
  ).catch(async (err) => {
    //失败也要解除导出中状态，否则用户将无法再次导出
    exportLoading.value = false;
    //业务失败统一响应体字段为 msg；downloadReport 已解析 blob JSON 抛出 Error，此处兜底 HTTP 错误
    let msg: string | undefined = err instanceof Error ? err.message : undefined;
    try {
      const text = await err?.response?.data?.text?.();
      const json = text ? JSON.parse(text) : null;
      msg = json?.msg || json?.message || msg;
    } catch {
      // 非 JSON 错误体时沿用 err.message
    }
    notice.byError(msg || '导出失败');
  });
}
//---------------------------------------------------------
// 批量设置归属人弹窗状态
const userChooseRef = ref();//Localuser_choose 组件句柄
const changeOwnerShow = ref(false);//弹窗可见
const changeOwnerIds = ref<string[]>([]);//待改归属的知识 id 集合
const changeOwnerUser = ref<{ NAME: string; LOGINNAME: string } | null>(null);//新归属人（选完一个）
const changeOwnerSyncAuthor = ref(true);//是否连带改 AUTHOR
//---------------------------------------------------------
//---------------------------------------------------------
// 打开导入数据窗口-事件
const importDataClick = () => {
  // 这里可以添加导入数据的具体逻辑
  // 例如：打开一个导入数据的对话框或页面
  knowImportRef.value.openWin(true)
}
//打开知识附件窗口
const openKnowFileWin = (row: { ID: string }) => {
  knowFileRef.value.openWin(row);
}
//打开知识分类窗口
const knowTypeMngClick = (row?: { ID: string }) => {
  const ids = getKnowIds(row);
  if (ids.length > 0) {
    typeknowRef.value.openWin(true, ids);
  }
}
//打开知识标签窗口
const openTagWin = (row?: { ID: string }) => {
  const ids = getKnowIds(row);
  if (ids.length > 0) {
    knowTagRef.value.openWin(ids);
  }
}


const getKnowIds = (row?: { ID: string }) => {
  const selection: { ID: string; }[] = [];
  if (row && row.ID) {
    selection.length = 0;
    Object.assign(selection, [{ ID: row.ID }]);
  } else {
    selection.length = 0;
    Object.assign(selection, multipleSelection.value);
  }
  const ids = selection.map(item => item.ID);
  if (ids.length <= 0) {
    notice.byInfo("请至少选择一条知识");
    return [];
  }
  return ids;
}



//打开知识版本窗口
const openVersionFileWin = (row: { ID: string }) => {
  knowVersionRef.value.openWin(row);
}




/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  QueryUtils.initRule(dataQuery, "parentid", chooseTreeIdRef.value, "=");
  farm2Request.search('api/skcknow/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}


/**
 * 选中树节点
 * @param row
 */
const chooseTreeNode = (row: { NAME: string, ID: string }) => {
  chooseTreeIdRef.value = row.ID;
  doDataQuery();
}



/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[], isPhysics: boolean) => {
  Farm2Request.submit(
    isPhysics ? 'api/skcknow/physics' : 'api/skcknow/batch',
    RequestTypeEnum.delete,
    loadingFlag, ids
  ).then(() => {
    doDataQuery();
  }).catch((msg: string) => {
    doDataQuery();
    notice.byError(msg);
  });
}


// /**
//  * 打开数据更新窗口-事件
//  * @param row 选定行数据
//  */
// const dataEditClick = (row: { ID: string }) => {
//   eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
// }

/**
 * 删除一条-事件
 * @param row 选定行数据
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID], false);
    }).catch(() => { });
}

/**
 * 删除多条-事件
 * @param row
 */
const datasDeleteClick = (isPhysics: boolean) => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids, isPhysics);
    }).catch(() => { });
}
/**
 * 恢复逻辑删除的知识
 * @param row
 */
const reAbleClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认恢复?', { icon: 'QuestionFilled' })
    .then(() => {
      Farm2Request.submit(
        'api/skcknow/reAble',
        RequestTypeEnum.post,
        loadingFlag, ids
      ).then(() => {
        doDataQuery();
      }).catch((msg: string) => {
        notice.byError(msg);
      });
    }).catch(() => { });
}


/**
 * 打开"批量设置归属人"弹窗
 * 复选至少一条时才能开，否则提示。
 */
const changeOwnerClick = () => {
  const selection: { ID: string }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  if (ids.length <= 0) {
    notice.byInfo("请至少选择一条知识");
    return;
  }
  // 每次开弹窗前重置弹窗内部状态，避免上次的残留数据
  changeOwnerIds.value = ids;
  changeOwnerUser.value = null;
  changeOwnerSyncAuthor.value = true;
  changeOwnerShow.value = true;
};

/**
 * Localuser_choose 选人回调（第一参数 LOGINNAME[]，第二参数同序选中行含 NAME）。
 * 本功能是"单人设置归属人"，故只取第一个；多余选择被静默忽略。
 * 展示名取弹窗顺带带出的 NAME（无 N+1 查询），缺名兜底登录名；后端按 LOGINNAME 反查真名写库。
 */
const changeOwnerChooseHandle = (loginNames: string[], rows?: Array<{ NAME?: string }>) => {
  // 关闭选人弹窗
  userChooseRef.value.openWin(false);
  if (!loginNames || loginNames.length === 0) {
    return;
  }
  const loginname = loginNames[0];
  changeOwnerUser.value = { NAME: rows?.[0]?.NAME || loginname, LOGINNAME: loginname };
};

/**
 * 提交批量改归属。
 * 入参：ids、loginname、changeAuthor。后端按 loginname 反查姓名写入 CUSERNAME。
 */
const doChangeOwner = () => {
  if (!changeOwnerUser.value) {
    return;
  }
  const body = {
    ids: changeOwnerIds.value,
    loginname: changeOwnerUser.value.LOGINNAME,
    changeAuthor: changeOwnerSyncAuthor.value,
  };
  Farm2Request.submit(
    'api/skcknow/changeOwner',
    RequestTypeEnum.post,
    loadingFlag,
    body
  ).then((resp: DataResponse) => {
    changeOwnerShow.value = false;
    // 后端返回 data=影响行数；如未拿到则用入参条数兜底
    const rows = (resp && typeof resp.data === 'number') ? resp.data : changeOwnerIds.value.length;
    notice.bySuccess('已成功修改 ' + rows + ' 条知识归属人');
    doDataQuery();
  }).catch((msg: string) => {
    notice.byError(msg);
  });
};


/**
 * 重建索引
 * @param row
 */
const reIndex = (type: string, title: string) => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认重建' + title + '索引?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/lucene/lessindex', RequestTypeEnum.post, null, { ids: ids, type: type })
        .then((response: DataResponse) => {
          const data = response.data as { key: string, type: string };
          processWaitRef.value.openWin(data.key, data.type);
        }).catch((msg: string) => {
          notice.byError(msg);//报错
        });
    }).catch(() => { });
}



/**
 * 打开数据查看窗口-事件
 * @param row 选定行数据
 */
const dataViewClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getViewType(), id: row.ID, data: row } });
}


/**
 * 打开数据创建窗口-事件
 */
const openDataFormClick = () => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getCreatType() } });
}

//---------------------------------------------------------
//---------------------------------------------------------
onMounted(() => {
  //加载当前用户，识别超级管理员（type=3）
  useUserInfoStore().getUser().then((user) => {
    isSuperAdmin.value = user?.type === '3';
  });
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击树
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
.aside_left_tree {
  height: 100%;
  padding-left: 20px;
  padding-bottom: 55px;
  width: 320px;
}

.aside_left_tree :deep(.farm2-tree) {
  height: 100%;
}
</style>
