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
            <Data_querys placeholder="名称" :isShowQueryPlus="true">
            </Data_querys>
            <div class="farm2-data-buttons-operators">
              <el-button icon="Plus" type="primary" @click="openDataFormClick" plain>创建</el-button>
              <el-dropdown placement="top-start" style="margin: 0px 10px;">
                <el-button icon="Plus" type="primary" plain>重建全部切片</el-button>
                <template #dropdown>
                  <el-dropdown-menu style="padding: 8px 8px;">
                    <el-dropdown-item @click="openKnowRechunkDialog">知识</el-dropdown-item>
                    <el-dropdown-item @click="reChunkByRag('TYPE')">知识分类</el-dropdown-item>
                    <el-dropdown-item @click="reChunkByRag('TAG')">标签</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button icon="Search" type="success" @click="openQueryWin" plain>切片检索测试</el-button>
              <el-button icon="VideoPlay" type="success" @click="() => {
                chunkerTesterWinRef.openWin(true);
              }" plain>切片策略测试</el-button>
              <el-dropdown placement="top-start" style="margin: 0px 10px;">
                <el-button icon="MagicStick" type="warning" plain>嵌入向量</el-button>
                <template #dropdown>
                  <el-dropdown-menu style="padding: 8px 8px;">
                    <el-dropdown-item @click="openEmbedDialog('selected')">选中嵌入</el-dropdown-item>
                    <el-dropdown-item @click="openEmbedDialog('all')">全部嵌入（当前列表）</el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button icon="Delete" type="danger" @click="datasDeleteClick" plain>删除选中</el-button>
              <el-dropdown placement="top-start" style="margin: 0px 10px;">
                <el-button icon="Delete" type="danger" plain>删除全部</el-button>
                <template #dropdown>
                  <el-dropdown-menu style="padding: 8px 8px;">
                    <el-dropdown-item @click="deleteAllChunks('KNOW')">知识</el-dropdown-item>
                    <el-dropdown-item @click="deleteAllChunks('TYPE')">知识分类</el-dropdown-item>
                    <el-dropdown-item @click="deleteAllChunks('TAG')">标签</el-dropdown-item>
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
                <el-table-column fixed="left" sortable="custom" prop="APPTITLE" show-overflow-tooltip label="对象标题"
                  min-width="210" />
                <el-table-column fixed="left" prop="APPMODEL" label="对象类型" min-width="160" />
                <el-table-column fixed="left" sortable="custom" prop="CTIME" label="创建时间" min-width="180"
                  :formatter="dic.formatTime" />
                <el-table-column v-if="false" sortable="custom" prop="ID" label="主鍵" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="CUSERKEY" label="创建用户" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="STATE" label="状态" min-width="120" />
                <el-table-column v-if="false" sortable="custom" prop="NOTE" label="备注" min-width="250" />
                <el-table-column v-if="false" sortable="custom" prop="APPID" label="对象ID" min-width="120" />
                <el-table-column sortable="custom" prop="FILEID" label="对象附件ID" min-width="260" />
                <el-table-column v-if="false" sortable="custom" prop="APPUTIME" label="更新时间" min-width="120"
                  :formatter="dic.formatTime" />
                <el-table-column prop="PARTNO" label="片段" min-width="60" />
                <el-table-column prop="PARTALL" label="总数" min-width="60" />
                <el-table-column sortable="custom" prop="FLOWID" label="分片策略ID" min-width="260" />
                <el-table-column sortable="custom" prop="EMBSIZE" label="向量维度" min-width="120" />
                <el-table-column sortable="custom" prop="EMBMODEL" label="向量模型" min-width="180" />
                <el-table-column v-if="false" sortable="custom" prop="INDEXSTATE" label="索引状态" min-width="120" />
                <el-table-column fixed="right" label="操作" width="80">
                  <template #default="scope">
                    <el-button link type="primary" icon="View" size="small" @click="dataViewClick(scope.row)">
                      查看
                    </el-button>
                    <el-button v-if="false" link type="primary" icon="Edit" size="small"
                      @click="dataEditClick(scope.row)">
                      修改
                    </el-button>
                    <el-button v-if="false" link type="danger" icon="Delete" size="small"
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
  <AiflowChunkInfo_form_query></AiflowChunkInfo_form_query>
  <!--数据实体表单-->
  <AiflowChunkInfo_form_data></AiflowChunkInfo_form_data>
  <!--测试窗口-->
  <Chunker_tester_win ref="chunkerTesterWinRef"></Chunker_tester_win>
  <Process_wait ref="processWaitWinRef"></Process_wait>
  <Search_rag_demo_win ref="searchRagWinRef"></Search_rag_demo_win>
  <!-- 重建知识切片：全部重建 或 按分类局部重建（含子分类） -->
  <el-dialog v-model="knowRechunk.visible" title="重建知识切片" width="460px">
    <el-radio-group v-model="knowRechunk.scope">
      <el-radio value="all">全部知识</el-radio>
      <el-radio value="type">按分类重建（含子分类）</el-radio>
    </el-radio-group>
    <div v-if="knowRechunk.scope === 'type'" style="margin-top: 12px;">
      <el-tag v-if="knowRechunk.typeName" closable type="primary"
        @close="knowRechunk.typeId = ''; knowRechunk.typeName = ''">
        {{ knowRechunk.typeName }}
      </el-tag>
      <el-button style="margin-left: 8px;" type="warning" icon="Plus" size="small"
        @click="chooseTypeRef.openWin(true)" circle />
      <span v-if="!knowRechunk.typeName" style="margin-left: 8px;color: #909399;">请选择分类</span>
    </div>
    <template #footer>
      <el-button @click="knowRechunk.visible = false">取消</el-button>
      <el-button type="primary" @click="submitKnowRechunk">开始重建</el-button>
    </template>
  </el-dialog>
  <choose_read_type ref="chooseTypeRef" :choose-handle="chooseRechunkType"></choose_read_type>
  <!-- 嵌入向量：选择向量模型后，对选中切片或当前列表全部切片重新生成向量 -->
  <el-dialog v-model="embedDialog.visible" :title="embedDialog.scope === 'all' ? '全部嵌入（当前列表全部）' : '选中嵌入'" width="420px">
    <el-form label-width="90px">
      <el-form-item label="向量模型">
        <el-select v-model="embedDialog.llmClientId" placeholder="请选择向量模型" style="width: 100%;">
          <el-option v-for="option in embedClients" :key="option.id"
            :label="option.title! + ':' + option.modelkey!" :value="option.id!" />
        </el-select>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="embedDialog.visible = false">取消</el-button>
      <el-button type="primary" :loading="embedDialog.submitting" @click="submitEmbed">开始嵌入</el-button>
    </template>
  </el-dialog>
