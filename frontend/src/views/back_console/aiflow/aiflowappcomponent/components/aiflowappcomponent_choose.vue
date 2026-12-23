<template>
  <el-drawer v-model="formCtrl.isDrawerOpen" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="600px">
    <el-container>
      <el-header>
        <div class="title" style="margin-bottom: 12px;padding: 0px;padding-left: 20px;">选择同类型智能组件</div>
        <!-- 全流程引用统计：扫描所有 aiflowapp 的 flowjson，只显示"被引用过"的同类型组件（"失效"组件不展示） -->
      </el-header>
      <el-main>
        <el-container>
          <el-container>
            <el-header>
              <!-- 普通查询条件 -->
              <Data_querys placeholder="按名称搜索" :isShowQueryPlus="false">
              </Data_querys>
            </el-header>
            <el-main>
              <!-- 数据集 -->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="filteredDataResult.data" :stripe="true"
                  :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column prop="ID" label="节点名" min-width="280" show-overflow-tooltip>
                    <template #default="scope">
                      <template v-if="getNodeRefs(scope.row.ID).length > 0">
                        <div v-for="(ref, idx) in getNodeRefs(scope.row.ID)" :key="idx"
                          :title="(ref.appName || '未命名流程') + ' / ' + (ref.nodeTitle || '未命名节点')"
                          style="line-height:20px;font-size:13px;color:#2c3e50;white-space:nowrap;
                            overflow:hidden;text-overflow:ellipsis;">
                          <span style="color:#666;">{{ ref.appName || '未命名流程' }}</span>
                          <span style="color:#999;margin:0 4px;">/</span>
                          <span style="color:#2c3e50;">{{ ref.nodeTitle || '未命名节点' }}</span>
                        </div>
                      </template>
                      <span v-else style="color: #cccccc; font-size: 12px;">— 未被任何流程引用 —</span>
                    </template>
                  </el-table-column>
                  <el-table-column prop="APPNAME" v-if="false"  label="所属应用" min-width="160" show-overflow-tooltip>
                    <template #default="scope">
                      <span v-if="scope.row.APPNAME" :title="scope.row.APPNAME"
                        style="color:#1f4e89;font-size:13px;line-height:20px;">
                        {{ scope.row.APPNAME }}
                      </span>
                      <span v-else style="color:#999;font-size:13px;line-height:20px;font-style:italic;">
                        全局组件
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column v-if="false" prop="PARAS" label="参数预览" min-width="220" show-overflow-tooltip>
                    <template #default="scope">
                      <span style="font-family: monospace; font-size: 12px; color: #666;">
                        {{ scope.row.PARAS ? (scope.row.PARAS.length > 80 ? scope.row.PARAS.substring(0, 80) + '…' : scope.row.PARAS) : '—' }}
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column v-if="false" sortable="custom" prop="STATE" label="状态" min-width="180"
                    :formatter="dic.formatSTATE">
                    <template #default="scope">
                      <el-tag v-if="scope.row.STATE == '1'" type="success" size="small">可用</el-tag>
                      <el-tag v-if="scope.row.STATE == '0'" type="info" size="small">禁用</el-tag>
                      <el-tag v-else type="info" size="small">未知</el-tag>
                    </template>
                  </el-table-column>
                  <el-table-column sortable="custom"  v-if="false" prop="ETIME" label="修改时间" min-width="150"
                    :formatter="dic.formatTime" />
                  <el-table-column prop="CUSERKEY"  v-if="false" label="创建用户" min-width="100" />
                  <el-table-column fixed="right" label="操作" min-width="70">
                    <template #default="scope">
                      <el-button link type="primary" size="small" @click="chooseDate(scope.row)">查看组件</el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-main>
            <el-footer>
              <!-- 分页框 -->
              <Data_page :remoteData="filteredDataResult" />
            </el-footer>
          </el-container>
        </el-container>
      </el-main>
    </el-container>
  </el-drawer>
</template>
<script setup lang="ts">
import dic from '../utils/dictinarys';
import Data_page from '@/components/datas/data_page.vue';
import { computed, onBeforeMount, onBeforeUnmount, onMounted, provide, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import Data_querys from '@/components/datas/data_querys.vue';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import mitt from 'mitt';
import { PageEvent } from '@/types/commons/PageEvent';
import { RequestTypeEnum } from '@/types/commons/RequestTypeEnum';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import type { DataResponse } from '@/types/commons/DataResponse';
import type { DataRule } from '@/types/commons/DataRule';
import tableUtils from '@/hook/farmTableUtils';
import type { AiflowAppComponent } from '../utils/aiflowappcomponent';

// 组件被哪些流程节点引用的 DTO（与后端 ComponentReferenceDto 对齐）
interface ComponentReference {
  appId?: string;
  appName?: string;
  nodeId?: string;
  nodeTitle?: string;
}

// 页面控制
const formCtrl = reactive({
  isDrawerOpen: false,
});
const eventBus = mitt();
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);

