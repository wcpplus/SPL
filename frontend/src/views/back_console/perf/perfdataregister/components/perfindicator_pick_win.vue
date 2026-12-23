<template>
  <!--指标单选抽屉（F6-1 真机评审：替代注册表单的指标下拉；布局裁剪自 perfgitem_choose_win，
      去掉批量挂接/已挂接置灰/指标预览，仅保留分类树+搜索+分页+行内单选）-->
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false"
    size="1000px">
    <div class="title ipw-title">
      <span>选择指标</span>
      <el-button link class="ipw-close" title="关闭（ESC）" @click="isOpenWin = false">
        <el-icon size="18"><Close /></el-icon>
      </el-button>
    </div>
    <el-container style="height: calc(100vh - 76px);background-color: var(--el-farms-win-bg-color);padding-top: 10px;">
      <el-main>
        <el-container>
          <el-aside width="280px" style="padding-left: 20px;">
            <Data_tree :isShowCtrl="false" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
              :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/perfitype/tree"
              countField="INDICATORCOUNT" :expandDepth="2"></Data_tree>
          </el-aside>
          <el-container>
            <el-header>
              <Data_querys placeholder="名称|标识" :isShowQueryPlus="false"></Data_querys>
            </el-header>
            <el-main>
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column sortable="custom" prop="NAME" label="指标名称" min-width="220"
                    show-overflow-tooltip />
                  <el-table-column sortable="custom" prop="INDKEY" label="标识" min-width="150"
                    show-overflow-tooltip />
                  <el-table-column prop="TAGS" label="标签" min-width="120" show-overflow-tooltip />
                  <el-table-column fixed="right" label="操作" width="100">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" @click="chooseClick(scope.row)">
                        选择
                      </el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-main>
            <el-footer>
              <Data_page :remoteData="dataResult" />
            </el-footer>
          </el-container>
        </el-container>
      </el-main>
    </el-container>
  </el-drawer>
</template>

<script setup lang="ts">
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils';
import tableUtils from '@/hook/farmTableUtils';
import { provideEventBus } from '@/hook/useEventBus';
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';

/**指标选择行（/api/perfindicator/query 大写列；本抽屉只消费四列）*/
export interface IndicatorPickRow {
  ID: string;
  NAME: string;
  INDKEY: string;
  TAGS?: string | null;
}

const emit = defineEmits<{
  /**单选回调：选中启用指标行（ID/NAME/INDKEY），父组件拉详情取值清单*/
  (e: 'pick', row: IndicatorPickRow): void;
}>();

//独立事件总线：抽屉内 Data_tree/Data_querys/Data_page 与页面总线隔离，互不串扰
const eventBus = provideEventBus();
const isOpenWin = ref(false);
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());
const dataQuery: DataQuery = reactive({});
const loadingFlag = ref(true);

/**后台检索（仅启用指标；TYPEID=左树选中分类，直属归属不累计子孙）*/
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  QueryUtils.initRule(dataQuery, 'STATE', '1', '=');
  farm2Request.search('api/perfindicator/query', dataQuery, loadingFlag)
    .then((remoteResult: DataResult) => {
      Object.assign(dataResult, remoteResult);
    })
    .catch((msg: Error) => notice.byError(msg.message));
};

/**分类树节点选择（虚拟根/空=全部；规则类查询会冲掉 rules，TYPEID 每次重注）*/
const chooseTreeNode = (row: { NAME: string; ID: string }) => {
  if (dataQuery.rules) {
    QueryUtils.removeRuleByKey(dataQuery.rules, 'TYPEID');
  }
  if (row.ID && row.ID !== 'NONE') {
    QueryUtils.initRule(dataQuery, 'TYPEID', row.ID, '=');
  }
  doDataQuery();
};

/**行内单选：回调父组件并关窗*/
const chooseClick = (row: IndicatorPickRow) => {
  emit('pick', row);
  isOpenWin.value = false;
};

const openWin = (isOpen: boolean) => {
  if (isOpen) {
    doDataQuery();
  }
  isOpenWin.value = isOpen;
};
defineExpose({ openWin });

onMounted(() => {
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string; ID: string });
  });
});
onBeforeUnmount(() => {
  eventBus.all.clear();
});
</script>

<style scoped>
.ipw-title {
  padding-right: 12px;
}
.ipw-close {
  margin-left: auto;
  color: #ffffff;
  font-size: 18px;
}
.ipw-close:hover {
  color: rgba(255, 255, 255, 0.85);
}
</style>