</template>
<script setup lang="ts">
import Data_navigate from '@/components/datas/data_navigate.vue';
import Data_page from '@/components/datas/data_page.vue';
import { onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import mitt from 'mitt';
import dic from './utils/dictinarys'
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import AiflowChunkInfo_form_query from './components/aiflowchunkinfo_form_query.vue';
import AiflowChunkInfo_form_data from './components/aiflowchunkinfo_form_data.vue';
import { getCreatType, getUpdateType, getViewType, type FormParam } from '@/types/commons/FormType';
import Farm2Request from '@/service/remoteRequests/Farm2Request';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import { ElMessageBox } from 'element-plus';
import Process_wait from '@/components/utils/process_wait.vue';
import Search_rag_demo_win from './components/search_rag_demo_win.vue';
import Chunker_tester_win from '../aiflowchunker/components/chunker_tester_win.vue';
import farmClientUtils from '@/hook/farmClientUtils';
import type { LlmClient } from '@/views/back_console/llm/llmclient/utils/llmclient';
import Choose_read_type from '@/views/web_page/search/components/choose_read_type.vue';
import type { TypeInfoMin } from '@/types/knows/TypeInfoMin';
//---------------------------------------------------------
//路由信息：
//import aiflowchunkinfo_page from "@/views/system/aiflowchunkinfo/aiflowchunkinfo_page.vue";
// {
//     path: "aiflowchunkinfo",
//     name: "aiflowchunkinfo_page",
//     component: aiflowchunkinfo_page,
//     meta: { title: "素材切片信息" },
//   },
//---------------------------------------------------------
const chunkerTesterWinRef = ref();
const processWaitWinRef = ref();
const eventBus = mitt();//事件总线
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const searchRagWinRef = ref();
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//嵌入向量弹窗
const embedClients = ref<LlmClient[]>([]);
const embedDialog = reactive<{ visible: boolean; scope: 'selected' | 'all'; llmClientId: string; submitting: boolean }>({
  visible: false,
  scope: 'selected',
  llmClientId: '',
  submitting: false,
});
//---------------------------------------------------------
//---------------------------------------------------------

/**
 * 测试检索索引
 */
const openQueryWin = () => {
  searchRagWinRef.value.openWin(true);
}


/**
 * 批量重建rag切片
 */
const reChunkByRag = (key?: string) => {
  ElMessageBox.confirm('确认重建全部' + key + '切片?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/aiflowchunkinfo/reRagChunk', RequestTypeEnum.post, loadingFlag, { key: key })
        .then(() => {
          processWaitWinRef.value.openWin("reRagChunk", "CONVERT_INDEX", () => {
            doDataQuery();
          });
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}

//重建知识切片：支持全部重建或按分类局部重建（含子分类），分类经 choose_read_type 组件选择
const chooseTypeRef = ref();
const knowRechunk = reactive<{ visible: boolean; scope: 'all' | 'type'; typeId: string; typeName: string }>({
  visible: false,
  scope: 'all',
  typeId: '',
  typeName: '',
});
const openKnowRechunkDialog = () => {
  knowRechunk.scope = 'all';
  knowRechunk.typeId = '';
  knowRechunk.typeName = '';
  knowRechunk.visible = true;
}
const chooseRechunkType = (type: TypeInfoMin) => {
  knowRechunk.typeId = type.id ? type.id : '';
  knowRechunk.typeName = type.name ? type.name : '';
}
const submitKnowRechunk = () => {
  const isAll = knowRechunk.scope === 'all';
  if (!isAll && !knowRechunk.typeId) {
    notice.byInfo('请选择要重建的分类');
    return;
  }
  const confirmMsg = isAll ? '确认重建全部知识切片?' : `确认重建分类【${knowRechunk.typeName}】（含子分类）下的知识切片?`;
  ElMessageBox.confirm(confirmMsg, { icon: 'QuestionFilled' })
    .then(() => {
      //val 携带分类id（空则全量），与后端 reRagChunk 的 KNOW 分支约定一致
      farm2Request.submit('api/aiflowchunkinfo/reRagChunk', RequestTypeEnum.post, loadingFlag,
        { key: 'KNOW', val: isAll ? '' : knowRechunk.typeId })
        .then(() => {
          knowRechunk.visible = false;
          processWaitWinRef.value.openWin("reRagChunk", "CONVERT_INDEX", () => {
            doDataQuery();
          });
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}


const deleteAllChunks = (key?: string) => {
  ElMessageBox.confirm('确认删除全部' + key + '切片?', { icon: 'QuestionFilled' })
    .then(() => {
      farm2Request.submit('api/aiflowchunkinfo/delAllChunk', RequestTypeEnum.post, loadingFlag, { key: key })
        .then(() => {
          doDataQuery();
        }).catch((msg: string) => {
          notice.byError(msg);
        });
    }).catch(() => { });
}

/**
 * 后台检索查询--HTTP(POST)
 * @param query
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query)
  //QueryUtils.initRule(dataQuery, "parentid", chooseTreeIdRef.value, "=");
  farm2Request.search('api/aiflowchunkinfo/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
}

/**
 * 后台批量删除--HTTP(DELETE)
 * @param ids
 */
const doDataDelete = (ids: string[]) => {
  Farm2Request.submit(
    'api/aiflowchunkinfo/batch',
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
 * @param row 选定行数据
 */
const dataEditClick = (row: { ID: string }) => {
  eventBus.emit(PageEvent.data_form_open, { isOpen: true, type: <FormParam>{ type: getUpdateType(), id: row.ID, data: row } });
}

/**
 * 删除一条-事件
 * @param row 选定行数据
 */
const dataDeleteClick = (row: { ID: string }) => {
  ElMessageBox.confirm('确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete([row.ID]);
    }).catch(() => { });
}

/**
 * 删除多条-事件
 * @param row
 */
const datasDeleteClick = () => {
  const selection: { ID: string; }[] = multipleSelection.value;
  const ids = selection.map(item => item.ID);
  ElMessageBox.confirm('当前选定' + ids.length + '条数据,确认删除?', { icon: 'QuestionFilled' })
    .then(() => {
      doDataDelete(ids);
    }).catch(() => { });
}

/**
 * 打开嵌入向量弹窗：加载可用的 EMB 向量客户端，selected=选中嵌入/all=当前列表全部嵌入。
 * 每次都重新嵌入并覆盖已有向量（用户明确要求）。
 */
const openEmbedDialog = (scope: 'selected' | 'all') => {
  if (scope === 'selected') {
    const ids = (multipleSelection.value as { ID: string }[]).map(item => item.ID);
    if (ids.length <= 0) {
      notice.byInfo('请先勾选要嵌入的切片');
      return;
    }
  }
  embedDialog.scope = scope;
  embedDialog.llmClientId = '';
  embedDialog.visible = true;
  farmClientUtils.postList('api/llmclient/ableClients', { key: 'FUNCKEY', value: 'EMB' }, (list: []) => {
    embedClients.value = (list as LlmClient[]).filter(node => node.funckey === 'EMB');
  });
}

/** 确认嵌入：选中嵌入传 ids；全部嵌入传当前查询条件（后端跨分页取全部命中切片）。 */
const submitEmbed = () => {
  if (!embedDialog.llmClientId) {
    notice.byInfo('请选择向量模型');
    return;
  }
  embedDialog.submitting = true;
  const url = embedDialog.scope === 'all' ? 'api/aiflowchunkinfo/embedAll' : 'api/aiflowchunkinfo/embedBatch';
  const body = embedDialog.scope === 'all'
    ? { llmClientId: embedDialog.llmClientId, query: dataQuery }
    : {
      llmClientId: embedDialog.llmClientId,
      ids: (multipleSelection.value as { ID: string }[]).map(item => item.ID),
    };
  Farm2Request.submit(url, RequestTypeEnum.post, loadingFlag, body)
    .then(() => {
      embedDialog.visible = false;
      processWaitWinRef.value.openWin('embedChunk', 'CONVERT_INDEX', () => {
        doDataQuery();
      });
    }).catch((msg: string) => {
      notice.byError(msg);
    }).finally(() => {
      embedDialog.submitting = false;
    });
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
  //页面加载后调用默认查询事件
  doDataQuery();
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  })
});
onBeforeMount(() => {
  provide('eventBus', eventBus);//子组件注入事件总线
});
onBeforeUnmount(() => {
  eventBus.all.clear();//移除事件总线
})
</script>