let currentClasskey = '';
let currentExcludeId = '';
// 全系统 aiflowappcomponent.id → 该组件被哪些流程节点引用
const appIdToComponentRefs: Record<string, ComponentReference[]> = reactive({});

const props = defineProps({
  chooseHandle: {
    type: Function,
    required: true,
  },
});

const doDataQuery = async (query?: DataQuery) => {
  const rules: DataRule[] = [
    { key: 'CLASSKEY', value: currentClasskey, compara: '=' },
  ];
  if (currentExcludeId) {
    rules.push({ key: 'ID', value: currentExcludeId, compara: '!=' });
  }
  if (query?.rules) {
    rules.push(...query.rules);
  }
  farm2Request.search(
    'api/aiflowappcomponent/query',
    Object.assign(dataQuery, { rules }),
    loadingFlag,
  )
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
};

const chooseDate = (row: { ID: string }) => {
  // 不在这里立即关抽屉——让用户在二次确认框里看完参数后再决定
  // 确认覆盖后才由父组件调用 openWin(false) 关抽屉
  // 如果用户取消确认，列表仍可见可继续选其他组件
  farm2Request.submit('api/aiflowappcomponent/' + row.ID, RequestTypeEnum.get, loadingFlag)
    .then((response: DataResponse) => {
      props.chooseHandle(response.data as AiflowAppComponent);
    })
    .catch((msg: string) => {
      notice.byError(msg);
    });
};

//---------------------------------------------------------
/**
 * 暴露给父组件：打开/关闭选择抽屉
 * @param isOpen 是否打开
 * @param classkey 当前组件的实现类
 * @param excludeId 排除自身的 id
 * @param _flowId 已废弃——全流程引用不依赖单一 flowId（保留兼容）
 */
const openWin = (isOpen: boolean, classkey?: string, excludeId?: string, _flowId?: string) => {
  if (isOpen) {
    if (!classkey) {
      notice.byError('当前组件 classkey 为空，无法按类型过滤');
      return;
    }
    currentClasskey = classkey;
    currentExcludeId = excludeId || '';
    formCtrl.isDrawerOpen = true;
    // 每次打开都重新拉全流程引用（用户主动要求不加缓存）
    loadAllComponentsReferences();
    doDataQuery();
  } else {
    formCtrl.isDrawerOpen = false;
  }
};

/**
 * 调后端 /api/aiflowapp/component-references 拉全系统的"组件-流程节点"引用关系
 * 后端会扫所有 aiflowapp 的 flowjson，建全量 appId → List<{appName, nodeTitle}> 映射
 * 不缓存——每次打开都重拉
 */
const loadAllComponentsReferences = () => {
  Object.keys(appIdToComponentRefs).forEach((k) => delete appIdToComponentRefs[k]);
  farm2Request.submit('api/aiflowapp/component-references', RequestTypeEnum.post, null, null)
    .then((response: DataResponse) => {
      const data = response.data as Record<string, ComponentReference[]>;
      if (!data) {
        return;
      }
      Object.keys(data).forEach((compId) => {
        const refs = data[compId];
        if (Array.isArray(refs) && refs.length > 0) {
          appIdToComponentRefs[compId] = refs;
        }
      });
    })
    .catch((msg: string) => {
      notice.byError('全流程引用扫描失败: ' + msg);
    });
};

/**
 * 取某 aiflowappcomponent.id 被哪些流程节点引用
 */
const getNodeRefs = (appId: string): ComponentReference[] => {
  return appIdToComponentRefs[appId] || [];
};

/**
 * 过滤后的表格数据 + 分页元数据：只保留"被全系统任何流程节点引用"的组件
 * "失效"组件（无任何引用）直接隐藏——复用语义就是用别人用过的，没引用的不展示
 * 过滤后 totalSize 也要相应减少，否则分页器显示的总数跟实际行数对不上
 */
const filteredDataResult = computed<DataResult>(() => {
  const original = dataResult.data || [];
  const filtered = (original as Array<{ ID?: string }>).filter(
    (row) => (appIdToComponentRefs[row.ID || ''] || []).length > 0,
  );
  // 构造一个 DataResult 兼容对象：保留原 totalSize/分页元数据，但 data 换成过滤后列表
  // 注意：分页 totalSize 用过滤后总数，避免分页器显示超过实际行数
  return {
    ...dataResult,
    data: filtered,
    totalSize: filtered.length,
  } as DataResult;
});

//---------------------------------------------------------
onMounted(() => {
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
});
defineExpose({
  openWin,
});
onBeforeMount(() => {
  provide('eventBus', eventBus);
});
onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>
