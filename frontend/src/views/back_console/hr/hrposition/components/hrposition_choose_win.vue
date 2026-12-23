<template>
  <el-drawer v-model="isOpenWin" class="farm2-data-form" :append-to-body="true" :with-header="false"
    :size="isNarrowWin ? '100%' : '1000px'">
    <div class="title" style="margin-bottom: 10px;">选择岗位</div>
    <el-container style="height: calc(100vh - 76px);background-color: var(--el-farms-win-bg-color);">
      <el-main>
        <el-container>
          <el-aside width="300px" class="hpc-aside" style="padding-left: 20px;">
            <!--机构树（点节点过滤右侧岗位列表；POSITIONCOUNT=机构直属岗位数）-->
            <Data_tree :isShowCtrl="false" :treeReloadMittKey="PageEvent.data_do_reload_tree_node"
              :chooseNodeMittKey="PageEvent.data_choose_tree" loadTreeUrl="api/hrposition/orgtree"
              countField="POSITIONCOUNT" :expandDepth="2"></Data_tree>
          </el-aside>
          <el-container>
            <el-header>
              <!--普通查询条件-->
              <Data_querys placeholder="名称|编码" :isShowQueryPlus="false">
              </Data_querys>
              <div class="farm2-data-buttons-operators">
                <el-button v-if="!single" type="primary" @click="chooseRows" plain><el-icon>
                    <Plus />
                  </el-icon>选择</el-button>
              </div>
            </el-header>
            <el-main>
              <!--数据集-->
              <div class="farm2-data-table">
                <el-table v-loading="loadingFlag" :data="dataResult.data" :stripe="true"
                  @selection-change="handleSelectionChange" :highlight-current-row="true" class="table"
                  @sort-change="(data: SortInfo) => { doDataQuery(tableUtils.getSortQuery(data)) }">
                  <el-table-column v-if="!single" fixed="left" type="selection" width="55" />
                  <el-table-column sortable="custom" prop="NAME" label="岗位名称" min-width="180" />
                  <!--组织机构（接口装饰列 ORGNAME；重名岗位靠它区分归属，取不到显示"无"）-->
                  <el-table-column prop="ORGNAME" label="组织机构" min-width="140" show-overflow-tooltip />
                  <el-table-column sortable="custom" prop="CODE" label="编码" min-width="170" />
                  <el-table-column prop="EMPNUM" label="在岗人数" width="100" />
                  <el-table-column fixed="right" label="操作" width="100">
                    <template #default="scope">
                      <el-button link type="primary" icon="View" size="small" @click="chooseClick(scope.row)">
                        选择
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
  </el-drawer>
</template>
<script setup lang="ts">
//------------------------------------------------------------------------------------
//通用岗位选择窗口：左侧机构树+右侧岗位列表（仅启用状态），多选返回行数据 {ID,NAME,CODE}[]
//用法：<Hrposition_choose_win :choosehandle="(rows)=>{...}" ref="ref" />  ref.openWin(true)
import Data_querys from '@/components/datas/data_querys.vue';
import Data_page from '@/components/datas/data_page.vue';
import Data_tree from '@/components/datas/data_tree.vue';
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import farm2Request from '@/service/remoteRequests/Farm2Request';
import notice from '@/components/msg/FarmNotice';
import QueryUtils from '@/hook/farmQueryUtils'
import { PageEvent } from '@/types/commons/PageEvent';
import type { SortInfo } from '@/types/elementplus/SortInfo';
import type { DataQuery } from '@/types/commons/DataQuery';
import type { DataResult } from '@/types/commons/DataResult';
import tableUtils from '@/hook/farmTableUtils';
import { ElMessage } from 'element-plus';
import { provideEventBus } from '@/hook/useEventBus';

// 移动专项：窄屏（≤640px 宽度断点，与左侧机构树隐藏的 media 同轨，组件内自洽）抽屉 100% 全屏
const isNarrowWin = ref(window.innerWidth <= 640);
const onWinResize = () => { isNarrowWin.value = window.innerWidth <= 640; };
//---------------------------------------------------------
const eventBus = provideEventBus();//事件总线（创建+provide+卸载自动清理）
const isOpenWin = ref(false);
const dataResult: DataResult = reactive(QueryUtils.getDefaultResult());//数据查询结果
const dataQuery: DataQuery = reactive({});//查询条件
const loadingFlag = ref(true);//加载中遮罩
const multipleSelection = ref([]);//当前选定行
const handleSelectionChange = (selection: []) => {
  multipleSelection.value = selection;//选定行事件
};
//---------------------------------------------------------
const props = defineProps({
  choosehandle: {
    type: Function,
    required: true
  },
  /**单选模式：隐藏勾选列与批量按钮，点行即选（回调仍返回数组，取首元素） */
  single: { type: Boolean, default: false },
});

interface HrPositionChooseRow {
  ID: string;
  NAME: string;
  CODE: string;
}

/**
 * 后台检索查询--HTTP(POST)（仅查启用状态的岗位）
 */
const doDataQuery = async (query?: DataQuery) => {
  Object.assign(dataQuery, query);
  QueryUtils.initRule(dataQuery, 'STATE', '1', '=');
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
  }
  doDataQuery();
}

/**
 * 批量选择-事件
 */
const chooseRows = () => {
  const selection: HrPositionChooseRow[] = multipleSelection.value;
  if (selection.length <= 0) {
    ElMessage.info('请至少选中一个岗位');
    return;
  }
  props.choosehandle(selection.map(item => ({ ID: item.ID, NAME: item.NAME, CODE: item.CODE })));
  isOpenWin.value = false;
}

/**
 * 单行选择-事件
 */
const chooseClick = (row: HrPositionChooseRow) => {
  props.choosehandle([{ ID: row.ID, NAME: row.NAME, CODE: row.CODE }]);
  isOpenWin.value = false;
}

/**打开/关闭窗口（组件文档约定：openWin(true) 打开，openWin(false) 关闭） */
const openWin = (isOpen: boolean) => {
  if (isOpen) {
    doDataQuery();
  }
  isOpenWin.value = isOpen;
};
//---------------------------------------------------
defineExpose({
  openWin
});
//---------------------------------------------------------
onMounted(() => {
  window.addEventListener('resize', onWinResize);
  //事件注册
  eventBus.on(PageEvent.data_do_query, (query) => {
    doDataQuery(query as DataQuery);//数据查询方法
  });
  eventBus.on(PageEvent.data_choose_tree, (row) => {
    chooseTreeNode(row as { NAME: string, ID: string });//用户点击机构树
  });
});
onBeforeUnmount(() => {
  window.removeEventListener('resize', onWinResize);
  eventBus.all.clear();//移除事件总线
})
</script>
<style scoped>
/* 窄屏隐藏左侧机构树，搜索+表格原生横滚兜底（移动专项） */
@media (max-width: 640px) {
  .hpc-aside {
    display: none;
  }
}
</style>
